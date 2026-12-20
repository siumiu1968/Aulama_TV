package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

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

internal class LivePlaylistGuard {
    @Volatile private var failed: LiveEdge? = null
    val hasFailure get() = failed != null
    fun block(edge: LiveEdge) { failed = edge }
    fun accepts(edge: LiveEdge): Boolean = failed?.let { edge.advances(it) } ?: true
}

internal class StaleLiveWindow : Exception()

// Reject an unchanged retry before Media3 queues the first old segment. Only
// inspect the opening window. Normal refresh, variant selection and transient
// network retries within a playing session are still handled by Media3.
@OptIn(UnstableApi::class)
internal class LivePlaylistParser(private val guard: LivePlaylistGuard) : HlsPlaylistParserFactory {
    private val delegate = DefaultHlsPlaylistParserFactory()
    @Volatile private var edge: LiveEdge? = null

    fun markFailed() { edge?.let(guard::block) }

    override fun createPlaylistParser() = observe(delegate.createPlaylistParser())

    override fun createPlaylistParser(
        multivariantPlaylist: HlsMultivariantPlaylist,
        previousMediaPlaylist: HlsMediaPlaylist?,
    ) = observe(delegate.createPlaylistParser(multivariantPlaylist, previousMediaPlaylist))

    private fun observe(parser: ParsingLoadable.Parser<HlsPlaylist>) =
        ParsingLoadable.Parser<HlsPlaylist> { uri, input ->
            val list = parser.parse(uri, input)
            if (list is HlsMediaPlaylist && !list.hasEndTag && list.segments.isNotEmpty() &&
                list.trailingParts.isEmpty() && list.mediaSequence in 0..(Long.MAX_VALUE - list.segments.size)
            ) {
                val next = LiveEdge(list.mediaSequence + list.segments.size, list.endTimeUs.takeIf { list.hasProgramDateTime })
                val previous = edge
                if (previous == null && !guard.accepts(next)) {
                    throw ParserException.createForMalformedManifest("Stale live window", StaleLiveWindow())
                }
                // The reset response itself can be much older than the last
                // window delivered to the player. Never lower the saved edge.
                if (previous == null || next.advances(previous)) edge = next
            }
            list
        }
}
