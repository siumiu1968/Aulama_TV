package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import java.io.IOException
import androidx.annotation.OptIn
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistParserFactory
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParserFactory
import androidx.media3.exoplayer.upstream.ParsingLoadable

// Keep only numbers, scoped to one feed and one tune. A regional relay may
// re-sign every URL even though it is still serving the same stale media.
internal data class LiveEdge(val endExclusive: Long, val endTimeUs: Long?) {
    fun advances(previous: LiveEdge): Boolean =
        if (endTimeUs != null && previous.endTimeUs != null) endTimeUs > previous.endTimeUs
        else endExclusive > previous.endExclusive
}

// Each regional remuxer numbers its own output from zero. A signed URL
// refresh stays on that same timeline. Only programme time is portable
// across transports (RFC 8216, section 4.3.3.2).
internal class LiveFeedGuards {
    private val transports = mutableMapOf<String, LivePlaylistGuard>()
    @Volatile var latest: LivePlaylistGuard? = null

    fun forTransport(id: String) = transports.getOrPut(id) { LivePlaylistGuard(this) }
}

internal data class LiveRestart(val firstNew: Long, val confirmedEnd: Long)

// Some clockless encoders restart their sequence at zero after a long
// outage. A single low number, a static cache or two alternating snapshots
// must never be enough to replay the opening. Only collect evidence after
// all alternatives have failed, for this tune and transport.
internal class LiveRestartProbe {
    private var firstNew = 0L
    private var last = 0L
    private var advances = 0
    private var firstMs = 0L

    fun observe(failed: LiveEdge?, edge: LiveEdge?, nowMs: Long): LiveRestart? {
        if (failed == null || edge == null || failed.endTimeUs != null || edge.endTimeUs != null ||
            edge.endExclusive !in 1L..64L || failed.endExclusive < edge.endExclusive + 32L
        ) {
            last = 0L
            return null
        }
        val next = edge.endExclusive
        if (last == 0L || next < last || next - last > 6L || nowMs - firstMs !in 0L..60_000L) {
            last = next.takeIf { it <= 24 } ?: 0L
            firstNew = last
            advances = 0
            firstMs = nowMs
            return null
        }
        if (next == last) return null
        last = next
        return if (++advances >= 2 && nowMs - firstMs >= 2_000L) LiveRestart(firstNew, last) else null
    }
}

internal class LivePlaylistGuard(private val feed: LiveFeedGuards = LiveFeedGuards()) {
    @Volatile private var failed: LiveEdge? = null
    private var restart: LiveRestart? = null
    val hasFailure get() = failed != null
    val resumeAfter get() = failed
    val recovering get() = feed.latest != null
    fun block(edge: LiveEdge) {
        failed = edge
        restart = null
        feed.latest = this
    }

    fun armRestart(evidence: LiveRestart) {
        if (feed.latest === this) restart = evidence
    }

    fun opening() = LiveOpening(failed, feed.latest?.takeUnless { it === this }?.failed, restart)
        .also { restart = null }

    fun accepts(edge: LiveEdge): Boolean = failed?.let { edge.advances(it) } ?: true

    fun ready(edge: LiveEdge?, notified: LiveEdge?): Boolean =
        edge != null && hasFailure && accepts(edge) && (notified == null || edge.advances(notified))
}

internal class StaleLiveWindow : Exception()
internal class AwaitLiveAdvance : IOException()

// One gate per opening, never per refresh. Without a common clock, wait
// for a new segment on the destination itself and start at that segment.
// A static snapshot, even with a much larger number, cannot start playback.
internal class LiveOpening(
    private val local: LiveEdge?, private val other: LiveEdge?,
    private val restart: LiveRestart? = null,
) {
    @Volatile var resumeAfter = local
        private set
    private var samples = 0

    fun verify(edge: LiveEdge) {
        if (restart != null) {
            // Check the actual player GET too. The CDN can switch back to
            // either the old high-numbered feed or a stale reset snapshot.
            if (other != null || edge.endTimeUs != null ||
                restart.firstNew !in 1L..(restart.confirmedEnd - 2L) ||
                edge.endExclusive - restart.confirmedEnd !in 0L..4L
            ) throw StaleLiveWindow()
            // Segments appended since the first reset snapshot are already
            // fresh. Let the normal live target use them for its startup buffer.
            resumeAfter = LiveEdge(restart.firstNew, null)
            return
        }
        if (local != null && !edge.advances(local)) throw StaleLiveWindow()
        if (other == null) return
        if (edge.endTimeUs != null && other.endTimeUs != null) {
            if (!edge.advances(other)) throw StaleLiveWindow()
            if (samples == 0 && (local?.endTimeUs == null || other.endTimeUs > local.endTimeUs)) {
                // Don't carry a foreign sequence number into an undated refresh.
                resumeAfter = LiveEdge(0, other.endTimeUs)
            }
            if (samples == 0) return
        }
        if (samples == 0) resumeAfter = edge
        else if (edge.advances(checkNotNull(resumeAfter))) return
        if (++samples > 3) throw StaleLiveWindow()
        throw AwaitLiveAdvance()
    }
}

@OptIn(UnstableApi::class)
internal fun HlsMediaPlaylist.liveEdge(): LiveEdge? {
    if (hasEndTag || segments.isEmpty() || trailingParts.isNotEmpty() ||
        mediaSequence !in 0..(Long.MAX_VALUE - segments.size)
    ) return null
    return LiveEdge(mediaSequence + segments.size, endTimeUs.takeIf { hasProgramDateTime })
}

// Reject an unchanged retry before Media3 queues the first old segment. Only
// inspect the opening window. Normal refresh, variant selection and transient
// network retries within a playing session are still handled by Media3.
@OptIn(UnstableApi::class)
internal class LivePlaylistParser(private val guard: LivePlaylistGuard) : HlsPlaylistParserFactory {
    private val delegate = DefaultHlsPlaylistParserFactory()
    val opening = guard.opening()
    @Volatile private var edge: LiveEdge? = null
    @Volatile private var lastAdvanceNs = 0L

    fun unchangedFor(durationMs: Long) =
        edge != null && System.nanoTime() - lastAdvanceNs >= durationMs * 1_000_000

    fun markFailed() { edge?.let(guard::block) }

    override fun createPlaylistParser() = observe(delegate.createPlaylistParser())

    override fun createPlaylistParser(
        multivariantPlaylist: HlsMultivariantPlaylist,
        previousMediaPlaylist: HlsMediaPlaylist?,
    ) = observe(delegate.createPlaylistParser(multivariantPlaylist, previousMediaPlaylist))

    private fun observe(parser: ParsingLoadable.Parser<HlsPlaylist>) =
        ParsingLoadable.Parser<HlsPlaylist> { uri, input ->
            val list = parser.parse(uri, input)
            (list as? HlsMediaPlaylist)?.liveEdge()?.let { next ->
                val previous = edge
                if (previous == null) {
                    try {
                        opening.verify(next)
                    } catch (stale: StaleLiveWindow) {
                        throw ParserException.createForMalformedManifest("Stale live window", stale)
                    }
                }
                // The reset response itself can be much older than the last
                // window delivered to the player. Never lower the saved edge.
                if (previous == null || next.advances(previous)) {
                    lastAdvanceNs = System.nanoTime()
                    edge = next
                }
            }
            list
        }
}
