package top.yogiczy.mytv.tv.account

import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute

// This public entry serves six 10-second segments with a 600-second CDN TTL.
// Keep the channel identity stable. Only the upstream manifest gets a time bucket.
internal const val NOW_NEWS_ENTRY = "https://cdn.qd.je/163189.php?id=now"

internal val ChannelRoute.needsNowNewsRefresh: Boolean
    get() = url == NOW_NEWS_ENTRY || nowNewsRelayId != null

private fun nowNewsWindow(timeMs: Long) = timeMs / 10_000L
internal fun nowNewsUrl(timeMs: Long) = "$NOW_NEWS_ENTRY&t=${nowNewsWindow(timeMs)}"

private suspend fun currentNowNewsRelay(id: String) =
    AulamaAccount.manager.playbackCandidates(NOW_NEWS_ENTRY, null, null, knownRelay = true)
        .firstOrNull { it.id == id && it.transport == AulamaPlaybackTransport.RELAY }

// A standby request must advance through the same signed windows as playback.
// Scope this reader to one recovery attempt and one region. Never edit a signed URL.
internal class NowNewsRelayProbe(
    private val id: String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val lookup: suspend (String) -> AulamaPlaybackCandidate? = ::currentNowNewsRelay,
) {
    private var window = -1L
    private var active: AulamaPlaybackCandidate? = null

    suspend fun current(): AulamaPlaybackCandidate? {
        val bucket = nowNewsWindow(clock())
        if (window != bucket) {
            val candidate = withTimeoutOrNull(4_500L) { lookup(id) } ?: return null
            if (candidate.id != id || candidate.transport != AulamaPlaybackTransport.RELAY) return null
            active = candidate
            window = bucket
        }
        return active
    }
}

// Installed only for this source. Relay addresses are signed, so use an authorized
// plan for the same region instead of modifying a signed URL or reusing a ticket.
internal class NowNewsPlaylist(
    private val original: String,
    private val relayId: String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val lookup: suspend (String) -> AulamaPlaybackCandidate? = ::currentNowNewsRelay,
) : Interceptor {
    private var window = -1L
    private var active = original
    @Volatile private var preferCdn = false

    internal fun refresh(request: Request): Request {
        // A segment download must never queue behind a ticket renewal.
        if (request.url.toString() != original) return request
        return refreshManifest(request)
    }

    @Synchronized
    private fun refreshManifest(request: Request): Request {
        val now = clock()
        val bucket = nowNewsWindow(now)
        if (relayId == null) {
            if (original != NOW_NEWS_ENTRY) return request
            return request.newBuilder().url(nowNewsUrl(now)).build()
        }
        if (window != bucket) {
            val next = try {
                // A transient plan failure must not end a healthy live session.
                // Both attempts share a single deadline and recheck entitlement.
                runBlocking {
                    withTimeoutOrNull(4_500L) {
                        lookup(relayId) ?: run {
                            delay(350L)
                            lookup(relayId)
                        }
                    }
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("Playlist refresh interrupted", e)
            } catch (e: java.util.concurrent.CancellationException) {
                throw IOException("Playlist refresh cancelled", e)
            } ?: throw IOException("Relay playlist unavailable")
            val refreshed = request.newBuilder().url(next.url).build().url
            if (next.id != relayId || next.transport != AulamaPlaybackTransport.RELAY ||
                !refreshed.isHttps || refreshed.host != request.url.host || refreshed.port != request.url.port ||
                refreshed.encodedPath != request.url.encodedPath || refreshed.username.isNotEmpty() ||
                refreshed.password.isNotEmpty()
            ) throw IOException("Unexpected playlist destination")
            active = next.url
            window = bucket
        }
        val builder = request.newBuilder().url(active).removeHeader("Authorization")
        AulamaPlaybackAuthorization.headersFor(active, playlistEntry = original).forEach { (key, value) -> builder.header(key, value) }
        return builder.build()
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val fresh = refresh(request)
        if (fresh === request) return chain.proceed(request)
        val response = if (relayId == null) loadPublicPlaylist(chain, fresh) else chain.proceed(fresh)
        // Both the public manifest and its proxied equivalent use absolute child
        // URIs. Keep Media3 reloading the canonical entry after a CDN redirect.
        return response.newBuilder().request(request).build()
    }

    // The redirector can fail during TLS setup even when its HTTPS destination
    // is healthy. Retry only the public playlist, never a signed relay or child.
    private fun loadPublicPlaylist(chain: Interceptor.Chain, fresh: Request): Response {
        val cdn = fresh.newBuilder()
            .url(fresh.url.newBuilder().host("cdn5.163189.xyz").build())
            .removeHeader("Host").removeHeader("Authorization").removeHeader("Cookie")
            .build()
        val useCdn = preferCdn
        return try {
            chain.proceed(if (useCdn) cdn else fresh)
        } catch (failure: IOException) {
            if (chain.call().isCanceled() || Thread.currentThread().isInterrupted) throw failure
            chain.proceed(if (useCdn) fresh else cdn).also {
                if (it.isSuccessful) preferCdn = !useCdn
            }
        }
    }
}
