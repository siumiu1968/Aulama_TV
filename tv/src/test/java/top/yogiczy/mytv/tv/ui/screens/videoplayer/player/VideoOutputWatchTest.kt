package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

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
}
