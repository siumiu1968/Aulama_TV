package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IJKPlaybackHealthTest {
    @Test
    fun frozenFirstFrameIsDetectedEvenWhenOnlyTheAudioClockMoves() {
        for (drift in listOf(0.7544535f, -0.036f)) {
            val monitor = IjkFrozenVideo()
            assertFalse(monitor.unchanged(0f, 20.833334f, drift, 3010L, 15980L))
            for (queued in listOf(16020L, 16000L, 15980L)) {
                assertTrue(monitor.unchanged(0f, 20.833334f, drift, 3002L, queued))
            }
            monitor.reset()
            assertFalse(monitor.unchanged(0f, 20.833334f, drift, 3010L, 15980L))
        }
    }

    @Test
    fun silentDecoderRequiresTheSameNonEmptyQueueDownToTheByte() {
        val monitor = IjkFrozenVideo()
        fun sample(packets: Long, bytes: Long, duration: Long = 15880L) =
            monitor.unchanged(0f, 0f, 0f, 3002L, duration, packets, bytes)
        assertFalse(sample(788, 15430555, 15760))
        assertFalse(sample(793, 15680935, 15860))
        assertFalse(sample(794, 15729751))
        repeat(3) { assertTrue(sample(794, 15729751)) }
        assertFalse(sample(794, 15729752))
        assertFalse(sample(793, 15729752))
        assertFalse(sample(793, 15729752, 15860))
        repeat(4) { assertFalse(sample(0, 0)) }
        repeat(4) { assertFalse(sample(794, 0)) }
        repeat(4) { assertFalse(sample(0, 15729751)) }
        monitor.reset()
        assertFalse(sample(794, 15729751))
    }

    @Test
    fun missingCountersAndEmptyQueuesDoNotProveVideoIsFrozen() {
        val monitor = IjkFrozenVideo()
        repeat(6) {
            assertFalse(monitor.unchanged(0f, 25f, Float.NaN, 3000L, 16000L))
            assertFalse(monitor.unchanged(0f, 25f, 0f, 3000L, 16000L))
            assertFalse(monitor.unchanged(0f, 0f, 0.01f, 3000L, 16000L))
            assertFalse(monitor.unchanged(0f, Float.NaN, 0.01f, 3000L, 16000L))
            assertFalse(monitor.unchanged(0f, 25f, 0.01f, 3000L, 400L))
            assertFalse(monitor.unchanged(0f, 25f, 0.01f, 0L, 16000L))
            assertFalse(monitor.unchanged(0f, 25f, 0.01f, 6000L, 16000L))
        }
    }

    @Test
    fun changingMeasurementsOrDrainingVideoBreakTheFreezeSequence() {
        val monitor = IjkFrozenVideo()
        assertFalse(monitor.unchanged(0f, 25f, 0.03f, 3000L, 16000L))
        assertFalse(monitor.unchanged(0f, 25f, 0.031f, 3000L, 16000L))
        assertFalse(monitor.unchanged(0f, 24f, 0.031f, 3000L, 16000L))
        assertFalse(monitor.unchanged(0f, 24f, 0.031f, 3000L, 13000L))
        assertFalse(monitor.unchanged(24f, 24f, 0.031f, 3000L, 13000L))
        assertFalse(monitor.unchanged(0f, 24f, 0.031f, 3000L, 13000L))
    }

    private fun growingQueue(at: Long) = IjkStartupVideo(10L + at / 40L, 1_000L + at, 0f, 0f)

    private fun IjkStartupBuffering.cycle(at: Long, video: IjkStartupVideo? = growingQueue(at)): Boolean {
        onStart()
        return onEnd(at) { video }
    }

    @Test
    fun prolongedAudioOnlyStartupNeedsAnIncreasingUnconsumedVideoQueue() {
        val startup = IjkStartupBuffering()
        for (i in 0L..80L) assertFalse(startup.cycle(i * 100))
        startup.onAudio()
        for (i in 0L..69L) assertFalse(startup.cycle(10_000 + i * 100))
        assertTrue(startup.cycle(17_000))
    }

    @Test
    fun slowerBufferingWithVerifiedBacklogAlsoRecovers() {
        val startup = IjkStartupBuffering()
        startup.onAudio()
        for (i in 0L..22L) assertFalse(startup.cycle(i * 320))
        assertTrue(startup.cycle(23L * 320))
    }

    @Test
    fun observedLongStartsDoNotSwitchWithoutVideoBacklogEvidence() {
        // Real startup traces: 91 cycles over ~13 s and 76 over ~7.6 s before video appeared.
        for ((count, interval) in listOf(91 to 140L, 76 to 101L, 41 to 348L)) {
            for (missing in listOf(null, IjkStartupVideo(0, 0, 0f, 0f), IjkStartupVideo(80, 3000, 0f, 0f))) {
                val startup = IjkStartupBuffering()
                startup.onAudio()
                repeat(count) { assertFalse(startup.cycle(it * interval, missing)) }
            }
        }
    }

    @Test
    fun anyVideoProgressOrUnknownDecoderStateKeepsNormalDeadline() {
        for (signal in listOf(
            growingQueue(4500).copy(decodeFps = 1f),
            growingQueue(4500).copy(outputFps = 1f),
            growingQueue(4500).copy(decodeFps = Float.NaN),
            null,
        )) {
            val startup = IjkStartupBuffering()
            startup.onAudio()
            for (i in 0L..140L) {
                val at = i * 100
                assertFalse(startup.cycle(at, if (at == 4500L) signal else growingQueue(at)))
            }
        }
    }

    @Test
    fun normalStartsSingleNetworkWaitAndDuplicateEndsDoNotPollCounters() {
        val startup = IjkStartupBuffering()
        startup.onAudio()
        startup.onStart()
        assertFalse(startup.onEnd(10_000) { error("one network wait") })
        for (i in 0L..30L) {
            startup.onStart()
            assertFalse(startup.onEnd(10_100 + i * 100) { error("normal startup") })
        }
        assertFalse(startup.onEnd(18_000) { error("duplicate end") })
    }

    @Test
    fun drainingQueueOrShallowBufferCannotBeAStuckDecoder() {
        val startup = IjkStartupBuffering()
        startup.onAudio()
        for (i in 0L..140L) {
            val at = i * 100
            val video = if (i < 80) growingQueue(at).copy(queuedMs = 100L) else growingQueue(at % 2_000)
            assertFalse(startup.cycle(at, video))
        }
    }

    @Test
    fun sparseRebuffersNeverQualifyAsStartupOscillation() {
        val startup = IjkStartupBuffering()
        startup.onAudio()
        for (i in 0L..25L) assertFalse(startup.cycle(i * 600))
    }

    @Test
    fun `very low output fps is unhealthy even while audio clock advances`() {
        assertTrue(
            isPlaybackHealthUnhealthy(
                outputFps = 4f,
                decodeFps = 25f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
            ),
        )
    }

    @Test
    fun `zero output fps is unhealthy after output telemetry was observed`() {
        assertTrue(
            isPlaybackHealthUnhealthy(
                outputFps = 0f,
                decodeFps = 25f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
            ),
        )
        assertEquals(
            IJKPlaybackHealthIssue.STALLED,
            playbackHealthIssue(
                outputFps = 0f,
                decodeFps = 25f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
            ),
        )
    }

    @Test
    fun `low but nonzero output fps remains a soft rendering issue`() {
        assertEquals(
            IJKPlaybackHealthIssue.SLOW_RENDERING,
            playbackHealthIssue(
                outputFps = 4f,
                decodeFps = 25f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
            ),
        )
    }

    @Test
    fun `slow live timeline with nonzero fps remains a soft rendering issue`() {
        assertEquals(
            IJKPlaybackHealthIssue.SLOW_RENDERING,
            playbackHealthIssue(
                outputFps = 4f,
                decodeFps = 6f,
                progressDelta = 700L,
                minimumFps = 8f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
            ),
        )
    }

    @Test
    fun `unavailable output fps does not fail healthy hardware decoding`() {
        assertFalse(
            isPlaybackHealthUnhealthy(
                outputFps = 0f,
                decodeFps = 25f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = false,
                hasObservedDecodeFps = true,
            ),
        )
    }

    @Test
    fun `non finite output telemetry does not fail healthy hardware decoding`() {
        assertFalse(
            isPlaybackHealthUnhealthy(
                outputFps = Float.NaN,
                decodeFps = 25f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = false,
                hasObservedDecodeFps = true,
            ),
        )
    }

    @Test
    fun `decode stall is unhealthy after decode telemetry was observed`() {
        assertTrue(
            isPlaybackHealthUnhealthy(
                outputFps = 0f,
                decodeFps = 0f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = false,
                hasObservedDecodeFps = true,
            ),
        )
    }

    @Test
    fun `stalled playback position is unhealthy without fps telemetry`() {
        assertTrue(
            isPlaybackHealthUnhealthy(
                outputFps = 0f,
                decodeFps = 0f,
                progressDelta = 0L,
                minimumFps = 8f,
                hasObservedOutputFps = false,
                hasObservedDecodeFps = false,
            ),
        )
    }

    @Test
    fun `foreground playback that stopped is unhealthy despite stale fps telemetry`() {
        assertTrue(
            isPlaybackHealthUnhealthy(
                outputFps = 25f,
                decodeFps = 25f,
                progressDelta = 0L,
                minimumFps = 8f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
                playbackExpectedButStopped = true,
            ),
        )
    }

    @Test
    fun `stalled live timeline stays healthy while decode and output fps are healthy`() {
        assertFalse(
            isPlaybackHealthUnhealthy(
                outputFps = 25f,
                decodeFps = 25f,
                progressDelta = 0L,
                minimumFps = 16f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
            ),
        )
    }

    @Test
    fun `healthy decode fps beats an unavailable live timeline and output counter`() {
        assertFalse(
            isPlaybackHealthUnhealthy(
                outputFps = 0f,
                decodeFps = 31.25f,
                progressDelta = 250L,
                minimumFps = 16f,
                hasObservedOutputFps = false,
                hasObservedDecodeFps = true,
            ),
        )
    }

    @Test
    fun `normal fps and advancing position remain healthy`() {
        assertFalse(
            isPlaybackHealthUnhealthy(
                outputFps = 25f,
                decodeFps = 25f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
            ),
        )
    }

    @Test
    fun `severe sustained lip sync drift is unhealthy`() {
        assertTrue(
            isPlaybackHealthUnhealthy(
                outputFps = 25f,
                decodeFps = 25f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
                avDifferenceSeconds = -0.85f,
            ),
        )
    }

    @Test
    fun `small clock correction remains healthy`() {
        assertFalse(
            isPlaybackHealthUnhealthy(
                outputFps = 25f,
                decodeFps = 25f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
                avDifferenceSeconds = -0.04f,
            ),
        )
    }

    @Test
    fun `temporary clock correction does not discard a playing route`() {
        assertFalse(
            isPlaybackHealthUnhealthy(
                outputFps = 25f,
                decodeFps = 25f,
                progressDelta = 3_000L,
                minimumFps = 8f,
                hasObservedOutputFps = true,
                hasObservedDecodeFps = true,
                avDifferenceSeconds = 0.44f,
            ),
        )
    }
}
