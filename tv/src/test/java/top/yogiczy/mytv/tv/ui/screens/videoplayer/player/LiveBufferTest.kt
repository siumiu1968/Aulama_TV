package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveBufferTest {
    private val buffer = LiveBuffer(false)

    @Test fun isolatedSlowOrUnknownSegmentsDoNotRaiseTargets() {
        repeat(10) {
            buffer.segment(2_000, 2_300)
            buffer.segment(2_000, 500)
            buffer.segment(-1, 8_000)
        }
        assertEquals(0, buffer.reserveMs)
    }

    @Test fun sustainedPressureRaisesThenHealthyMediaGraduallyReleasesReserve() {
        repeat(2) { buffer.segment(2_000, 1_850) }
        assertEquals(4_000, buffer.reserveMs)
        repeat(10) { buffer.segment(4_000, 5_000) }
        assertEquals(8_000, buffer.reserveMs)
        repeat(22) { buffer.segment(2_000, 850) }
        assertEquals(8_000, buffer.reserveMs)
        buffer.segment(2_000, 500)
        assertEquals(4_000, buffer.reserveMs)
        repeat(23) { buffer.segment(2_000, 500) }
        assertEquals(0, buffer.reserveMs)
    }

    @Test fun stallsRespectLiveEdgeAndStableProfile() {
        buffer.rebuffer()
        assertEquals(4_000_000L, buffer.resumeTargetUs(3_000, -1))
        assertEquals(2_000_000L, buffer.resumeTargetUs(3_000, 4_000_000))
        buffer.rebuffer()
        assertEquals(6_000_000L, buffer.resumeTargetUs(6_000, 14_000_000))
        buffer.reset()
        assertEquals(0, buffer.reserveMs)
        assertEquals(3_000_000L, buffer.resumeTargetUs(3_000, -1))
    }

    @Test fun lowMemoryCeilingIsIndependentOfRoute() {
        val small = LiveBuffer(true)
        repeat(5) { small.rebuffer() }
        assertEquals(2_000, small.reserveMs)
        repeat(15) { small.segment(3_000, 1_200) }
        assertEquals(0, small.reserveMs)
    }
}
