package top.yogiczy.mytv.tv.account

import java.io.IOException
import kotlinx.coroutines.runBlocking
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute
import okhttp3.Request
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class NowNewsPlaylistTest {
    private fun request(url: String) = Request.Builder().url(url).build()
    private val relay = "https://example.org/iptv/proxy?token=original"
    private fun candidate(url: String) =
        AulamaPlaybackCandidate("hk_relay", AulamaPlaybackTransport.RELAY, url, "HK")

    @Test fun refreshAppliesOnlyToNowAndItsRecognizedRelay() {
        assertTrue(ChannelRoute(NOW_NEWS_ENTRY).needsNowNewsRefresh)
        assertTrue(ChannelRoute(relay, relayHls = true, nowNewsRelayId = "hk_relay").needsNowNewsRefresh)
        assertFalse(ChannelRoute(relay, relayHls = true).needsNowNewsRefresh)
        assertFalse(ChannelRoute("$NOW_NEWS_ENTRY&other=1").needsNowNewsRefresh)
    }

    @Test fun standbyNeverFallsBackToExpiredOrWrongRegionTickets() = runBlocking {
        var time = 9_999L
        var calls = 0
        val probe = NowNewsRelayProbe("hk_relay", { time }) {
            when (++calls) {
                2 -> null
                3 -> candidate(relay).copy(id = "jp_relay")
                4 -> candidate(relay).copy(transport = AulamaPlaybackTransport.DIRECT)
                else -> candidate("$relay%2F$calls")
            }
        }
        repeat(2) { assertEquals("$relay%2F1", probe.current()?.url) }
        time++
        repeat(3) { assertNull(probe.current()) }
        assertEquals("$relay%2F5", probe.current()?.url)
        assertEquals(5, calls)
    }

    @Test fun onlyThePublicPlaylistChangesAcrossSegments() {
        var now = 91_000L
        val client = NowNewsPlaylist(NOW_NEWS_ENTRY, null, { now })
        val first = client.refresh(request(NOW_NEWS_ENTRY))
        assertEquals("$NOW_NEWS_ENTRY&t=9", first.url.toString())
        now = 100_000L
        assertEquals("$NOW_NEWS_ENTRY&t=10", client.refresh(request(NOW_NEWS_ENTRY)).url.toString())
        for (url in listOf("$NOW_NEWS_ENTRY&sig=signed", "https://example.org/part.ts", relay)) {
            val input = request(url)
            assertSame(input, client.refresh(input))
        }
    }

    @Test fun redirectedPlaylistKeepsItsCanonicalRefreshAddress() {
        var now = 35_000L
        val seen = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(NowNewsPlaylist(NOW_NEWS_ENTRY, null, { now }))
            .addInterceptor { chain ->
                seen += chain.request().url.toString()
                Response.Builder()
                    .request(request("https://example.org/cache"))
                    .protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body("#EXTM3U".toResponseBody()).build()
            }.build()
        var next = request(NOW_NEWS_ENTRY)
        repeat(2) {
            client.newCall(next).execute().use { next = it.request }
            now += 10_000L
        }
        assertEquals(listOf("$NOW_NEWS_ENTRY&t=3", "$NOW_NEWS_ENTRY&t=4"), seen)
    }

    @Test fun authorizedTicketsStayIntactForEachWindowAndChildrenNeverRenew() {
        var calls = 0
        var now = 10_001L
        val client = NowNewsPlaylist(relay, "hk_relay", { now }) {
            calls++
            candidate("$relay%2F$calls")
        }
        val initial = request(relay).newBuilder().header("Authorization", "Bearer fixture").build()
        val first = client.refresh(initial)
        assertNull(first.header("Authorization"))
        assertEquals("$relay%2F1", first.url.toString())
        assertEquals(first.url, client.refresh(initial).url)
        val child = request("https://example.org/iptv/proxy?token=segment")
        assertSame(child, client.refresh(child))
        assertEquals(1, calls)
        now += 10_000
        assertEquals("$relay%2F2", client.refresh(initial).url.toString())
        assertEquals(2, calls)
    }

    @Test fun rotatingPlaylistsRetainOnlyPreviouslyGrantedPlaybackEntryForRecovery() {
        val auth = AulamaPlaybackAuthorization
        val base = "https://aulama.org/hermes-api/iptv/hls?window="
        fun grant(index: Int) = AulamaPlanCandidate(
            "jp_relay", "JP", "$base$index", AulamaCandidateAuthorization.BEARER,
            AulamaPlaybackTransport.RELAY,
        )
        val original = grant(0)
        auth.clear()
        try {
            auth.bind(original, "fixture")
            auth.keepForPlayback(AulamaPlaybackPolicy.candidates(NOW_NEWS_ENTRY, true, listOf(original)))
            val session = checkNotNull(auth.sessionFor(original.url))
            var window = 0
            val playlist = NowNewsPlaylist(original.url, original.id, { window * 10_000L }) {
                val active = grant(window)
                auth.bind(active, "fixture")
                candidate(active.url).copy(id = active.id)
            }
            repeat(48) {
                window++
                val refreshed = playlist.refresh(request(original.url))
                assertEquals("Bearer fixture", refreshed.header("Authorization"))
            }
            // Media3 rebuilds its segment data source from the original route after a stall.
            assertSame(session, auth.sessionFor(original.url))
            assertNull(auth.sessionFor(grant(1).url))
            auth.clearForUrl(original.url)
            window++
            playlist.refresh(request(original.url))
            assertNull(auth.sessionFor(original.url))
            auth.clear()
            assertTrue(session.headers().isEmpty())
        } finally {
            auth.clear()
        }
    }

    @Test fun rotatingSignedRegionDoesNotEvictTheUntriedBearerBackup() {
        val auth = AulamaPlaybackAuthorization
        val standby = AulamaPlanCandidate(
            "jp_relay", "JP", "https://aulama.org/hermes-api/iptv/hls?entry=1",
            AulamaCandidateAuthorization.BEARER, AulamaPlaybackTransport.RELAY,
        )
        val signed = AulamaPlanCandidate(
            "sg_relay", "SG", relay,
            AulamaCandidateAuthorization.NONE, AulamaPlaybackTransport.RELAY,
        )
        val plan = AulamaPlaybackPolicy.candidates(NOW_NEWS_ENTRY, true, listOf(signed, standby))
        auth.clear()
        try {
            auth.bind(standby, "before")
            auth.keepForPlayback(plan)
            val originalSession = checkNotNull(auth.sessionFor(standby.url))
            var window = 0
            val playlist = NowNewsPlaylist(relay, signed.id, { window * 10_000L }) {
                val token = if (window < 60) "before" else "after"
                if (window == 60) auth.renew("before", "after")
                auth.bind(standby.copy(url = standby.url + "&window=$window"), token)
                candidate("$relay%2F$window").copy(id = signed.id)
            }
            repeat(80) {
                window++
                assertNull(playlist.refresh(request(relay)).header("Authorization"))
            }
            assertSame(originalSession, auth.sessionFor(standby.url))
            assertEquals("Bearer after", auth.headersFor(standby.url)["Authorization"])
            assertNull(auth.sessionFor(standby.url + "&window=1"))
            auth.keepForPlayback(emptyList())
            repeat(32) { auth.bind(standby.copy(url = standby.url + "&other=$it"), "after") }
            assertNull(auth.sessionFor(standby.url))
            auth.keepForPlayback(plan)
            assertNull(auth.sessionFor(standby.url))
            auth.bind(standby, "new-account")
            assertTrue(originalSession.headers().isEmpty())
            assertNotSame(originalSession, auth.sessionFor(standby.url))
        } finally {
            auth.clear()
        }
    }

    @Test fun invalidPlanCannotSendPlaybackCredentialsElsewhere() {
        for (result in listOf(null, candidate("https://other.example/iptv/proxy"),
            candidate(relay).copy(id = "sg_relay"), candidate(relay).copy(transport = AulamaPlaybackTransport.DIRECT))) {
            val client = NowNewsPlaylist(relay, "hk_relay", { 42L }) { result }
            assertTrue(runCatching { client.refresh(request(relay)) }.exceptionOrNull() is IOException)
        }
    }

    @Test fun tlsFailureUsesHttpsDestinationAndRemembersItWithoutForwardingHeaders() {
        var now = 30_000L
        val seen = mutableListOf<Request>()
        val client = OkHttpClient.Builder()
            .addInterceptor(NowNewsPlaylist(NOW_NEWS_ENTRY, null, { now }))
            .addInterceptor { chain ->
                val incoming = chain.request()
                seen += incoming
                if (seen.size == 1) throw javax.net.ssl.SSLHandshakeException("redirector unavailable")
                Response.Builder().request(incoming).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body("#EXTM3U".toResponseBody()).build()
            }.build()
        val canonical = request(NOW_NEWS_ENTRY).newBuilder().header("Authorization", "fixture")
            .header("Cookie", "test=1").header("Host", "cdn.qd.je").build()
        repeat(2) {
            client.newCall(canonical).execute().use { assertEquals(canonical.url, it.request.url) }
            now += 10_000L
        }
        assertEquals(3, seen.size)
        assertEquals("cdn.qd.je", seen.first().url.host)
        seen.drop(1).forEachIndexed { index, incoming ->
            assertEquals("https://cdn5.163189.xyz/163189.php?id=now&t=${index + 3}", incoming.url.toString())
            listOf("Authorization", "Cookie", "Host").forEach { assertNull(incoming.header(it)) }
        }
    }

    @Test fun childAndRelayFailuresNeverRetryOnPublicCdn() {
        for ((original, region, input) in listOf(
            Triple(NOW_NEWS_ENTRY, null, request("https://example.org/part.ts")),
            Triple(relay, "hk_relay", request(relay)),
        )) {
            var attempts = 0
            val client = OkHttpClient.Builder()
                .addInterceptor(NowNewsPlaylist(original, region) { candidate(relay) })
                .addInterceptor {
                    attempts++
                    throw IOException("offline")
                }.build()
            assertTrue(runCatching { client.newCall(input).execute() }.exceptionOrNull() is IOException)
            assertEquals(1, attempts)
        }
    }

    @Test fun transientPlanFailureRetriesOnceAndCachesOnlyValidResults() {
        var calls = 0
        val client = NowNewsPlaylist(relay, "hk_relay", { 10_000L }) {
            if (++calls == 2) candidate("$relay-new") else null
        }
        repeat(2) { assertEquals("$relay-new", client.refresh(request(relay)).url.toString()) }
        assertEquals(2, calls)
        val unavailable = NowNewsPlaylist(relay, "hk_relay", { 20_000L }) {
            calls++
            null
        }
        assertTrue(runCatching { unavailable.refresh(request(relay)) }.exceptionOrNull() is IOException)
        assertEquals(4, calls)
    }
}
