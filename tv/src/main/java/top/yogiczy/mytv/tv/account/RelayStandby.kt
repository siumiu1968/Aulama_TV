package top.yogiczy.mytv.tv.account

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

// A signed relay may return HTTP 200 for a playlist that stopped moving. Only
// promote it early when two small manifest reads demonstrate fresh media.
internal object RelayStandby {
    private const val MAX_BYTES = 64L * 1024
    private val client by lazy {
        StrictAulamaHttpClient.relayBuilder()
            .followRedirects(false)
            .callTimeout(3500, TimeUnit.MILLISECONDS)
            .build()
    }

    private val neighbourClient by lazy {
        client.newBuilder().callTimeout(11_000L, TimeUnit.MILLISECONDS)
            .readTimeout(11_000L, TimeUnit.MILLISECONDS).build()
    }

    internal data class Window(val sequence: Long, val segments: Int) {
        fun advancedFrom(previous: Window): Boolean =
            segments >= 3 && sequence >= previous.sequence &&
                sequence + segments > previous.sequence + previous.segments
    }

    internal fun window(text: String): Window? {
        if (!text.startsWith("#EXTM3U") || text.contains("#EXT-X-ENDLIST")) return null
        var seq: Long? = null
        var media = false
        var count = 0
        for (line in text.lineSequence().map { it.trim() }) {
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                    seq = line.substringAfter(':').trim().toLongOrNull() ?: return null
                line.startsWith("#EXTINF:") -> media = true
                media && line.isNotBlank() && !line.startsWith('#') -> {
                    count++
                    media = false
                }
            }
        }
        val first = seq ?: return null
        if (first < 0L || count == 0 || media || first > Long.MAX_VALUE - count) return null
        return Window(first, count)
    }

    internal suspend fun confirm(
        startup: Boolean,
        stillNeeded: () -> Boolean,
        wait: suspend (Long) -> Unit = { delay(it) },
        read: suspend () -> Window?,
    ): Boolean {
        wait(if (startup) 1_100 else 1_500)
        if (!stillNeeded()) return false
        val first = read() ?: return false
        // Short HLS windows can prove progress well before the old 7 s gate.
        // Keep a later sample for longer segments, never trust one HTTP 200.
        wait(if (startup) 1_800 else 3_500)
        if (!stillNeeded()) return false
        val newer = read() ?: return false
        if (newer.advancedFrom(first)) return stillNeeded()
        // A healthy relay may publish several segments together. During a
        // rebuffer, one final sample at 8.5 s still precedes the 12 s deadline.
        if (newer != first) return false
        wait(3_500)
        if (!stillNeeded()) return false
        return read()?.advancedFrom(first) == true && stillNeeded()
    }

    // At most two playlist checks. A fast negative answer must not cancel
    // a slower valid one, and a winner cancels the other HTTP call immediately.
    internal suspend fun firstReady(
        candidates: List<AulamaPlaybackCandidate>,
        check: suspend (AulamaPlaybackCandidate) -> Boolean,
    ): AulamaPlaybackCandidate? {
        val limited = candidates.takeWhile { it.transport == AulamaPlaybackTransport.RELAY }
            .distinctBy { it.id }.take(2)
        return firstVerified(limited.map { candidate -> suspend { candidate.takeIf { check(it) } } })
    }

    internal suspend fun <T : Any> firstVerified(checks: List<suspend () -> T?>): T? = coroutineScope {
        val limited = checks.take(2)
        val results = Channel<T?>(limited.size)
        val jobs = limited.map { check ->
            launch {
                val result = try {
                    check()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                results.send(result)
            }
        }
        try {
            repeat(limited.size) {
                val ready = results.receive()
                if (ready != null) return@coroutineScope ready
            }
            null
        } finally {
            jobs.forEach { it.cancel() }
        }
    }

    suspend fun progressing(
        candidate: AulamaPlaybackCandidate,
        startup: Boolean,
        stillNeeded: () -> Boolean,
        nowNews: Boolean = false,
    ): Boolean {
        if (candidate.transport != AulamaPlaybackTransport.RELAY ||
            !candidate.url.startsWith("https://") || !AulamaSyncProtocol.isSafePlanUrl(candidate.url)
        ) return false
        return withTimeoutOrNull(11_000L) {
            val probe = if (nowNews) NowNewsRelayProbe(candidate.id) else null
            confirm(startup, stillNeeded) { readWindow(candidate, probe) }
        } ?: false
    }

    internal suspend fun readWindow(
        original: AulamaPlaybackCandidate, probe: NowNewsRelayProbe? = null,
    ): Window? {
        val candidate = if (probe == null) original else probe.current() ?: return null
        if (candidate.transport != AulamaPlaybackTransport.RELAY ||
            !candidate.url.startsWith("https://") || !AulamaSyncProtocol.isSafePlanUrl(candidate.url)
        ) return null
        val auth = AulamaPlaybackAuthorization.headersFor(candidate.url)
        if (candidate.authorization == AulamaCandidateAuthorization.BEARER && auth.isEmpty()) return null
        val request = Request.Builder().url(candidate.url).apply {
            auth.forEach { (key, value) -> header(key, value) }
            header("Cache-Control", "no-cache")
        }.build()
        return fetch(request) { response -> window(response.body!!.source().readUtf8()) }
    }

    // Only a first-party, authenticated HLS manifest is eligible. The strict
    // client never follows redirects, and never opens child or segment URLs.
    internal fun isPlaylistPath(path: String) =
        path == "/hermes-auth/iptv/hls" || path == "/hermes-api/iptv/hls"

    suspend fun opening(
        candidate: AulamaPlanCandidate, token: String, userAgent: String, nowMs: () -> Long,
        neighbour: Boolean = false,
    ): RelayOpening? {
        if (candidate.transport != AulamaPlaybackTransport.RELAY ||
            candidate.authorization != AulamaCandidateAuthorization.BEARER ||
            !AulamaSyncProtocol.isTrustedBearerTarget(candidate.url)
        ) return null
        val request = Request.Builder().url(candidate.url)
            .header("Authorization", "Bearer $token").header("User-Agent", userAgent).build()
        if (!isPlaylistPath(request.url.encodedPath)) return null
        return fetch(request, if (neighbour) neighbourClient else client) { response ->
            if (response.code != 200 || response.header("Set-Cookie") != null) return@fetch null
            val body = response.peekBody(MAX_BYTES)
            val parsed = window(response.body!!.source().readUtf8()) ?: return@fetch null
            if (parsed.segments < 3) return@fetch null
            RelayOpening(response.newBuilder().body(body).build(), parsed, nowMs)
        }
    }

    // A static HTTP 200 can warm the server, but cannot be reused as live
    // media. Only the final advancing sample can be consumed at handoff.
    internal suspend fun advancingOpening(
        valid: () -> Boolean,
        remainingMs: () -> Long,
        retryUnchanged: Boolean = false,
        wait: suspend (Long) -> Unit = { delay(it) },
        read: suspend () -> RelayOpening?,
    ): RelayOpening? {
        if (!valid()) return null
        val first = read()?.window ?: return null
        if (!valid()) return null
        // Recheck near depletion. A fast reply sampled immediately after
        // the first segment rolls would expire before the player needs it.
        wait(maxOf(2_100L, remainingMs() - 800L))
        if (!valid()) return null
        val second = read() ?: return null
        if (!valid()) return null
        if (second.window?.advancedFrom(first) == true) return second
        // Two reads 2.1 s apart often hit the same 8 s segment. Only a
        // missing primary playlist warrants a third read, never a rewind.
        if (!retryUnchanged || second.window != first) return null
        wait(6_000L)
        if (!valid()) return null
        return read()?.takeIf { valid() && it.window?.advancedFrom(first) == true }
    }

    private suspend fun <T> fetch(
        request: Request, http: okhttp3.OkHttpClient = client, read: (Response) -> T?,
    ): T? = suspendCancellableCoroutine { cont ->
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resume(null)

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use {
                        val body = it.body ?: return@use null
                        if (!it.isSuccessful || body.contentLength() > MAX_BYTES ||
                            body.source().request(MAX_BYTES + 1)
                        ) null else read(it)
                    }
                } catch (_: IOException) {
                    null
                }
                cont.resume(result)
            }
        })
    }
}
