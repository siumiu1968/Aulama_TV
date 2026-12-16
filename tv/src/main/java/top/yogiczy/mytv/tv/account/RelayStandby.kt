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
        wait(if (startup) 3_000 else 1_500)
        if (!stillNeeded()) return false
        val first = read() ?: return false
        wait(if (startup) 4_000 else 3_500)
        if (!stillNeeded()) return false
        val newer = read() ?: return false
        return newer.advancedFrom(first) && stillNeeded()
    }

    // At most two playlist checks. A fast negative answer must not cancel
    // a slower valid one, and a winner cancels the other HTTP call immediately.
    internal suspend fun firstReady(
        candidates: List<AulamaPlaybackCandidate>,
        check: suspend (AulamaPlaybackCandidate) -> Boolean,
    ): AulamaPlaybackCandidate? = coroutineScope {
        val limited = candidates.takeWhile { it.transport == AulamaPlaybackTransport.RELAY }
            .distinctBy { it.id }.take(2)
        val results = Channel<AulamaPlaybackCandidate?>(limited.size)
        val jobs = limited.map { candidate ->
            launch { results.send(candidate.takeIf { check(it) }) }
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
    ): Boolean {
        if (candidate.transport != AulamaPlaybackTransport.RELAY ||
            !candidate.url.startsWith("https://") || !AulamaSyncProtocol.isSafePlanUrl(candidate.url)
        ) return false
        return withTimeoutOrNull(11_000L) {
            confirm(startup, stillNeeded) {
                val auth = AulamaPlaybackAuthorization.headersFor(candidate.url)
                if (candidate.authorization == AulamaCandidateAuthorization.BEARER && auth.isEmpty()) {
                    return@confirm null
                }
                val request = Request.Builder().url(candidate.url).apply {
                    auth.forEach { (key, value) -> header(key, value) }
                    header("Cache-Control", "no-cache")
                }.build()
                fetch(request)
            }
        } ?: false
    }

    // Never follow a media URL, launch another decoder or retain response data.
    private suspend fun fetch(request: Request): Window? = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resume(null)

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use {
                        val body = it.body ?: return@use null
                        if (!it.isSuccessful || body.contentLength() > MAX_BYTES ||
                            body.source().request(MAX_BYTES + 1)
                        ) null else window(body.source().readUtf8())
                    }
                } catch (_: IOException) {
                    null
                }
                cont.resume(result)
            }
        })
    }
}
