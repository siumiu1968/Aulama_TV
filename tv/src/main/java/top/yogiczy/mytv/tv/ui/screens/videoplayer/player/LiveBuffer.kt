package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import top.yogiczy.mytv.tv.ui.utils.IptvPlaybackHealthPolicy
import top.yogiczy.mytv.tv.ui.utils.Media3BufferTuning

// The player thread only reads the published reserve. All measurements belong
// to the application thread and are scoped to one uninterrupted live stream.
internal class LiveBuffer(private val lowRam: Boolean) {
    @Volatile var reserveMs = 0
        private set
    private var slowSegments = 0
    private var healthyMs = 0L

    fun reset() {
        reserveMs = 0
        healthyMs = 0
        slowSegments = 0
    }

    fun rebuffer() {
        reserveMs = (reserveMs + 4_000).coerceAtMost(if (lowRam) 2_000 else 8_000)
        slowSegments = 0
        healthyMs = 0
    }

    // Measure transfer time relative to playable media. A single late segment
    // or a burst of cached segments should not oscillate the target.
    fun segment(durationMs: Long, loadMs: Long) {
        if (durationMs !in 250L..30_000L || loadMs < 0) return
        if (loadMs >= durationMs * 9 / 10) {
            healthyMs = 0
            if (++slowSegments >= 2) rebuffer()
        } else {
            slowSegments = 0
            healthyMs = if (loadMs <= durationMs * 7 / 10) healthyMs + durationMs else 0
            if (healthyMs >= 45_000) {
                reserveMs = (reserveMs - 4_000).coerceAtLeast(0)
                healthyMs = 0
            }
        }
    }

    fun resumeTargetUs(baseMs: Int, liveOffsetUs: Long): Long {
        val target = (baseMs + reserveMs / 4).coerceAtMost(6_000) * 1_000L
        return if (liveOffsetUs >= 0) minOf(target, liveOffsetUs / 2) else target
    }
}

// Player thread only. If a live refill is still advancing just before the
// watchdog would rebuild the player, preserve at least four seconds of media.
internal class LiveRefill {
    private var stallAt = -1L
    private var queuedUs = 0L

    fun canResume(nowMs: Long, stalledAtMs: Long, bufferedUs: Long, playableUs: Long): Boolean {
        val growing = stallAt == stalledAtMs && bufferedUs > queuedUs
        stallAt = stalledAtMs
        queuedUs = bufferedUs
        val deadline = IptvPlaybackHealthPolicy.longRebufferTimeoutMs
        return growing && stalledAtMs >= 0 && playableUs >= 4_000_000L &&
            nowMs - stalledAtMs in (deadline - 3_000L) until deadline
    }
}

@OptIn(UnstableApi::class)
internal class LiveLoadControl(
    private val tuning: Media3BufferTuning,
    private val buffer: LiveBuffer,
) : DefaultLoadControl(
    DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
    tuning.minBufferMs, tuning.maxBufferMs, tuning.bufferForPlaybackMs,
    tuning.bufferForPlaybackAfterRebufferMs, DEFAULT_TARGET_BUFFER_BYTES, true,
    DEFAULT_BACK_BUFFER_DURATION_MS, DEFAULT_RETAIN_BACK_BUFFER_FROM_KEYFRAME,
) {
    override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
        val extraUs = buffer.reserveMs * 1_000L
        if (extraUs == 0L) return super.shouldContinueLoading(parameters)
        // Reserve is excluded only from the loading decision. This shifts both
        // watermarks together without replacing the allocator or flushing data.
        return with(parameters) {
            super.shouldContinueLoading(LoadControl.Parameters(
                playerId, timeline, mediaPeriodId, playbackPositionUs,
                (bufferedDurationUs - extraUs).coerceAtLeast(0), playbackSpeed,
                playWhenReady, rebuffering, targetLiveOffsetUs, lastRebufferRealtimeMs,
            ))
        }
    }

    private val refill = LiveRefill()
    private var recoveryStartMs = -1L
    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        val ready = super.shouldStartPlayback(parameters)
        if (!parameters.rebuffering || !parameters.playWhenReady || buffer.reserveMs == 0) {
            recoveryStartMs = -1L
            return ready
        }
        val now = SystemClock.elapsedRealtime()
        if (!ready) {
            recoveryStartMs = -1L
            return refill.canResume(
                now, parameters.lastRebufferRealtimeMs, parameters.bufferedDurationUs,
                Util.getPlayoutDurationForMediaDuration(parameters.bufferedDurationUs, parameters.playbackSpeed),
            )
        }
        if (recoveryStartMs < 0) recoveryStartMs = now
        // Never wait indefinitely for an unpublished segment near the live edge.
        val resume = now - recoveryStartMs >= 1_000 ||
            parameters.bufferedDurationUs >= buffer.resumeTargetUs(
                tuning.bufferForPlaybackAfterRebufferMs, parameters.targetLiveOffsetUs,
            )
        if (resume) recoveryStartMs = -1L
        return resume
    }
}
