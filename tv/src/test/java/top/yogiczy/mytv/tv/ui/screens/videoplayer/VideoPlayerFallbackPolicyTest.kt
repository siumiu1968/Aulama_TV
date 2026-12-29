package top.yogiczy.mytv.tv.ui.screens.videoplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yogiczy.mytv.tv.ui.utils.IptvDegradationReason
import top.yogiczy.mytv.tv.ui.utils.IptvPlaybackHealthPolicy
import top.yogiczy.mytv.core.data.entities.channel.ChannelQuality
import top.yogiczy.mytv.tv.ui.utils.Configs
import top.yogiczy.mytv.tv.ui.utils.IptvPlaybackMode

class VideoPlayerFallbackPolicyTest {
    @Test fun aBlankPreferredRelayMayUseNormalRecoveryOnlyAfterTheHdDeadline() {
        fun eligible(
            elapsed: Long = 15_000L, quality: ChannelQuality? = ChannelQuality.FULL_HD,
            missing: Boolean = true, queued: Long = 0L, automatic: Boolean = true, backup: Boolean = true,
        ) = canExpireBlankRelay(elapsed, quality, missing, queued, automatic, backup)
        assertTrue(eligible())
        assertTrue(eligible(elapsed = 21_000L))
        assertFalse(eligible(elapsed = 14_999L))
        assertFalse(eligible(quality = ChannelQuality.UHD_4K))
        assertFalse(eligible(quality = ChannelQuality.UNKNOWN))
        assertFalse(eligible(quality = null))
        assertFalse(eligible(missing = false))
        assertFalse(eligible(queued = 1L))
        assertFalse(eligible(queued = -1L))
        assertFalse(eligible(automatic = false))
        assertFalse(eligible(backup = false))
    }

    @Test fun aLateManifestCancelsTheSelectedRegionStartupProbe() {
        assertFalse(overdueInitialPlaylist(11_999L, false))
        assertTrue(overdueInitialPlaylist(12_000L, false))
        assertFalse(overdueInitialPlaylist(13_000L, true))
        assertFalse(overdueInitialPlaylist(13_000L, null))
    }

    @Test fun aLiveDecoderSwitchAfterLosingPictureDoesNotStartAnotherColdTune() {
        assertEquals(7_000L, decoderSwitchTimeoutMs(30_000L, interrupted = true) { true })
        assertEquals(7_000L, decoderSwitchTimeoutMs(15_000L, interrupted = true) { true })
        assertEquals(5_000L, decoderSwitchTimeoutMs(5_000L, interrupted = true) { true })
    }

    @Test fun coldDecoderStartsAndTheLastUsableRouteKeepTheirOriginalTimeout() {
        assertEquals(30_000L, decoderSwitchTimeoutMs(30_000L, interrupted = false) { error("cold tune") })
        assertEquals(30_000L, decoderSwitchTimeoutMs(30_000L, interrupted = true) { false })
    }

    @Test fun aRecoveredLiveStreamIsNotInterruptedByTheMinuteCheck() {
        val policy = IptvPlaybackHealthPolicy
        var window = policy.onFirstFrame(policy.start(0), 0)
        for ((start, end) in listOf(4_222L to 14_931L, 40_075L to 45_494L)) {
            window = policy.onBuffering(window, true, start)
            window = policy.onBuffering(window, false, end)
        }
        val ratio = requireNotNull(policy.evaluate(window, 60_000L))
        assertTrue(ratio is IptvDegradationReason.ExcessiveBuffering)
        assertFalse(shouldActOnPlaybackHealth(ratio, false) { error("already recovered") })
        val stalled = policy.onBuffering(window, true, 48_000L)
        val repeated = requireNotNull(policy.evaluate(stalled, 48_000L))
        assertEquals(IptvDegradationReason.RepeatedStalls, repeated)
        assertTrue(shouldActOnPlaybackHealth(repeated, true) { true })
        assertFalse(shouldActOnPlaybackHealth(repeated, true) { false })
        assertFalse(shouldActOnPlaybackHealth(repeated, false) { true })
        val hard = requireNotNull(policy.evaluate(stalled, 60_000L))
        assertEquals(IptvDegradationReason.LongRebuffer, hard)
        assertTrue(shouldActOnPlaybackHealth(hard, true) { false })
    }

