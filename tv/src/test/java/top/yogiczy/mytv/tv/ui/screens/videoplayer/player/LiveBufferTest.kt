package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun preserveOnlyAnAdvancingLiveRefillNearTheWatchdog() {
        val refill = LiveRefill()
        fun sample(elapsedMs: Long, queuedMs: Long, playableMs: Long = queuedMs) =
            refill.canResume(10_000 + elapsedMs, 10_000, queuedMs * 1_000, playableMs * 1_000)
        assertFalse(sample(8_999, 3_600))
        assertFalse(sample(9_000, 3_900))
        assertFalse(sample(9_400, 4_000, 3_900))
        assertFalse(sample(10_000, 4_000))
        assertTrue(sample(11_200, 4_560))
        assertFalse(sample(11_600, 4_200))
        assertFalse(sample(12_000, 4_800))
    }

    @Test fun disallowUsingARefillAcrossStallsOrAfterASeek() {
        val refill = LiveRefill()
        assertFalse(refill.canResume(10_000, 0, 4_200_000, 4_200_000))
        assertFalse(refill.canResume(31_000, 20_000, 4_400_000, 4_400_000))
        assertFalse(refill.canResume(10_000, -1, 4_600_000, 4_600_000))
        assertFalse(refill.canResume(11_000, -1, 4_800_000, 4_800_000))
    }

    @Test fun lowMemoryCeilingIsIndependentOfRoute() {
        val small = LiveBuffer(true)
        repeat(5) { small.rebuffer() }
        assertEquals(2_000, small.reserveMs)
        repeat(15) { small.segment(3_000, 1_200) }
        assertEquals(0, small.reserveMs)
    }
}
