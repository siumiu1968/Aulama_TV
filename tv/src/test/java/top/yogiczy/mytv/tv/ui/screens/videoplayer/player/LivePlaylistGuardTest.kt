package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.*
import org.junit.Test

class LivePlaylistGuardTest {
    @Test fun clocklessRestartRequiresTwoForwardStepsOnTheNewSequence() {
        val probe = LiveRestartProbe()
        val old = LiveEdge(165L, null)
        assertNull(probe.observe(old, LiveEdge(6L, null), 0))
        assertNull(probe.observe(old, LiveEdge(6L, null), 1_000))
        assertNull(probe.observe(old, LiveEdge(9L, null), 2_000))
        assertEquals(LiveRestart(6L, 11L), probe.observe(old, LiveEdge(11L, null), 4_000))
    }

    @Test fun gapsAndRegressionsDiscardThePriorRestartBoundary() {
        val probe = LiveRestartProbe()
        val old = LiveEdge(165L, null)
        for ((i, end) in listOf(3L, 4L, 12L, 13L, 8L, 10L).withIndex()) {
            assertNull(probe.observe(old, LiveEdge(end, null), i * 1_000L))
        }
        assertEquals(LiveRestart(8L, 11L), probe.observe(old, LiveEdge(11L, null), 6_000L))
    }

    @Test fun oldClockUnexpectedJumpAndIncompleteEvidenceCannotOpenRestart() {
        val guard = LivePlaylistGuard().apply { block(LiveEdge(165, null)) }
        for (edge in listOf(LiveEdge(15, null), LiveEdge(10, 1_000))) {
            guard.armRestart(LiveRestart(6L, 10L))
            assertThrows(StaleLiveWindow::class.java) { guard.opening().verify(edge) }
        }
        guard.armRestart(LiveRestart(9L, 10L))
        assertThrows(StaleLiveWindow::class.java) { guard.opening().verify(LiveEdge(10, null)) }
    }

    @Test fun snapshotsTimeCorrectionsAndOrdinaryRegressionsCannotProveRestart() {
        val probe = LiveRestartProbe()
        val old = LiveEdge(165L, null)
        for (i in 0..15) {
            assertNull(probe.observe(old, LiveEdge(6L + i % 2, null), i * 1_000L))
        }
        for (i in 0..10) {
            assertNull(probe.observe(old, LiveEdge(140L + i, null), i * 1_000L))
            assertNull(probe.observe(old.copy(endTimeUs = 9_000L), LiveEdge(6L + i, null), i * 1_000L))
            assertNull(probe.observe(old, LiveEdge(6L + i, 1_000L), i * 1_000L))
        }
        assertNull(probe.observe(old, LiveEdge(6L, null), 0))
        assertNull(probe.observe(old, LiveEdge(7L, null), 1_000))
        assertNull(probe.observe(old, null, 2_000))
        assertNull(probe.observe(old, LiveEdge(8L, null), 3_000))
        assertNull(probe.observe(old, LiveEdge(9L, null), 65_000))
    }

    @Test fun restartOnlyOpensOnceAndExcludesEverythingInTheInitialSnapshot() {
        val guard = LivePlaylistGuard().apply { block(LiveEdge(165, null)) }
        for (seq in listOf(6L, 9L, 165L, 166L)) {
            guard.armRestart(LiveRestart(6L, 10L))
            assertThrows(StaleLiveWindow::class.java) { guard.opening().verify(LiveEdge(seq, null)) }
        }
        guard.armRestart(LiveRestart(6L, 10L))
        val opening = guard.opening()
        opening.verify(LiveEdge(11L, null))
        assertEquals(LiveEdge(6L, null), opening.resumeAfter)
        assertEquals(4_000_000L, resumeStartUs(
            checkNotNull(opening.resumeAfter), 4L, null, listOf(0L, 2_000_000L, 4_000_000L, 6_000_000L),
        ))
        assertFalse(guard.accepts(LiveEdge(11L, null)))
        assertThrows(StaleLiveWindow::class.java) { guard.opening().verify(LiveEdge(11L, null)) }
    }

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

    @Test fun freshRegionalSequenceRestartNeedsOneNewSegmentOnThatRelay() {
        val feed = LiveFeedGuards()
        val hk = feed.forTransport("hk")
        hk.block(LiveEdge(27, null))
        val jp = feed.forTransport("jp")
        assertTrue(jp.recovering)
        assertFalse(jp.hasFailure)
        val opening = jp.opening()
        assertThrows(AwaitLiveAdvance::class.java) { opening.verify(LiveEdge(3, null)) }
        assertThrows(AwaitLiveAdvance::class.java) { opening.verify(LiveEdge(3, null)) }
        opening.verify(LiveEdge(4, null))
        assertEquals(6_000_000L, resumeStartUs(
            requireNotNull(opening.resumeAfter), 0, null, (0..3).map { it * 2_000_000L },
        ))
        assertFalse(hk.ready(LiveEdge(27, null), null))
        assertTrue(hk.ready(LiveEdge(28, null), null))
        assertSame(hk, feed.forTransport("hk"))
    }

    @Test fun renumberedStaticSnapshotCannotOpenOrReplaceTheActiveFailure() {
        val feed = LiveFeedGuards()
        feed.forTransport("hk").block(LiveEdge(27, null))
        val next = feed.forTransport("sg").opening()
        repeat(3) {
            val wait = assertThrows(AwaitLiveAdvance::class.java) { next.verify(LiveEdge(500, null)) }
            assertEquals(1_050L, startupHandshakeDelayMs(wait, it + 1, false, relay = true))
        }
        assertThrows(StaleLiveWindow::class.java) { next.verify(LiveEdge(499, null)) }
        val original = feed.forTransport("hk").opening()
        assertThrows(StaleLiveWindow::class.java) { original.verify(LiveEdge(27, null)) }
        original.verify(LiveEdge(28, null))
    }

    @Test fun absoluteProgrammeTimeCanConfirmAnImmediateHandoff() {
        val feed = LiveFeedGuards()
        feed.forTransport("direct").block(LiveEdge(600, 50_000_000L))
        val other = feed.forTransport("hk")
        assertThrows(StaleLiveWindow::class.java) {
            other.opening().verify(LiveEdge(800, 48_000_000L))
        }
        val opening = other.opening()
        opening.verify(LiveEdge(4, 52_000_000L))
        assertEquals(6_000_000L, resumeStartUs(
            requireNotNull(opening.resumeAfter), 0, 44_000_000L, (0..3).map { it * 2_000_000L },
        ))
    }

    @Test fun switchingBackKeepsEachLocalHighWaterMark() {
        val feed = LiveFeedGuards()
        feed.forTransport("hk").block(LiveEdge(500, null))
        feed.forTransport("jp").block(LiveEdge(8, null))
        val retry = feed.forTransport("hk").opening()
        assertThrows(StaleLiveWindow::class.java) { retry.verify(LiveEdge(499, null)) }
        assertThrows(AwaitLiveAdvance::class.java) { retry.verify(LiveEdge(501, null)) }
        retry.verify(LiveEdge(502, null))
        assertEquals(LiveEdge(501, null), retry.resumeAfter)
        LiveFeedGuards().forTransport("hk").opening().verify(LiveEdge(2, null))
    }
}