    @Test fun exhaustedLiveQueueUsesRemainingTransportBeforeReopeningDecoder() {
        for (queued in listOf(0L, 500L)) {
            assertTrue(preferStallTransport("long-rebuffer", queued, { true }) { false })
            assertFalse(preferStallTransport("long-rebuffer", queued, { false }) { false })
        }
        for (queued in listOf(-1L, 501L, 4_000L)) {
            assertFalse(preferStallTransport("long-rebuffer", queued, { true }) { false })
        }
        assertFalse(preferStallTransport("audio-underrun", 0L, { true }) { false })
    }

    @Test fun expiredWindowAndHttpFailureAreNotDecoderFailures() {
        for (error in listOf("ERROR_CODE_BEHIND_LIVE_WINDOW", "ERROR_CODE_IO_BAD_HTTP_STATUS")) {
            assertFalse(shouldTryPlaybackModeFallbackForRoute(
                ChannelQuality.UHD_4K, IptvPlaybackMode.MEDIA3, error, 0, backupAvailable = true,
            ))
        }
        assertTrue(shouldTryPlaybackModeFallbackForRoute(
            ChannelQuality.UHD_4K, IptvPlaybackMode.MEDIA3, "ERROR_CODE_DECODING_FAILED", 4003,
            backupAvailable = true,
        ))
    }

    @Test fun nowRefreshSurvivesLearnedSoftwareModeAndSkipsIncompatibleFallbacks() {
        for (mode in IptvPlaybackMode.entries) {
            assertEquals(IptvPlaybackMode.MEDIA3, selectPlaybackModeForRoute(
                ChannelQuality.FULL_HD, mode, Configs.VideoPlayerType.IJK,
                requiresTvbHlsSession = false, sdkInt = 34, needsNowNewsRefresh = true,
            ))
        }
        assertTrue(playbackModeFallbackCandidates(
            ChannelQuality.FULL_HD, IptvPlaybackMode.MEDIA3, 34, needsNowNewsRefresh = true,
        ).isEmpty())
        assertTrue(IptvPlaybackMode.IJK in playbackModeFallbackCandidates(
            ChannelQuality.FULL_HD, IptvPlaybackMode.MEDIA3, 34,
        ))
    }

    @Test fun firstTuneKeepsDecoderGraceUnlessTheRelayNeverReturnedAPlaylist() {
        assertTrue(RelayCheckpoint.INITIAL.applies(false))
        assertFalse(RelayCheckpoint.INITIAL.applies(true))
        assertFalse(RelayCheckpoint.INITIAL.applies(null))
        for (state in listOf(true, false, null)) {
            assertFalse(RelayCheckpoint.SKIP.applies(state))
            assertTrue(RelayCheckpoint.RETRY.applies(state))
        }
    }

    @Test fun relayRetryMustHaveActiveVideoBeforeDeclaringAMissingPicture() {
        assertTrue(missingRelayPicture(true, false, 1920, 1080, true))
        assertFalse(missingRelayPicture(false, false, 1920, 1080, true))
        assertFalse(missingRelayPicture(true, true, 1920, 1080, true))
        assertFalse(missingRelayPicture(true, false, 0, 0, true))
        assertFalse(missingRelayPicture(true, false, 1920, 1080, false))
    }

    @Test fun failedHandshakeWithAnAlternateRouteSkipsAnotherDecoderTimeout() {
        assertFalse(shouldTryPlaybackModeFallbackForRoute(
            ChannelQuality.UHD_4K, IptvPlaybackMode.MEDIA3, "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED",
            2001, backupAvailable = false, transportFailure = true,
        ))
    }

