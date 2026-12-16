package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.*
import org.junit.Test
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.RelayDrainMonitor.Action

class RelayDrainMonitorTest {
    private val monitor = RelayDrainMonitor()
    private fun tick(s: Int, edge: Long = 60L, buffer: Int = 14 - s, target: Long = 2_000L) =
        monitor.sample(s * 1_000L, edge - 10, 10, target, buffer * 1_000L)

    @Test fun oneWarningWhileThereIsStillTimeToPrepare() {
        val events = (0..14).mapNotNull { t -> tick(t)?.let { t to it } }
        assertEquals(listOf(6 to Action.WARM), events)
        assertEquals(Action.CANCEL, tick(15, 65, 10))
        assertNull(monitor.reset())
    }

    @Test fun noTrafficForAdvancingOrGrowingPlaylistsOrAmpleBuffer() {
        for (s in 0..120) assertNull(tick(s, 60L + s / 4, 10 - s % 4))
        for (s in 121..140) assertNull(tick(s, 110, 160 - s))
        for (s in 141..150) assertNull(tick(s, 110, 6))
        for (s in 151..165) assertNull(monitor.sample(s * 1000L, 120, s - 149, 2000L, 166000L - s * 1000L))
    }

    @Test fun rollbackRefillAndPauseInvalidatePendingWork() {
        for (action in 0..2) {
            val m = RelayDrainMonitor()
            fun sample(t: Int, sequence: Long = 20, buffer: Int = 14 - t) =
                m.sample(t * 1000L, sequence, 10, 2000, buffer * 1000L)
            assertNull(sample(0))
            assertEquals(Action.WARM, sample(6))
            val event = when (action) {
                0 -> sample(7, sequence = 0)
                1 -> sample(7, buffer = 15)
                else -> m.reset()
            }
            assertEquals(Action.CANCEL, event)
            assertNull(m.reset())
            assertNull(sample(8, buffer = 14))
            assertNull(sample(15, buffer = 7))
            assertNull(sample(51, buffer = 13))
            assertEquals(Action.WARM, sample(58, buffer = 6))
        }
    }

    @Test fun skipsLongSegmentsInvalidClocksAndAlreadyEmptyBuffers() {
        for (s in 0..14) assertNull(tick(s, target = 8_000))
        assertNull(monitor.sample(0, Long.MAX_VALUE, 3, 2_000, 8_000))
        assertNull(tick(15, buffer = 9))
        assertNull(tick(25, buffer = 0))
    }
}
