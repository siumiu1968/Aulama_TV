package top.yogiczy.mytv.tv.account

import okhttp3.Request
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute

internal object AulamaPlaybackAuthorization {
    private const val maxEntries = 32
    private val authorizedUrls = linkedSetOf<String>()
    private var session: RelaySession? = null

    // Hold the session that authorized this player, not a snapshot of the login
    // at tune time. A new login must never give an old player its credentials.
    internal class RelaySession(token: String) {
        @Volatile var token: String? = token
            private set

        fun replace(previous: String, next: String) {
            if (token == previous) token = next
        }

        fun revoke() { token = null }

        fun headers(): Map<String, String> =
            token?.let { mapOf("Authorization" to "Bearer $it") }.orEmpty()

        fun forRequest(request: Request): Request {
            val original = request.header("Authorization") ?: return request
            if (!original.startsWith("Bearer ")) return request
            val current = token.takeIf { AulamaSyncProtocol.isTrustedBearerTarget(request.url.toString()) }
            if (current == null) return request.newBuilder().removeHeader("Authorization").build()
            if (original == "Bearer $current") return request
            return request.newBuilder().header("Authorization", "Bearer $current").build()
        }
    }

    @Synchronized
    fun renew(previous: String, next: String) {
        session?.replace(previous, next)
    }

    @Synchronized
    fun sessionFor(url: String): RelaySession? = session?.takeIf { url in authorizedUrls }

    @Synchronized
    fun bind(candidate: AulamaPlanCandidate, accessToken: String) {
        if (candidate.transport == AulamaPlaybackTransport.DIRECT ||
            candidate.authorization != AulamaCandidateAuthorization.BEARER ||
            !AulamaSyncProtocol.isTrustedBearerTarget(candidate.url)
        ) {
            authorizedUrls.remove(candidate.url)
            return
        }
        if (session?.token != accessToken) {
            clear()
            session = RelaySession(accessToken)
        }
        authorizedUrls.add(candidate.url)
        if (authorizedUrls.size > maxEntries) authorizedUrls.remove(authorizedUrls.first())
    }

    @Synchronized
    fun headersFor(url: String, playlistEntry: String? = null): Map<String, String> {
        if (!AulamaSyncProtocol.isTrustedBearerTarget(url)) return emptyMap()
        val grant = sessionFor(url) ?: return emptyMap()
        // Each live window has a different signed URL. A player retry still uses
        // the original entry for segment headers. Keep it recent only if this
        // session already granted both URLs. Never restore a revoked entry.
        if (playlistEntry != null && authorizedUrls.remove(playlistEntry)) {
            authorizedUrls.add(playlistEntry)
        }
        return grant.headers()
    }

    @Synchronized
    fun clearForUrl(url: String) {
        authorizedUrls.remove(url)
    }

    @Synchronized
    fun clear() {
        session?.revoke()
        session = null
        authorizedUrls.clear()
    }
}

internal fun ChannelRoute.aulamaRequestHeaders(): Map<String, String> =
    requestHeaders + AulamaPlaybackAuthorization.headersFor(url)
