package top.yogiczy.mytv.tv.ui.screens.main.components

import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.channel.ChannelQuality
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yogiczy.mytv.tv.ui.utils.IptvRouteProbeStatus

class MainContentPlaybackRecoveryPolicyTest {
    @Test fun legacyInputsRequireAProvenRelayAndNeverAcceptEmbeddedCredentials() {
        assertTrue(eligibleRelayInput("https://example.test/a", false))
        assertTrue(eligibleRelayInput("http://example.test/a", true))
        assertFalse(eligibleRelayInput("http://example.test/a", false))
        assertFalse(eligibleRelayInput("https://user@example.test/a", true))
        assertFalse(eligibleRelayInput("file:///tmp/playlist", true))
    }

    @Test fun neighboursYieldToPlaybackAndMeteredConnections() {
        assertTrue(canWarmNeighbours(5_000, false, true, false))
        for (buffer in listOf(-1L, 0L, 4_999L, Long.MAX_VALUE)) {
            assertFalse(canWarmNeighbours(buffer, false, true, false))
        }
        assertFalse(canWarmNeighbours(12_000, true, true, false))
        assertFalse(canWarmNeighbours(12_000, false, false, false))
        assertFalse(canWarmNeighbours(12_000, false, true, true))
    }

    @Test fun automaticRelayCanRecoverToAnotherSourceAfterFinalTransport() {
        assertTrue(hasAutomaticStallAlternative("auto", false, 60_000L, null, true))
        assertFalse(hasAutomaticStallAlternative("hk_relay", false, 0L, null, true))
        assertFalse(hasAutomaticStallAlternative("direct", false, 60_000L, null, true))
    }

    @Test fun autoUsesTransportBackupsAndGuestsOnlyUseFreshPositiveProbes() {
        val ready = IptvRouteProbeStatus.AVAILABLE
        assertTrue(hasAutomaticStallAlternative("auto", true, 90_000L, null))
        assertFalse(hasAutomaticStallAlternative("auto", false, 5_000L, ready))
        assertFalse(hasAutomaticStallAlternative("direct", true, 5_000L, null))
        assertTrue(hasAutomaticStallAlternative("direct", false, 15_000L, ready))
        assertFalse(hasAutomaticStallAlternative("direct", false, 30_001L, ready))
        listOf("hk_relay", "jp_relay", "sg_relay").forEach {
            assertFalse(hasAutomaticStallAlternative(it, true, 5_000L, ready))
        }
    }

    @Test fun recoveryOnlySkipsSameDecoderRetryForReadyAutomaticBackups() {
        val ready = IptvRouteProbeStatus.AVAILABLE
        assertTrue(preferStallBackup(true, true, 90_000, null))
        assertTrue(preferStallBackup(true, false, 12_000, ready))
        assertFalse(preferStallBackup(false, true, 10_000, ready))
        assertFalse(preferStallBackup(true, false, 31_000, ready))
        assertFalse(preferStallBackup(true, false, 12_000, IptvRouteProbeStatus.INCONCLUSIVE))
        assertFalse(preferStallBackup(true, false, 12_000, IptvRouteProbeStatus.UNAVAILABLE))
    }

    @Test fun pausedOrStalledTimeIsNeverCreditedAsStable() {
        assertEquals(0L, remainingStableWatchMs(0L, 0L))
        assertEquals(0L, remainingStableWatchMs(2_000L, 0L))
        assertEquals(0L, remainingStableWatchMs(61_000L, 60_000L))
        assertEquals(0L, remainingStableWatchMs(0L, 60_000L))
        assertEquals(45_000L, remainingStableWatchMs(105_000L, 60_000L))
    }

    @Test
    fun initialLoadingContinuesAcrossAttemptsAndNeverReturnsDuringRebuffer() {
        val opening = PlaybackOpening()
        val channel = Channel(id = "81", name = "Jade")
        opening.select(channel, null)
        opening.select(channel.copy(logo = "a"), null)
        assertTrue(opening.awaitingPicture)
        opening.firstFrame()
        opening.select(channel.copy(routes = listOf(httpRoute)), null)
        assertFalse(opening.awaitingPicture)
        opening.select(channel, 1000L)
        assertTrue(opening.awaitingPicture)
        opening.firstFrame()
        opening.select(channel, 1000L)
        assertFalse(opening.awaitingPicture)
        opening.select(Channel(id = "83", name = "News"), null)
        assertTrue(opening.awaitingPicture)
    }

    private val httpRoute = ChannelRoute(url = "https://example.org/live.m3u8", quality = ChannelQuality.FULL_HD)