    @Test fun softwareOverrideIsAppliedOnceAndNeverToUhd() {
        val soft = IptvPlaybackMode.IJK_SOFTWARE
        val hardware = IptvPlaybackMode.IJK
        val media3 = IptvPlaybackMode.MEDIA3
        assertEquals(soft, effectivePlaybackMode(hardware, ChannelQuality.FULL_HD, true))
        assertEquals(hardware, effectivePlaybackMode(hardware, ChannelQuality.FULL_HD, false))
        assertEquals(hardware, effectivePlaybackMode(soft, ChannelQuality.UHD_4K, true))
        assertEquals(media3, effectivePlaybackMode(media3, ChannelQuality.FULL_HD, true))
        val alternatives = playbackModeFallbackCandidates(ChannelQuality.FULL_HD, media3, 34)
            .map { effectivePlaybackMode(it, ChannelQuality.FULL_HD, true) }
            .filterNot { it in setOf(media3, soft) }
        assertTrue(alternatives.isEmpty())
    }

    @Test
    fun noMediaAtFirstFrameDeadlineMovesToBackupWithoutAnotherDecoderTimeout() {
        assertFalse(shouldTryFirstFrameDecoderFallback(ChannelQuality.FULL_HD, 0, 0))
        assertTrue(shouldTryFirstFrameDecoderFallback(ChannelQuality.FULL_HD, 1920, 1080))
        assertTrue(shouldTryFirstFrameDecoderFallback(ChannelQuality.UHD_4K, 0, 0))
        assertFalse(shouldTryFirstFrameDecoderFallback(ChannelQuality.UHD_4K, 0, 0, recoveringLive = true))
        assertTrue(shouldTryFirstFrameDecoderFallback(ChannelQuality.UHD_4K, 3840, 2160, recoveringLive = true))
    }

    @Test
    fun `engine timeout remains a delayed safety net after health deadline`() {
        assertEquals(20_000L, engineFirstFrameTimeoutMs(15_000L))
    }

    @Test
    fun `network and timeout failures move to next transport`() {
        assertFalse(shouldTryPlaybackModeFallback("LOAD_TIMEOUT", 10003))
        assertFalse(shouldTryPlaybackModeFallback("ERROR_CODE_IO_UNSPECIFIED", 2001))
        assertFalse(shouldTryPlaybackModeFallback("IJKPlayerError", -1004))
    }

    @Test
    fun connectionFailuresBypassDecoderRetryOnlyWithAnAutomaticAlternative() {
        fun fallback(name: String, backup: Boolean) = shouldTryPlaybackModeFallbackForRoute(
            ChannelQuality.UHD_4K, IptvPlaybackMode.MEDIA3, name, 2001, backup,
        )
        assertFalse(fallback("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED", true))
        assertFalse(fallback("ERROR_CODE_IO_BAD_HTTP_STATUS", true))
        assertFalse(fallback("ERROR_CODE_IO_UNSPECIFIED", true))
        assertTrue(fallback("ERROR_CODE_IO_UNSPECIFIED", false))
        assertTrue(fallback("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED", false))
        assertTrue(fallback("ERROR_CODE_DECODING_FAILED", true))
    }

    @Test
    fun `4K Media3 failure without an alternative gives the same route one IJK attempt`() {
        assertTrue(
            shouldTryPlaybackModeFallbackForRoute(
                quality = ChannelQuality.UHD_4K,
                currentMode = IptvPlaybackMode.MEDIA3,
                errorCodeName = "ERROR_CODE_IO_UNSPECIFIED",
                errorCode = 2001,
            ),
        )
        assertFalse(
            shouldTryPlaybackModeFallbackForRoute(
                quality = ChannelQuality.UHD_4K,
                currentMode = IptvPlaybackMode.IJK,
                errorCodeName = "ERROR_CODE_IO_UNSPECIFIED",
                errorCode = 2001,
            ),
        )
    }

    @Test
    fun `decoder and unsupported errors try a compatible player`() {
        assertTrue(shouldTryPlaybackModeFallback("ERROR_CODE_DECODING_FAILED", 4003))
        assertTrue(shouldTryPlaybackModeFallback("AUDIO_DECODER_UNAVAILABLE", 10004))
        assertTrue(shouldTryPlaybackModeFallback("IJKPlayerError", -1010))
    }

