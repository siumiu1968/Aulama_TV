package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoOutputWatchTest {
    @Test fun movingAudioAndNoVideoForTwoWholeIntervals() {
        val watch = VideoOutputWatch()
        assertFalse(watch.stalled(0, 3000, true))
        assertTrue(watch.stalled(0, 3000, true))
    }

    @Test fun playingButBothPictureAndClockStop() {
        val watch = VideoOutputWatch()
        assertFalse(watch.stalled(0, 0L, true))
        assertTrue(watch.stalled(0, 0L, true))
        watch.reset()
        assertFalse(watch.stalled(0, 0L, true))
        assertFalse(watch.stalled(0, 0L, false))
        assertFalse(watch.stalled(0, 0L, true))
    }

    @Test fun frameOutputHiddenViewSeekOrPauseBreakTheSequence() {
        val watch = VideoOutputWatch()
        for (sample in listOf(Triple(1, 3000L, true), Triple(0, 3000L, false),
            Triple(0, 0L, true), Triple(0, 8000L, true))) {
            watch.reset()
            assertFalse(watch.stalled(0, 3000, true))
            assertFalse(watch.stalled(sample.first, sample.second, sample.third))
            assertFalse(watch.stalled(0, 3000, true))
        }
    }

    @Test fun windowSlideDoesNotHideAMovingAudioClock() {
        val before = outputPositionMs(12_922, 52_000)
        val after = outputPositionMs(3_922, 64_000)
        assertEquals(3_000L, after - before)
        assertEquals(12_922L, outputPositionMs(12_922, androidx.media3.common.C.TIME_UNSET))
        val watch = VideoOutputWatch()
        assertEquals(null, watch.degradation(0, 0, 3_000, true, 18_000, warmingUp = true))
        assertEquals("video-output-stalled", watch.degradation(0, 0, after - before, true, 15_000))
    }

    @Test fun recoverableDecoderBurstsKeepTheExistingBufferedStream() {
        val watch = VideoOutputWatch()
        for ((rendered, dropped) in listOf(86 to 25, 16 to 130, 150 to 0, 29 to 104, 106 to 30)) {
            assertEquals(null, watch.degradation(rendered, dropped, 3_000, true, 22_000))
        }
        assertEquals("dropped-frames", watch.degradation(32, 68, 3_000, true, 22_000))
    }

    @Test fun shortQueueOrVeryFewPicturesDoNotGetAnExtraInterval() {
        for ((frames, reserve) in listOf(16 to 3_999L, 7 to 16_000L)) {
            val watch = VideoOutputWatch()
            assertEquals(null, watch.degradation(frames, 60, 3_000, true, reserve))
            assertEquals("dropped-frames", watch.degradation(frames, 60, 3_000, true, reserve))
        }
    }

    @Test fun hiddenOutputAndInterruptedIntervalsDoNotAccumulate() {
        val watch = VideoOutputWatch()
        repeat(3) {
            assertEquals(null, watch.degradation(3, 100, 0, false, 16_000))
        }
        assertEquals(null, watch.degradation(3, 0, 300, true, 16_000))
        watch.reset()
        assertEquals(null, watch.degradation(3, 0, 300, true, 16_000))
        assertEquals("slow-rendering", watch.degradation(2, 0, 100, true, 16_000))
    }
}