    @Test
    fun exhaustedAlternateDecoderDoesNotRepeatCompleteReloadCycle() {
        assertFalse(shouldReloadCurrentCandidate("long-rebuffer", alternateModeTried = true))
        assertFalse(shouldReloadCurrentCandidate("ijk-playback-stalled", alternateModeTried = true))
        assertTrue(shouldReloadCurrentCandidate("long-rebuffer", alternateModeTried = false))
    }

    @Test
    fun `hard playback stalls force recovery`() {
        assertTrue(requiresImmediatePlaybackRecovery("first-frame-timeout"))
        assertTrue(requiresImmediatePlaybackRecovery("long-rebuffer"))
        assertTrue(requiresImmediatePlaybackRecovery("ijk-playback-stalled"))
        assertTrue(requiresImmediatePlaybackRecovery("ijk-decode-stalled"))
        assertTrue(requiresImmediatePlaybackRecovery("audio-underrun"))
        assertTrue(requiresImmediatePlaybackRecovery("video-output-stalled"))
        assertFalse(shouldReloadCurrentCandidate("video-output-stalled", alternateModeTried = true))
    }

    @Test
    fun `live completion switches to another source without replaying the last segment`() {
        assertTrue(requiresImmediatePlaybackRecovery("playlist-stuck"))
        assertFalse(shouldReloadCurrentCandidate("playlist-stuck"))
        assertTrue(requiresImmediatePlaybackRecovery("live-ended"))
        assertFalse(shouldReloadCurrentCandidate("live-ended"))
        assertFalse(shouldReloadCurrentCandidate("live-ended", alternateModeTried = true))
    }

    @Test
    fun `statistical buffering only switches to a clearly better route`() {
        assertFalse(requiresImmediatePlaybackRecovery("stall-threshold"))
        assertFalse(requiresImmediatePlaybackRecovery("buffer-ratio:0.200"))
        assertFalse(requiresImmediatePlaybackRecovery("ijk-av-sync-drift"))
        assertFalse(requiresImmediatePlaybackRecovery("ijk-slow-rendering"))
        assertFalse(requiresImmediatePlaybackRecovery("slow-rendering"))
        assertFalse(requiresImmediatePlaybackRecovery("dropped-frames"))
    }

    @Test
    fun `first frame exhaustion changes route while a later hard stall reloads once`() {
        assertFalse(shouldReloadCurrentCandidate("first-frame-timeout"))
        assertTrue(shouldReloadCurrentCandidate("long-rebuffer"))
        assertTrue(shouldReloadCurrentCandidate("ijk-playback-stalled"))
        assertFalse(shouldReloadCurrentCandidate("ijk-slow-rendering"))
    }

    @Test
    fun `same candidate reload is bounded until stable playback restores it`() {
        val budget = PlaybackRecoveryBudget()

        assertTrue(budget.tryUseCandidateReload("route-a|direct"))
        assertFalse(budget.tryUseCandidateReload("route-a|direct"))
        assertTrue(budget.tryUseCandidateReload("route-b|direct"))

        budget.restoreCandidateReload("route-a|direct")
        assertTrue(budget.tryUseCandidateReload("route-a|direct"))
    }

    @Test
    fun `explicit retry resets all candidate reload budgets`() {
        val budget = PlaybackRecoveryBudget()
        assertTrue(budget.tryUseCandidateReload("route-a|direct"))
        assertTrue(budget.tryUseCandidateReload("route-b|direct"))

        budget.reset()

        assertTrue(budget.tryUseCandidateReload("route-a|direct"))
        assertTrue(budget.tryUseCandidateReload("route-b|direct"))
    }

    @Test
    fun `soft degradation notice is emitted once until stable playback restores it`() {
        val budget = SoftDegradationNoticeBudget()

        assertTrue(budget.tryNotify("route-a|direct"))
        assertFalse(budget.tryNotify("route-a|direct"))
        assertTrue(budget.tryNotify("route-b|direct"))

        budget.restore("route-a|direct")
        assertTrue(budget.tryNotify("route-a|direct"))

        budget.reset()
        assertTrue(budget.tryNotify("route-b|direct"))
    }

    @Test
    fun `route revisit is limited to one extra pass`() {
        assertTrue(canStartRouteRevisit(currentPass = 0, routeCount = 4))
        assertFalse(canStartRouteRevisit(currentPass = 1, routeCount = 4))
        assertFalse(canStartRouteRevisit(currentPass = 0, routeCount = 1))
    }

    @Test
    fun `route revisit waits until five seconds after the previous attempt`() {
        assertEquals(3_000L, routeRevisitDelayMs(lastAttemptAt = 5_000L, now = 7_000L))
        assertEquals(0L, routeRevisitDelayMs(lastAttemptAt = 5_000L, now = 30_000L))
    }
}
