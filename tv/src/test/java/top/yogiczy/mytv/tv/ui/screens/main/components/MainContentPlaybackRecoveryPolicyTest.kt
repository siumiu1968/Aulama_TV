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
    @Test fun twoStandbySlotsMustNotBothCheckOneUpstream() {
        val primary = ChannelRoute("https://example.test/a", ChannelQuality.UHD_4K, "4K 主線")
        val mirror = primary.copy(url = "https://example.test/b", label = "4K 同上游直連")
        val hd = ChannelRoute("https://example.test/c", ChannelQuality.FULL_HD)
        val extra = hd.copy(url = "https://example.test/d")
        assertEquals(listOf(primary, hd), independentStandbys(sequenceOf(primary, mirror, hd, extra)))
        assertEquals(listOf(mirror, hd), independentStandbys(sequenceOf(mirror, primary, mirror, hd)))
        assertEquals(listOf(hd), independentStandbys(sequenceOf(hd, hd)))
        assertTrue(independentStandbys(emptySequence()).isEmpty())
    }

    @Test fun aSelectedRegionCanRetryASlowPlanWithinTheExistingLiveDeadline() {
        assertTrue(shouldRaceLivePlan("hk_relay", false, true) { false })
        assertFalse(shouldRaceLivePlan("hk_relay", true, true) { true })
        assertFalse(shouldRaceLivePlan("hk_relay", false, false) { true })
        assertFalse(shouldRaceLivePlan("direct", false, true) { true })
        assertFalse(shouldRaceLivePlan("auto", false, true) { false })
        assertTrue(shouldRaceLivePlan("auto", false, true) { true })
    }

    @Test fun advancingManifestCannotCancelBackupAfterSegmentStarvation() {
        assertFalse(canPollInterruptedFeed("long-rebuffer", terminal = false))
        assertTrue(canPollInterruptedFeed("long-rebuffer", terminal = true))
        assertTrue(canPollInterruptedFeed("playlist-stuck", terminal = false))
        assertTrue(canPollInterruptedFeed("playlist-stuck", terminal = true))
    }

    @Test fun recoveredRelayPreparesInParallelOnlyWhileAutomaticBackupIsStillTrying() {
        assertTrue(prepareCompetingRelay(relay = true, automatic = true, terminal = false))
        assertFalse(prepareCompetingRelay(relay = false, automatic = true, terminal = false))
        assertFalse(prepareCompetingRelay(relay = true, automatic = false, terminal = false))
        assertFalse(prepareCompetingRelay(relay = true, automatic = true, terminal = true))
    }

    @Test fun liveReturnPollsQuicklyThenBacksOffWithoutWaitingThirtySeconds() {
        assertEquals(1_000L, liveReturnDelayMs(0))
        assertEquals(2_000L, liveReturnDelayMs(30))
        assertEquals(5_000L, liveReturnDelayMs(100))
    }

    @Test fun aMirrorIsDeferredInEitherDirectionAndNeverDeleted() {
        val routes = listOf(
            ChannelRoute("https://example.test/entry", ChannelQuality.UHD_4K, "4K 主線"),
            ChannelRoute("https://example.test/mirror", ChannelQuality.UHD_4K, "4K 備用1 · 同上游直連"),
            httpRoute, httpRoute.copy(url = "https://example.test/other"),
        )
        assertEquals(listOf(3, 2, 1), recoveryOrder(routes, 0, listOf(1, 3, 2), true))
        assertEquals(listOf(2, 0), recoveryOrder(routes, 1, listOf(0, 2), true))
        assertEquals(listOf(1, 2), recoveryOrder(routes, 0, listOf(1, 2), false))
        assertEquals(listOf(1), recoveryOrder(routes, 0, listOf(1), true))
        assertTrue(sharesLiveFeed(httpRoute, httpRoute.copy(label = "備用")))
        assertFalse(sharesLiveFeed(routes[0], routes[2]))
    }

    @Test fun staleLiveRecoveryRespectsExplicitSelectionAndRequiresAnIndependentSource() {
        assertTrue(bypassStaleFeed("playlist-stuck", true, true, true, false, false))
        assertFalse(bypassStaleFeed("playlist-stuck", false, true, true, true, true))
        assertFalse(bypassStaleFeed("playlist-stuck", true, false, true, true, true))
        assertFalse(bypassStaleFeed("playlist-stuck", true, true, false, true, false))
        assertFalse(bypassStaleFeed("long-rebuffer", true, true, true, false, false))
        assertTrue(bypassStaleFeed("long-rebuffer", true, true, true, false, true))
        assertTrue(bypassStaleFeed("first-frame-timeout", true, true, true, true, false))
        assertFalse(bypassStaleFeed("dropped-frames", true, true, true, true, true))
    }

    @Test fun coldTuneTriesAnIndependentFeedOnlyWhenVerifiedOrTheManifestDeadlineWasMissed() {
        val reason = "first-frame-timeout"
        assertTrue(bypassStaleFeed(reason, true, false, true, false, true))
        assertTrue(bypassStaleFeed(reason, true, false, true, false, false, missedManifestDeadline = true))
        assertFalse(bypassStaleFeed(reason, true, false, true, true, false))
        assertFalse(bypassStaleFeed(reason, true, false, false, true, true, missedManifestDeadline = true))
        assertFalse(bypassStaleFeed(reason, false, false, true, true, true, missedManifestDeadline = true))
        assertFalse(bypassStaleFeed("source-error", true, false, true, true, false, missedManifestDeadline = true))
    }

    @Test fun missingPlaylistAfterPlaybackMaySkipMirrorsButNeverOverrideManualSelection() {
        fun bypass(auto: Boolean = true, independent: Boolean = true, overdue: Boolean = true) =
            bypassStaleFeed(
                "first-frame-timeout", auto, alreadyPlaying = true, independentBackup = independent,
                previousRelayFailed = false, verified = false, missedManifestDeadline = overdue,
            )
        assertTrue(bypass())
        assertFalse(bypass(overdue = false))
        assertFalse(bypass(independent = false))
        assertFalse(bypass(auto = false))
    }

    @Test fun coldSourceErrorUsesAnAlreadyVerifiedIndependentBackupOnlyOnAutomaticLive() {
        assertTrue(bypassStaleFeed("source-error", true, false, true, false, true))
        assertFalse(bypassStaleFeed("source-error", true, false, true, true, false))
        assertFalse(bypassStaleFeed("source-error", false, false, true, true, true))
        assertFalse(bypassStaleFeed("source-error", true, false, false, true, true))
    }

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

    @Test fun regionalStandbyRequiresAPlayingAutomaticSourceOnTheSelectedRelay() {
        fun eligible(
            pref: String = "hk_relay", id: String = pref, auto: Boolean = true, live: Boolean = true,
            started: Boolean = true, pass: Int = 0,
        ) = mayCheckRegionalBackup(pref, id, auto, live, started, pass)

        assertTrue(eligible())
        assertTrue(eligible("sg_relay"))
        assertFalse(eligible("direct"))
        assertFalse(eligible("auto"))
        assertFalse(eligible(id = "jp_relay"))
        assertFalse(eligible(auto = false))
        assertFalse(eligible(live = false))
        assertFalse(eligible(started = false))
        assertFalse(eligible(pass = 1))
    }

    @Test fun missingInitialPlaylistMayUseAnIndependentBackupOnlyWithinTheSelectedRegion() {
        fun eligible(manual: Boolean = false, current: String = "hk_relay", pass: Int = 0) =
            mayCheckRegionalBackup("hk_relay", current, !manual, true, false, pass, missingPlaylist = true)
        assertTrue(eligible())
        assertFalse(eligible(manual = true))
        assertFalse(eligible(current = "sg_relay"))
        assertFalse(eligible(pass = 1))
    }

    @Test fun selectedRelayReusesOnlyTheFreshRecoveryOpening() {
        for (id in listOf("hk_relay", "jp_relay", "sg_relay")) {
            assertTrue(canReuseLivePlan(id, retrying = true, verifiedOpening = true))
            assertFalse(canReuseLivePlan(id, retrying = true, verifiedOpening = false))
            assertFalse(canReuseLivePlan(id, retrying = false, verifiedOpening = true))
        }
        assertFalse(canReuseLivePlan("direct", true, true))
        assertFalse(canReuseLivePlan("unknown", true, true))
        assertTrue(canReuseLivePlan("auto", false, false))
        assertTrue(canReuseLivePlan("auto", true, false))
    }

    @Test fun onlyAFreshIndependentSourceStillInTheQueueCanTakeOverOnASelectedRelay() {
        val primary = ChannelRoute("https://example.test/main", ChannelQuality.UHD_4K, "4K 主線")
        val alias = ChannelRoute("https://example.test/mirror", ChannelQuality.UHD_4K, "同上游直連")
        val backup = ChannelRoute("https://example.test/other", ChannelQuality.FULL_HD)
        val routes = listOf(primary, alias, backup)
        fun choose(url: String?, options: List<Int> = listOf(1, 2)) =
            regionalBackupIndex(primary, routes, options, url)

        assertEquals(2, choose(backup.url))
        assertEquals(null, choose(null))
        assertEquals(null, choose(alias.url))
        assertEquals(null, choose(primary.url, listOf(0, 1)))
        assertEquals(null, choose(backup.url, listOf(1)))
        assertEquals(null, choose(backup.url, listOf(9)))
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
