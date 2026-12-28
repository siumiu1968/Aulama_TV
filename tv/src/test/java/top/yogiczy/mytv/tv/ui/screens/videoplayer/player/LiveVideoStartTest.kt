package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveVideoStartTest {
    @Test fun aGuardedPictureWaitingForMoreMediaIsNotADecoderFailure() {
        val gate = LiveVideoStart()
        val floor = LiveEdge(10L, null)
        assertFalse(gate.awaitingLiveSupply(floor))
        assertFalse(gate.update(rendered = true, playing = false))
        assertTrue(gate.awaitingLiveSupply(floor))
        assertFalse(gate.awaitingLiveSupply(null))
        assertTrue(gate.update(rendered = false, playing = true))
        assertFalse(gate.awaitingLiveSupply(floor))
        assertFalse(gate.update(rendered = false, playing = false))
        assertFalse(gate.awaitingLiveSupply(floor))
    }

    @Test fun liveIoRecoveryCannotRewindToTheOldDefault() {
        val gate = LiveVideoStart()
        assertFalse(gate.wouldReplay(true, 21_856, 8_000))
        gate.update(rendered = true, playing = true)
        assertTrue(gate.wouldReplay(true, 21_856, 8_000))
        assertTrue(gate.wouldReplay(true, 19_861, 14_000))
        assertTrue(gate.wouldReplay(true, 21_856, Long.MIN_VALUE + 1))
        assertFalse(gate.wouldReplay(false, 21_856, 8_000))
        assertFalse(gate.wouldReplay(true, -900, 8_000))
        assertFalse(gate.wouldReplay(true, 7_800, 8_000))
        assertFalse(gate.wouldReplay(true, 8_400, 8_000))
    }

    @Test fun onlyLiveSessionsCanFailOverOnEnd() {
        assertTrue(isLiveSession(true, "https://example.org/channel.m3u8"))
        assertFalse(isLiveSession(false, "https://example.org/movie.m3u8"))
        assertFalse(isLiveSession(true, "https://example.org/channel.m3u8?PLAYSEEK=123"))
        assertFalse(isLiveSession(true, null))
    }

    @Test fun onlyAConfirmedStuckLivePlaylistSkipsTheLocalSeek() {
        val gate = LiveVideoStart()
        assertFalse(gate.switchStuckPlaylist(true, true, false))
        gate.update(rendered = true, playing = true)
        assertFalse(gate.switchStuckPlaylist(false, true, false))
        assertFalse(gate.switchStuckPlaylist(true, false, false))
        assertTrue(gate.switchStuckPlaylist(true, true, false))
    }

    @Test fun aRegressingPlaylistCannotSeekBackThroughPreviouslyPlayedLiveMedia() {
        val gate = LiveVideoStart()
        assertFalse(gate.switchStuckPlaylist(true, stuck = false, reset = true))
        gate.update(rendered = true, playing = true)
        assertFalse(gate.switchStuckPlaylist(false, stuck = false, reset = true))
        assertTrue(gate.switchStuckPlaylist(true, stuck = false, reset = true))
    }

    @Test fun oneBurstOfAudioCallbacksDoesNotReplaceAPlayingStream() {
        val window = AudioUnderrunWindow()
        assertEquals(1, window.record(20_200))
        assertEquals(0, window.record(20_220))
        assertEquals(0, window.record(20_300))
        assertEquals(2, window.record(22_000))
        assertEquals(3, window.record(25_000))
        assertEquals(1, window.record(41_000))
        window.clear()
        assertEquals(1, window.record(41_010))
    }

    @Test fun shortAudioBurstKeepsMovingLiveVideoButSustainedLossRecovers() {
        val window = AudioUnderrunWindow()
        for (i in 1..4) {
            window.record(i * 1_200L, 13_000 + i * 3)
            assertFalse(window.shouldRecover(20_772L))
        }
        window.record(6_000L, 13_015)
        assertTrue(window.shouldRecover(20_772L))
        window.record(26_000L, 14_000)
        assertFalse(window.shouldRecover(0L))
    }

    @Test fun lowReserveOrStalledOrUnknownVideoStillRecoversAtThreeEpisodes() {
        for (last in listOf(31, 30, 1, null)) {
            val window = AudioUnderrunWindow()
            window.record(1_200L, 25)
            window.record(2_400L, 30)
            assertFalse(window.shouldRecover(0L))
            window.record(3_600L, last)
            assertTrue(window.shouldRecover(500L))
            assertEquals(last != 31, window.shouldRecover(17_216L))
        }
    }

    @Test fun posterIsNotPlaybackAndRebufferDoesNotRestartLearning() {
        val gate = LiveVideoStart()
        assertFalse(gate.update(rendered = true, playing = false))
        assertTrue(gate.update(rendered = false, playing = true))
        assertFalse(gate.update(rendered = false, playing = false))
        assertFalse(gate.update(rendered = true, playing = true))
    }

    @Test fun audioAloneIsNotPlayback() {
        val gate = LiveVideoStart()
        assertFalse(gate.update(rendered = false, playing = true))
        assertTrue(gate.update(rendered = true, playing = true))
    }

    @Test fun expiredLivePositionRecoversOnceAfterTwoEmptySamples() {
        val gate = LiveVideoStart()
        repeat(2) { assertFalse(gate.recoverExpiredPosition(true, -850, 0)) }
        assertTrue(gate.update(rendered = true, playing = true))
        assertFalse(gate.recoverExpiredPosition(true, -850, 0))
        assertTrue(gate.recoverExpiredPosition(true, -15_850, 0))
        repeat(4) { assertFalse(gate.recoverExpiredPosition(true, -15_850, 0)) }
    }

    @Test fun neverSeekOnReplayPauseTransientDriftOrUsableBuffer() {
        val gate = LiveVideoStart()
        gate.update(rendered = true, playing = true)
        repeat(3) {
            assertFalse(gate.recoverExpiredPosition(true, -850, 0))
            assertFalse(gate.recoverExpiredPosition(false, -850, 0))
            assertFalse(gate.recoverExpiredPosition(true, -20, 0))
            assertFalse(gate.recoverExpiredPosition(true, -850, 1_500))
            assertFalse(gate.recoverExpiredPosition(true, Long.MIN_VALUE + 1, 0))
            assertFalse(gate.recoverExpiredPosition(true, 0, 0))
        }
    }
}
