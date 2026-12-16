package top.yogiczy.mytv.tv.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AulamaSyncMergePolicyTest {
    @Test
    fun slowDirectStartupCanProbeTwoBackupsOnlyUntilFirstFrame() {
        assertEquals(0, AulamaPlaybackPolicy.startupProbeLimit("direct", false, 2_499))
        assertEquals(2, AulamaPlaybackPolicy.startupProbeLimit("direct", false, 2_500))
        assertEquals(0, AulamaPlaybackPolicy.startupProbeLimit("direct", true, 10_000))
        assertEquals(0, AulamaPlaybackPolicy.startupProbeLimit("auto", false, 10_000))
        assertEquals(0, AulamaPlaybackPolicy.startupProbeLimit("hk_relay", false, 10_000))
    }

    @Test
    fun forcedDirectDoesNotTriggerFullRescans() {
        for (preference in listOf("auto", "direct", "hk_relay")) {
            assertEquals(false, AulamaPlaybackPolicy.mayProbeDirect(preference, false))
        }
        assertEquals(false, AulamaPlaybackPolicy.mayProbeDirect("auto", true))
        assertEquals(false, AulamaPlaybackPolicy.mayProbeDirect("hk_relay", true))
        assertEquals(true, AulamaPlaybackPolicy.mayProbeDirect("direct", true))
    }

    @Test
    fun latePlanOnlyAddsAuthorizedBackupsAfterThePlayingDirectSource() {
        val playing = AulamaPlaybackPolicy.candidates("https://example.test/play", false, emptyList()).single()
        val relay = playing.copy(id = "hk_relay", transport = AulamaPlaybackTransport.RELAY,
            url = "https://example.test/backup")
        val fresh = listOf(relay, playing.copy(url = "https://example.test/other"), relay)
        assertEquals(listOf(playing, relay), AulamaPlaybackPolicy.appendRelayBackups(playing, playing.url, fresh, true))
        assertEquals(listOf(playing), AulamaPlaybackPolicy.appendRelayBackups(playing, playing.url, fresh, false))
        assertEquals(listOf(playing), AulamaPlaybackPolicy.appendRelayBackups(playing, playing.url, emptyList(), true))
    }

    @Test
    fun stalePlanCannotReplaceTheCurrentChannelOrTransport() {
        val direct = AulamaPlaybackPolicy.candidates("https://example.test/news", false, emptyList()).single()
        val relay = direct.copy(id = "hk_relay", transport = AulamaPlaybackTransport.RELAY)
        val plan = listOf(relay)
        assertNull(AulamaPlaybackPolicy.appendRelayBackups(direct, "https://example.test/old", plan, true))
        assertNull(AulamaPlaybackPolicy.appendRelayBackups(relay, direct.url, plan, true))
        assertNull(AulamaPlaybackPolicy.appendRelayBackups(null, direct.url, plan, true))
    }

    @Test
    fun `automatic transport keeps direct first and includes every website relay`() {
        val candidates = listOf("jp_relay", "direct", "sg_relay", "hk_relay").map { id ->
            AulamaPlaybackCandidate(
                id = id,
                transport = if (id == "direct") AulamaPlaybackTransport.DIRECT else AulamaPlaybackTransport.RELAY,
                url = "https://example.test/$id",
                label = id,
            )
        }
        assertEquals(
            listOf("direct", "hk_relay", "jp_relay", "sg_relay"),
            AulamaPlaybackPolicy.prioritize(candidates, "auto").map { it.id },
        )
        assertEquals(
            listOf("direct"),
            AulamaPlaybackPolicy.allowedTransportIds("auto", isSuperAdmin = false),
        )
    }

    @Test
    fun `independent additions and deletions merge without resurrecting base values`() {
        val base = AulamaSyncPayload(favorites = listOf("Jade", "News"))
        val local = AulamaSyncPayload(favorites = listOf("Jade", "ViuTV"))
        val remote = AulamaSyncPayload(favorites = listOf("Jade", "News", "HOY"))

        assertEquals(
            listOf("Jade", "ViuTV", "HOY"),
            AulamaSyncMergePolicy.merge(base, local, remote).favorites,
        )
    }

    @Test
    fun `simultaneous priority edits preserve local order then remote alternatives`() {
        val base = AulamaSyncPayload(
            routePriorities = mapOf("Jade" to listOf("route-1")),
        )
        val local = AulamaSyncPayload(
            routePriorities = mapOf("Jade" to listOf("route-2", "route-1")),
        )
        val remote = AulamaSyncPayload(
            routePriorities = mapOf("Jade" to listOf("route-3", "route-1")),
        )

        assertEquals(
            listOf("route-2", "route-1", "route-3"),
            AulamaSyncMergePolicy.merge(base, local, remote).routePriorities["Jade"],
        )
    }

    @Test
    fun `unchanged local value accepts remote deletion`() {
        val source = AulamaCustomSource("home", "Home", "https://example.com/home.m3u")
        val base = AulamaSyncPayload(customSources = listOf(source))
        val local = AulamaSyncPayload(customSources = listOf(source))

        assertEquals(
            emptyList<AulamaCustomSource>(),
            AulamaSyncMergePolicy.merge(base, local, AulamaSyncPayload()).customSources,
        )
    }

    @Test
    fun `super admin tries server relays before direct while regular users stay direct`() {
        val plan = listOf(
            AulamaPlanCandidate(
                id = "hk_relay",
                region = "HK",
                url = "https://hk-edge.example/signed/live.m3u8?token=short-lived",
                authorization = AulamaCandidateAuthorization.NONE,
                transport = AulamaPlaybackTransport.RELAY,
            ),
            AulamaPlanCandidate(
                id = "jp_relay",
                region = "JP",
                url = "https://aulama.org/hermes-api/iptv/hls?relay=jp",
                authorization = AulamaCandidateAuthorization.BEARER,
                transport = AulamaPlaybackTransport.RELAY,
            ),
            AulamaPlanCandidate(
                id = "direct",
                region = "direct",
                url = "https://origin.example/stream",
                authorization = AulamaCandidateAuthorization.NONE,
                transport = AulamaPlaybackTransport.DIRECT,
            ),
        )
        val admin = AulamaPlaybackPolicy.candidates(
            directUrl = "https://origin.example/stream",
            isSuperAdmin = true,
            plan = plan,
        )
        val regular = AulamaPlaybackPolicy.candidates(
            directUrl = "https://origin.example/stream",
            isSuperAdmin = false,
            plan = plan,
        )

        assertEquals(
            listOf(
                AulamaPlaybackTransport.RELAY,
                AulamaPlaybackTransport.RELAY,
                AulamaPlaybackTransport.DIRECT,
            ),
            admin.map { it.transport },
        )
        assertEquals(listOf(AulamaPlaybackTransport.DIRECT), regular.map { it.transport })
        assertEquals(listOf("香港中轉", "日本中轉", "直接連線"), admin.map { it.label })
    }

    @Test
    fun `direct is default while admin relay choices include website fallback regions`() {
        val candidates = listOf(
            AulamaPlaybackCandidate(
                id = "hk_relay",
                transport = AulamaPlaybackTransport.RELAY,
                url = "https://hk.example/live",
                label = "香港中轉",
            ),
            AulamaPlaybackCandidate(
                id = "jp_relay",
                transport = AulamaPlaybackTransport.RELAY,
                url = "https://jp.example/live",
                label = "日本中轉",
            ),
            AulamaPlaybackCandidate(
                id = "direct",
                transport = AulamaPlaybackTransport.DIRECT,
                url = "https://origin.example/live",
                label = "直接連線",
            ),
        )

        assertEquals(
            listOf("jp_relay", "hk_relay", "direct"),
            AulamaPlaybackPolicy.prioritize(candidates, "jp_relay").map { it.id },
        )
        assertEquals(
            listOf("direct"),
            AulamaPlaybackPolicy.prioritize(candidates, "direct").map { it.id },
        )
        assertEquals(
            listOf("hk_relay", "jp_relay", "direct"),
            AulamaPlaybackPolicy.prioritize(candidates, "hk_relay").map { it.id },
        )
        assertEquals(
            listOf("direct"),
            AulamaPlaybackPolicy.allowedTransportIds(
                preferenceId = AulamaPlaybackPolicy.DEFAULT_PREFERENCE_ID,
                isSuperAdmin = true,
            ),
        )
        assertEquals(
            listOf("jp_relay", "hk_relay", "sg_relay", "direct"),
            AulamaPlaybackPolicy.allowedTransportIds(
                preferenceId = "jp_relay",
                isSuperAdmin = true,
            ),
        )
        assertEquals(
            listOf("direct"),
            AulamaPlaybackPolicy.allowedTransportIds(
                preferenceId = "jp_relay",
                isSuperAdmin = false,
            ),
        )
    }
}
