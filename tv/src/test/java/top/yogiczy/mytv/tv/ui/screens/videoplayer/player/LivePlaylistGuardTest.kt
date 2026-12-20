package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.*
import org.junit.Test

class LivePlaylistGuardTest {
    @Test fun onlyAnUnseenEdgeCanWakeThePlayer() {
        val guard = LivePlaylistGuard()
        assertFalse(guard.ready(LiveEdge(147, null), null))
        guard.block(LiveEdge(147, null))
        assertFalse(guard.ready(null, null))
        assertFalse(guard.ready(LiveEdge(146, null), null))
        assertFalse(guard.ready(LiveEdge(147, null), null))
        assertTrue(guard.ready(LiveEdge(148, null), null))
        assertFalse(guard.ready(LiveEdge(148, null), LiveEdge(148, null)))
        assertTrue(guard.ready(LiveEdge(149, null), LiveEdge(148, null)))
        assertEquals(LiveEdge(147, null), guard.resumeAfter)
    }

    @Test fun oneFreshSegmentResumesAtItsStartWithoutReplayingThePreviousTwo() {
        val previous = LiveEdge(147, null)
        val starts = (0..9).map { it * 2_000_000L }
        assertEquals(18_000_000L, resumeStartUs(previous, 138, null, starts))
        assertEquals(14_000_000L, resumeStartUs(previous, 140, null, starts))
        assertNull(resumeStartUs(previous, 149, null, starts))
    }

    @Test fun clockTakesPrecedenceAfterSequenceRestarts() {
        val previous = LiveEdge(147, 50_000_000L)
        val guard = LivePlaylistGuard().apply { block(previous) }
        assertTrue(guard.ready(LiveEdge(4, 52_000_000L), null))
        assertFalse(guard.ready(LiveEdge(151, 50_000_000L), null))
        assertEquals(6_000_000L, resumeStartUs(previous, 0, 44_000_000L, (0..3).map { it * 2_000_000L }))
    }

    @Test fun staleAndRegressedOpeningsStayBlockedAcrossRegionalRetries() {
        val guard = LivePlaylistGuard()
        assertTrue(guard.accepts(LiveEdge(138, null)))
        guard.block(LiveEdge(138, null))
        assertFalse(guard.accepts(LiveEdge(15, null)))
        assertFalse(guard.accepts(LiveEdge(138, null)))
        assertTrue(guard.accepts(LiveEdge(139, null)))
        assertTrue(LivePlaylistGuard().accepts(LiveEdge(15, null)))
    }

    @Test fun programmeTimeAllowsRealSequenceRestartsButNotRenumberedOldVideo() {
        val guard = LivePlaylistGuard()
        guard.block(LiveEdge(138, 70_000_000))
        assertFalse(guard.accepts(LiveEdge(180, 70_000_000)))
        assertFalse(guard.accepts(LiveEdge(200, 62_000_000)))
        assertTrue(guard.accepts(LiveEdge(12, 78_000_000)))
    }
}
