package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IjkStartupSeekLoopTest {
    @Test fun repeatedSeeksAfterDecodeTriggerOnce() {
        val loop = IjkStartupSeekLoop()
        loop.decoded(100)
        repeat(4) { assertFalse(loop.seekCompleted(600L + it * 900)) }
        assertTrue(loop.seekCompleted(4_300))
        assertFalse(loop.seekCompleted(5_000))
    }

    @Test fun noPictureDataOrAlreadyRenderedNeverTrigger() {
        val loop = IjkStartupSeekLoop()
        repeat(10) { assertFalse(loop.seekCompleted(it * 900L)) }
        loop.decoded(10_000)
        loop.rendered()
        repeat(10) { assertFalse(loop.seekCompleted(10_100L + it * 900)) }
    }

    @Test fun earlyBurstAndScatteredSeeksDoNotCount() {
        val loop = IjkStartupSeekLoop()
        loop.decoded(0)
        repeat(8) { assertFalse(loop.seekCompleted(it * 100L)) }
        repeat(7) { assertFalse(loop.seekCompleted(4_000L + it * 2_000)) }
    }
}
