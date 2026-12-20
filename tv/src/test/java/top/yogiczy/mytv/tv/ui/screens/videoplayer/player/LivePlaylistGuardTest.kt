package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.*
import org.junit.Test

class LivePlaylistGuardTest {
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