    @Test
    fun `4K can try the other hardware player once regardless of learned start mode`() {
        assertEquals(
            IptvPlaybackMode.MEDIA3,
            selectPlaybackModeForRoute(
                quality = ChannelQuality.UHD_4K,
                preferredMode = null,
                configuredType = Configs.VideoPlayerType.IJK,
                requiresTvbHlsSession = false,
                sdkInt = 33,
            ),
        )
        assertEquals(
            listOf(IptvPlaybackMode.IJK),
            playbackModeFallbackCandidates(ChannelQuality.UHD_4K, IptvPlaybackMode.MEDIA3),
        )
        assertEquals(
            listOf(IptvPlaybackMode.MEDIA3),
            playbackModeFallbackCandidates(
                ChannelQuality.UHD_4K,
                IptvPlaybackMode.IJK,
                sdkInt = 33,
            ),
        )
        assertTrue(
            playbackModeFallbackCandidates(
                ChannelQuality.UHD_4K,
                IptvPlaybackMode.IJK,
                sdkInt = 23,
            ).isEmpty(),
        )
    }

    @Test
    fun `4K route that previously rendered with IJK reuses IJK immediately`() {
        assertEquals(
            IptvPlaybackMode.IJK,
            selectPlaybackModeForRoute(
                quality = ChannelQuality.UHD_4K,
                preferredMode = IptvPlaybackMode.IJK,
                configuredType = Configs.VideoPlayerType.MEDIA3,
                requiresTvbHlsSession = false,
                sdkInt = 33,
            ),
        )
    }

    @Test
    fun `software IJK is never selected for 4K`() {
        assertEquals(
            IptvPlaybackMode.MEDIA3,
            selectPlaybackModeForRoute(
                quality = ChannelQuality.UHD_4K,
                preferredMode = IptvPlaybackMode.IJK_SOFTWARE,
                configuredType = Configs.VideoPlayerType.IJK,
                requiresTvbHlsSession = false,
                sdkInt = 33,
            ),
        )
    }

    @Test
    fun `non 4K IJK stall changes engine before trying software decode`() {
        assertEquals(
            listOf(IptvPlaybackMode.MEDIA3, IptvPlaybackMode.IJK_SOFTWARE),
            playbackModeFallbackCandidates(ChannelQuality.FULL_HD, IptvPlaybackMode.IJK),
        )
    }

    @Test
    fun `starvation prefers a backup without suppressing decoder recovery on other faults`() {
        for (reason in listOf("audio-underrun", "long-rebuffer")) {
            assertTrue(preferStallTransport(reason) { true })
            assertFalse(preferStallTransport(reason) { false })
            assertTrue(shouldTryPlaybackModeFallbackForDegradation(reason))
        }
        for (reason in listOf("ijk-decode-stalled", "video-output-stalled", "first-frame-timeout")) {
            assertFalse(preferStallTransport(reason) { error("No route lookup for decoder faults") })
        }
    }

    @Test
    fun `low fps keeps rendering while hard stalls can change engine`() {
        assertFalse(shouldTryPlaybackModeFallbackForDegradation("ijk-slow-rendering"))
        assertFalse(shouldTryPlaybackModeFallbackForDegradation("ijk-av-sync-drift"))
        assertFalse(shouldTryPlaybackModeFallbackForDegradation("slow-rendering"))
        assertFalse(shouldTryPlaybackModeFallbackForDegradation("dropped-frames"))
        assertTrue(shouldTryPlaybackModeFallbackForDegradation("video-output-stalled"))
        assertFalse(shouldTryPlaybackModeFallbackForDegradation("live-ended"))
        assertFalse(shouldTryPlaybackModeFallbackForDegradation("playlist-stuck"))
        assertTrue(shouldTryPlaybackModeFallbackForDegradation("long-rebuffer"))
        assertTrue(shouldTryPlaybackModeFallbackForDegradation("ijk-playback-stalled"))
        assertTrue(shouldTryPlaybackModeFallbackForDegradation("ijk-decode-stalled"))
        assertTrue(shouldTryPlaybackModeFallbackForDegradation("audio-underrun"))
    }
}
