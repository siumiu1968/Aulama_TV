package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.HlsManifest
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.WrappingMediaSource

// Leave the oldest two segments alone. Opening at the very start of a sliding
// playlist risks an expired URL between loading the list and loading the media.
internal fun reserveStartUs(
    durationUs: Long, defaultUs: Long, segmentStarts: List<Long>, lowRam: Boolean = false,
): Long? {
    if (durationUs !in 1L..86_400_000_000L || defaultUs !in 1L..durationUs) return null
    val target = if (lowRam) 20_000_000L else 30_000_000L
    val earliest = maxOf(8_000_000L, durationUs - target)
    return segmentStarts.asSequence().drop(2).firstOrNull { it >= earliest }
        ?.takeIf { it <= defaultUs - 2_000_000L }
}

internal fun retryAtNormalOffset(extended: Boolean, started: Boolean, status: Int?): Boolean =
    extended && !started && (status == 404 || status == 410)

// Media3 normally starts several segments behind the edge. A playlist with
// just one new segment would therefore pass the guard but replay old video.
internal fun resumeStartUs(
    previous: LiveEdge, sequence: Long, startTimeUs: Long?, segmentStarts: List<Long>,
): Long? {
    val index = if (previous.endTimeUs != null && startTimeUs != null) {
        segmentStarts.indexOfFirst { startTimeUs + it >= previous.endTimeUs }
    } else {
        val offset = previous.endExclusive - sequence
        if (offset !in 0L until segmentStarts.size.toLong()) return null
        offset.toInt()
    }
    return segmentStarts.getOrNull(index)
}

// Select an already published segment before the first load. No seek when
// the manifest refreshes and no new downloads outside Media3's normal queue.
@OptIn(UnstableApi::class)
internal class ReservedLiveSource(
    child: MediaSource, private val lowRam: Boolean, private val recovery: LiveOpening? = null,
) : WrappingMediaSource(child) {
    @Volatile var extended = false
        private set

    override fun onChildSourceInfoRefreshed(newTimeline: Timeline) {
        if (newTimeline.windowCount != 1) return super.onChildSourceInfoRefreshed(newTimeline)
        val window = newTimeline.getWindow(0, Timeline.Window())
        val playlist = (window.manifest as? HlsManifest)?.mediaPlaylist
        val resumeAfter = recovery?.resumeAfter
        if (resumeAfter != null && playlist != null && window.isDynamic && !playlist.hasEndTag) {
            val start = resumeStartUs(
                resumeAfter, playlist.mediaSequence, playlist.startTimeUs.takeIf { playlist.hasProgramDateTime },
                playlist.segments.map { it.relativeStartTimeUs },
            ) ?: return super.onChildSourceInfoRefreshed(newTimeline)
            return refreshSourceInfo(object : ForwardingTimeline(newTimeline) {
                override fun getWindow(index: Int, out: Timeline.Window, projectionUs: Long): Timeline.Window {
                    super.getWindow(index, out, projectionUs)
                    if (out.defaultPositionUs != C.TIME_UNSET) out.defaultPositionUs = maxOf(start, out.defaultPositionUs)
                    return out
                }
            })
        }
        val config = window.liveConfiguration
        if (playlist == null || !window.isDynamic || playlist.hasEndTag ||
            playlist.startOffsetUs != C.TIME_UNSET || playlist.segments.size !in 3..120 ||
            config == null || config.targetOffsetMs !in 1L..29_999L
        ) return super.onChildSourceInfoRefreshed(newTimeline)
        val start = reserveStartUs(
            playlist.durationUs, window.defaultPositionUs, playlist.segments.map { it.relativeStartTimeUs }, lowRam,
        ) ?: return super.onChildSourceInfoRefreshed(newTimeline)
        extended = true
        val shift = window.defaultPositionUs - start
        val reserve = config.buildUpon()
            .setTargetOffsetMs((config.targetOffsetMs + shift / 1_000).coerceAtMost(30_000L))
            .build()
        refreshSourceInfo(object : ForwardingTimeline(newTimeline) {
            override fun getWindow(index: Int, out: Timeline.Window, projectionUs: Long): Timeline.Window {
                super.getWindow(index, out, projectionUs)
                if (out.defaultPositionUs >= shift) out.defaultPositionUs -= shift
                out.liveConfiguration = reserve
                return out
            }
        })
    }
}
