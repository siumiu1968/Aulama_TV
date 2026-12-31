package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.HlsManifest
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.WrappingMediaSource

internal const val STANDARD_RELAY_OFFSET_MS = 14_000L

// Leave the oldest two segments alone. Opening at the very start of a sliding
// playlist risks an expired URL between loading the list and loading the media.
internal fun reserveStartUs(
    durationUs: Long, defaultUs: Long, segmentStarts: List<Long>, lowRam: Boolean = false,
    batchOnly: Boolean = false,
): Long? {
    if (durationUs !in 1L..86_400_000_000L || defaultUs !in 1L..durationUs) return null
    // Ordinary relays keep 16 entries. The batched remuxer publishes up
    // to 30 in groups, sometimes 16 s apart. Use the wider window only
    // when it already exists. Never wait for an extra segment on tune.
    if (batchOnly && (segmentStarts.size <= 16 || durationUs < 32_000_000L)) return null
    val target = when {
        lowRam -> 20_000_000L
        batchOnly -> 24_000_000L
        else -> 30_000_000L
    }
    val earliest = maxOf(8_000_000L, durationUs - target)
    return segmentStarts.asSequence().drop(2).firstOrNull { it >= earliest }
        ?.takeIf { it <= defaultUs - 2_000_000L }
}

// Only an expired position is known to precede every segment in this window.
// A prior relay handoff may impose a later resume point than the new window start.
internal fun expiredWindowStartUs(
    positionMs: Long, bufferedMs: Long, durationUs: Long, defaultUs: Long, starts: List<Long>,
    lowRam: Boolean, resumeAfter: LiveEdge?, sequence: Long, programmeStartUs: Long?,
): Long? {
    if (positionMs !in -86_400_000L..-500L || bufferedMs !in 0L..500L || starts.size !in 16..120) {
        return null
    }
    val start = if (starts.size == 16) {
        // A cold relay may initially publish just one segment. After the window
        // slides, its inherited default can still point at the very last segment.
        // Restore the normal live offset only once the old position has expired.
        if (durationUs !in 1L..86_400_000_000L || defaultUs !in 1L..durationUs) return null
        val normal = durationUs - STANDARD_RELAY_OFFSET_MS * 1_000L
        if (defaultUs <= normal) return null
        starts.drop(2).lastOrNull { it in 8_000_000L..normal }
            ?.takeIf { it <= defaultUs - 2_000_000L }
    } else {
        reserveStartUs(durationUs, defaultUs, starts, lowRam, batchOnly = true)
    } ?: return null
    if (resumeAfter == null) return start
    val safe = when {
        resumeAfter.endTimeUs != null && programmeStartUs != null ->
            programmeStartUs + start >= resumeAfter.endTimeUs
        // A zero sequence is the sentinel for a different clock with no comparable position.
        resumeAfter.endExclusive <= 0 || sequence < 0 -> false
        else -> sequence >= resumeAfter.endExclusive - starts.indexOf(start)
    }
    return start.takeIf { safe }
}

// A CDN can retire a segment while it is still advertised. Only skip forward
// if the current live default is inside the same or a newer window.
internal fun canAdvancePastMissingReserve(
    attemptedSequence: Long, status: Int?, sequence: Long?,
    positionMs: Long, defaultMs: Long, durationMs: Long,
): Boolean = (status == 404 || status == 410) && attemptedSequence >= 0 &&
    sequence != null && sequence >= attemptedSequence &&
    positionMs >= 0 && defaultMs > positionMs && defaultMs < durationMs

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
    private val batchOnly: Boolean = false,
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
        // A recovery may lack comparable timing information. Never move
        // backwards to build a reserve during an interrupted programme.
        if (recovery != null) return super.onChildSourceInfoRefreshed(newTimeline)
        val config = window.liveConfiguration
        if (playlist == null || !window.isDynamic || playlist.hasEndTag ||
            playlist.startOffsetUs != C.TIME_UNSET || playlist.segments.size !in 3..120 ||
            config == null || config.targetOffsetMs !in 1L..29_999L
        ) return super.onChildSourceInfoRefreshed(newTimeline)
        val start = reserveStartUs(
            playlist.durationUs, window.defaultPositionUs, playlist.segments.map { it.relativeStartTimeUs },
            lowRam, batchOnly,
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
