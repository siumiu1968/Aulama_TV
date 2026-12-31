package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaFormat
import android.net.ConnectivityManager
import android.os.Build
import android.net.Uri
import android.view.Display
import android.view.SurfaceView
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.hls.HlsManifest
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistTracker
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistTracker
import androidx.media3.exoplayer.mediacodec.DefaultMediaCodecAdapterFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.rtsp.RtspMediaSource

import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute
import top.yogiczy.mytv.core.data.network.OkHttp
import top.yogiczy.mytv.core.data.utils.Logger
import top.yogiczy.mytv.tv.ui.utils.Configs
import top.yogiczy.mytv.tv.ui.utils.IptvStabilityProfile
import top.yogiczy.mytv.tv.ui.utils.media3BufferTuning
import top.yogiczy.mytv.tv.account.StrictAulamaHttpClient
import top.yogiczy.mytv.tv.account.AulamaPlaybackAuthorization
import top.yogiczy.mytv.tv.account.needsNowNewsRefresh
import top.yogiczy.mytv.tv.account.NowNewsPlaylist
import java.util.concurrent.TimeUnit
import java.security.cert.CertificateException
import java.security.cert.CertPathValidatorException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

internal fun startupHandshakeFailed(error: Throwable, rendered: Boolean): Boolean =
    !rendered && generateSequence(error) { it.cause }.take(10).any { it is SSLHandshakeException }

// Repeating a request or changing decoders cannot make an invalid certificate valid.
internal fun startupCertificateRejected(error: Throwable, rendered: Boolean): Boolean =
    !rendered && generateSequence(error) { it.cause }.take(10).any {
        it is CertificateException || it is CertPathValidatorException || it is SSLPeerUnverifiedException
    }

internal fun startupHandshakeDelayMs(
    error: Throwable, count: Int, rendered: Boolean, relay: Boolean = false,
): Long? {
    if (!rendered && error is AwaitLiveAdvance) return 1_050L
    if (startupCertificateRejected(error, rendered)) return C.TIME_UNSET
    // A transient relay failure still follows Media3's normal retry schedule.
    if (relay || !startupHandshakeFailed(error, rendered)) return null
    return if (count == 1) 200L else C.TIME_UNSET
}

// A missing fragment at the recovery point should not consume three seconds
// of backoff while a newer one is available. Leave manifest and server retries alone.
@OptIn(UnstableApi::class)
internal fun expiredReserveRetryMs(sequence: Long?, type: Int, status: Int?, count: Int): Long? {
    if (sequence == null || sequence < 0 || type != C.DATA_TYPE_MEDIA) return null
    return when (status) {
        404 -> if (count == 1) 250L else C.TIME_UNSET
        410 -> C.TIME_UNSET
        else -> null
    }
}

// The reserve and the normal live position may both have expired. Once
// the single forward seek is exhausted, watch for a new edge instead of
// leaving a live session on a terminal HTTP error.
internal class ExpiredLiveRecovery {
    @Volatile var sequence: Long? = null
        private set
    private var tryingDefault = false

    fun reset(reserve: Long? = null) {
        sequence = reserve
        tryingDefault = false
    }

    enum class Action { NORMAL, ADVANCE, WATCH }

    fun onError(active: Boolean, status: Int?, canAdvance: Boolean): Action {
        val reserved = sequence != null
        val recovering = reserved || tryingDefault
        reset()
        if (!active || !recovering || (status != 404 && status != 410)) return Action.NORMAL
        if (reserved && canAdvance) {
            tryingDefault = true
            return Action.ADVANCE
        }
        return Action.WATCH
    }
}

@OptIn(UnstableApi::class)
private class StartupHandshakePolicy(private val relay: Boolean) : DefaultLoadErrorHandlingPolicy() {
    @Volatile var rendered = false
    val recovery = ExpiredLiveRecovery()

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
        expiredReserveRetryMs(
            recovery.sequence, loadErrorInfo.mediaLoadData.dataType,
            (loadErrorInfo.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode,
            loadErrorInfo.errorCount,
        ) ?: startupHandshakeDelayMs(loadErrorInfo.exception, loadErrorInfo.errorCount, rendered, relay)
            ?: super.getRetryDelayMsFor(loadErrorInfo)
}

// A live video can freeze even while the audio clock keeps advancing.
// Count only complete playing intervals on a visible, valid video output.
internal class VideoOutputWatch {
    private var emptyIntervals = 0
    private var stoppedIntervals = 0
    private var badSamples = 0

    fun reset() {
        emptyIntervals = 0
        stoppedIntervals = 0
        badSamples = 0
    }

    fun stalled(rendered: Int, progressMs: Long, visible: Boolean): Boolean {
        if (!visible || rendered != 0) {
            emptyIntervals = 0
            stoppedIntervals = 0
            return false
        }
        // READY + playing can also hang with both the clock and output frozen.
        // Do not combine a timestamp correction with a moving-audio interval.
        emptyIntervals = if (progressMs in 1_500L..5_000L) emptyIntervals + 1 else 0
        stoppedIntervals = if (progressMs == 0L) stoppedIntervals + 1 else 0
        return emptyIntervals >= 2 || stoppedIntervals >= 2
    }

    fun degradation(
        rendered: Int, dropped: Int, progressMs: Long, visible: Boolean, queuedMs: Long,
        warmingUp: Boolean = false,
    ): String? {
        if (!visible) {
            reset()
            return null
        }
        if (stalled(rendered, progressMs, true)) return "video-output-stalled"
        if (warmingUp) return null
        val frames = rendered + dropped
        val highDropRate = frames >= 20 && dropped >= frames * 0.18f
        val slow = rendered < 8 && progressMs in 0L until 1_500L
        badSamples = if (highDropRate || slow) badSamples + 1 else 0
        // A decoder can drop a burst while catching up. If pictures and audio
        // are advancing with media in reserve, confirm for one more interval.
        val advancing = rendered >= 8 && progressMs in 1_500L..5_000L && queuedMs >= 4_000L
        if (badSamples < (if (advancing) 3 else 2)) return null
        return if (highDropRate) "dropped-frames" else "slow-rendering"
    }
}

// HLS currentPosition is relative to a sliding window. Compare the same
// single-period clock even after a batch of segments leaves the window.
internal fun outputPositionMs(positionMs: Long, windowOffsetMs: Long): Long =
    if (windowOffsetMs == C.TIME_UNSET) positionMs else positionMs + windowOffsetMs

// The relay cuts 2 s segments but publishes them in batches, sometimes ~12 s apart.
// Start behind the edge of the existing window. Do not wait for a full window to fill.
internal fun liveTargetForPlayback(
    relay: Boolean, explicitOffsetMs: Long?, nowNewsProxy: Boolean = false,
): Long? = when {
    explicitOffsetMs != null -> explicitOffsetMs
    !relay -> null
    // Now's proxy preserves the original 10 s segments. A missed refresh can
    // leave a 20 s gap. Start three published segments back, without waiting.
    nowNewsProxy -> 30_000L
    else -> STANDARD_RELAY_OFFSET_MS
}

internal fun liveOffsetSeekPositionMs(
    currentPositionMs: Long,
    currentOffsetMs: Long,
    targetOffsetMs: Long,
    toleranceMs: Long = 600L,
): Long? {
    val adjustmentMs = targetOffsetMs - currentOffsetMs
    if (kotlin.math.abs(adjustmentMs) < toleranceMs) return null
    return (currentPositionMs - adjustmentMs).coerceAtLeast(0L)
}

internal fun updatedLiveOffsetAdjustmentAttempts(
    currentAttempts: Int,
    synchronized: Boolean,
): Int = if (synchronized) 0 else currentAttempts + 1

// AudioTrack may report the same short interruption for several consecutive writes.
// Count distinct episodes, while allowing sustained starvation to trigger recovery.
internal class AudioUnderrunWindow {
    private data class Sample(val timeMs: Long, val rendered: Int?)
    private val samples = ArrayDeque<Sample>()
    fun clear() = samples.clear()
    fun record(nowMs: Long, rendered: Int? = null): Int {
        while (samples.isNotEmpty() && nowMs - samples.first().timeMs > 15_000L) samples.removeFirst()
        if (samples.isNotEmpty() && nowMs - samples.last().timeMs < 1_000L) return 0
        samples.addLast(Sample(nowMs, rendered))
        return samples.size
    }

    fun shouldRecover(queuedMs: Long): Boolean {
        if (samples.size < 3) return false
        // A short AudioTrack scheduling burst can occur with many playable
        // segments still queued. Only give it extra time while video advances.
        if (samples.size >= 5 || queuedMs < 4_000L) return true
        val previous = samples[samples.lastIndex - 1].rendered ?: return true
        val current = samples.last().rendered ?: return true
        return current <= previous
    }
}

// Media3 may render a poster frame many seconds before the clock starts.
// Count a real start once per prepare, irrespective of callback order.
internal class LiveVideoStart {
    private var picture = false
    var started = false
        private set
    private var expiredSamples = 0
    private var recoveredWindow = false

    // A guarded opening can have just one new segment. Its first image
    // proves decoding works, even before the buffer can start the clock.
    fun awaitingLiveSupply(resumeAfter: LiveEdge?) = picture && !started && resumeAfter != null

    // A sliding live playlist can evict the stalled position before ExoPlayer
    // reports BEHIND_LIVE_WINDOW. Ignore a single playlist timestamp correction
    // and never discard buffered video. Keep the regular error retry in reserve.
    fun recoverExpiredPosition(eligible: Boolean, positionMs: Long, bufferedMs: Long): Boolean {
        if (!started || recoveredWindow) return false
        if (!eligible || positionMs !in -86_400_000L..-500L || bufferedMs !in 0L..500L) {
            expiredSamples = 0
            return false
        }
        if (++expiredSamples < 2) return false
        recoveredWindow = true
        return true
    }

    // A stalled or regressed live window must not replay its old tail on a local seek.
    fun switchStuckPlaylist(live: Boolean, stuck: Boolean, reset: Boolean): Boolean =
        started && live && (stuck || reset)

    // A generic I/O failure can wrap or omit a playlist reset. The live
    // default is relative to the same window and may point into old media.
    fun wouldReplay(live: Boolean, positionMs: Long, restartMs: Long): Boolean =
        started && live && positionMs >= 0 && (restartMs < 0 || positionMs - restartMs > 500L)

    fun update(rendered: Boolean, playing: Boolean): Boolean {
        picture = picture || rendered
        if (started || !picture || !playing) return false
        started = true
        return true
    }
}

@OptIn(UnstableApi::class)
class Media3VideoPlayer(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    private val stabilityProfile: IptvStabilityProfile = IptvStabilityProfile.FAST_START,
    private val relayHls: Boolean = false,
) : VideoPlayer(coroutineScope) {
    private val log = Logger.create(javaClass.simpleName)
    private var liveOffsetTargetMs: Long? = null
    private var preparedMediaItemLiveOffsetTargetMs: Long? = null
    private var liveOffsetAdjustmentAttempts = 0

    private val toneMappingCodecAdapterFactory = object : MediaCodecAdapter.Factory {
        private val delegate = DefaultMediaCodecAdapterFactory(context).let { factory ->
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.M) {
                factory.forceDisableAsynchronous()
            } else {
                factory
            }
        }

        override fun createAdapter(
            configuration: MediaCodecAdapter.Configuration,
        ): MediaCodecAdapter {
            val decoderSupportsFormat = runCatching {
                configuration.codecInfo.isFormatSupported(configuration.format)
            }.getOrDefault(true)
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                configuration.surface != null &&
                decoderSupportsFormat &&
                !supportsHdrOutput(configuration.format)
            ) {
                configuration.mediaFormat.setInteger(
                    MediaFormat.KEY_COLOR_TRANSFER_REQUEST,
                    MediaFormat.COLOR_TRANSFER_SDR_VIDEO,
                )
                log.i("Requesting decoder HDR-to-SDR tone mapping for this display")
                return runCatching {
                    delegate.createAdapter(configuration)
                }.getOrElse {
                    configuration.mediaFormat.removeKey(MediaFormat.KEY_COLOR_TRANSFER_REQUEST)
                    log.w("Decoder rejected HDR-to-SDR tone mapping; retrying native output")
                    delegate.createAdapter(configuration)
                }
            }
            return delegate.createAdapter(configuration)
        }
    }

    private val mediaCookies = mutableListOf<Cookie>()
    private val mediaCookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            synchronized(mediaCookies) {
                val now = System.currentTimeMillis()
                mediaCookies.removeAll { existing ->
                    existing.expiresAt < now || cookies.any { incoming ->
                        existing.name == incoming.name &&
                            existing.domain == incoming.domain &&
                            existing.path == incoming.path
                    }
                }
                mediaCookies += cookies.filter { it.expiresAt >= now }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            synchronized(mediaCookies) {
                val now = System.currentTimeMillis()
                mediaCookies.removeAll { it.expiresAt < now }
                mediaCookies.filter { it.matches(url) }
            }
    }

    private val mediaHttpClient by lazy { playbackClient(OkHttp.client.newBuilder()) }
    internal var opening: okhttp3.Interceptor? = null
    internal var fastHandshakeFallback = false
    internal var useLiveReserve = false
    internal var bufferBatchedRelay = false
    internal var liveGuard: LivePlaylistGuard? = null
    private var liveParser: LivePlaylistParser? = null
    internal val awaitingLiveSupply get() = liveStart.awaitingLiveSupply(liveParser?.opening?.resumeAfter)
    internal fun markFailedWindow() { if (startedLive || awaitingLiveSupply) liveParser?.markFailed() }
    internal fun stalledPlaylist(durationMs: Long) = startedLive && liveParser?.unchangedFor(durationMs) == true
    private var reserveSource: ReservedLiveSource? = null
    private var startupPolicy = StartupHandshakePolicy(relay = false)
    private val relayHttpClient by lazy {
        playbackClient(StrictAulamaHttpClient.relayBuilder().apply { opening?.let { addInterceptor(it) } })
    }

    private fun playbackClient(builder: OkHttpClient.Builder): OkHttpClient =
        builder.cookieJar(mediaCookieJar)
            .connectTimeout(Configs.videoPlayerLoadTimeout, TimeUnit.MILLISECONDS)
            .readTimeout(Configs.videoPlayerLoadTimeout, TimeUnit.MILLISECONDS)
            .writeTimeout(Configs.videoPlayerLoadTimeout, TimeUnit.MILLISECONDS)
            .build()

    private val lowRam =
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true
    private val liveBuffer = LiveBuffer(lowRam)
    private var prefetch: LiveSegmentPrefetch? = null

    private fun refreshPrefetch() {
        val queue = prefetch ?: return
        val list = (videoPlayer.currentManifest as? HlsManifest)?.mediaPlaylist
        if (liveBuffer.reserveMs == 0 || !adaptiveLive() || list == null || list.hasEndTag ||
            list.segments.size !in 2..120
        ) {
            queue.update(emptyList())
            return
        }
        val base = list.baseUri?.toHttpUrlOrNull() ?: return queue.update(emptyList())
        // Never predict URLs or cross discontinuities, byte ranges, keys or initialization maps.
        val segments = list.segments.mapIndexedNotNull { index, item ->
            if (item.hasGapTag || item.byteRangeLength != C.LENGTH_UNSET.toLong() ||
                item.fullSegmentEncryptionKeyUri != null || item.drmInitData != null ||
                item.initializationSegment != null || item.relativeDiscontinuitySequence != 0 ||
                item.parts.isNotEmpty()
            ) return@mapIndexedNotNull null
            val url = base.resolve(item.url) ?: return@mapIndexedNotNull null
            LiveSegmentPrefetch.Segment(list.mediaSequence + index, url)
        }
        queue.update(segments, allowNext = videoPlayer.totalBufferedDuration <= 12_000)
    }

    private fun adaptiveLive() = liveStart.started && liveOffsetTargetMs == null &&
        videoPlayer.playWhenReady && videoPlayer.isCurrentMediaItemLive && !videoPlayer.isPlayingAd &&
        currentRoute?.url?.contains("playseek=", ignoreCase = true) != true

    private val videoPlayer by lazy {
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun getCodecAdapterFactory(): MediaCodecAdapter.Factory =
                toneMappingCodecAdapterFactory
        }
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(
                if (Configs.videoPlayerForceSoftDecode)
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
            )

        val bufferTuning = media3BufferTuning(stabilityProfile)
        ExoPlayer
            .Builder(context)
            .setRenderersFactory(renderersFactory)
            .setLoadControl(LiveLoadControl(bufferTuning, liveBuffer))
            .build()
            .apply { playWhenReady = false }
    }
    private fun dataSourceFactory(route: ChannelRoute): DefaultDataSource.Factory {
        val session = AulamaPlaybackAuthorization.sessionFor(route.url)
        val requestHeaders = route.requestHeaders + session?.headers().orEmpty()
        val isRelay = route.relayHls || session != null || route.url.toHttpUrlOrNull()?.let {
            it.isHttps && it.host == "aulama.org" && it.port == 443 &&
                it.encodedPath == "/hermes-api/iptv/hls"
        } == true
        val base = if (isRelay) relayHttpClient else mediaHttpClient
        val transport = if (route.needsNowNewsRefresh || session != null) {
            base.newBuilder().apply {
                if (route.needsNowNewsRefresh) addInterceptor(NowNewsPlaylist(route.url, route.nowNewsRelayId))
                // Also covers media requests and prefetches made from an older playlist.
                if (session != null) addNetworkInterceptor { chain ->
                    chain.proceed(session.forRequest(chain.request()))
                }
            }.build()
        } else base
        prefetch?.update(emptyList())
        val unmetered = runCatching {
            !(context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
        }.getOrDefault(false)
        prefetch = if (!lowRam && unmetered) LiveSegmentPrefetch(transport) else null
        val client = prefetch?.let { transport.newBuilder().eventListener(it).addInterceptor(it).build() } ?: transport
        return DefaultDataSource.Factory(
            context,
            OkHttpDataSource.Factory(client).apply {
                setUserAgent(Configs.videoPlayerUserAgent)
                if (requestHeaders.isNotEmpty()) {
                    setDefaultRequestProperties(requestHeaders)
                }
            },
        )
    }

    private val contentTypeAttempts = mutableMapOf<Int, Boolean>()
    private val resilientExtractorsFactory = DefaultExtractorsFactory()
        .setTsExtractorFlags(
            DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS or
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
        )
    private var updatePositionJob: Job? = null
    private var playbackHealthJob: Job? = null
    private var playbackHealthEpoch = 0L
    private var playbackHealthReported = false
    private val recentAudioUnderruns = AudioUnderrunWindow()
    private var recoverableErrorRetries = 0
    private var currentRoute: ChannelRoute? = null
    private var currentSurfaceView: SurfaceView? = null
    private var currentTextureView: TextureView? = null

    private fun supportsHdrOutput(format: Format): Boolean {
        val requiredHdrTypes = when {
            format.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION ->
                intArrayOf(Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION)
            format.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG ->
                intArrayOf(Display.HdrCapabilities.HDR_TYPE_HLG)
            format.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 ->
                intArrayOf(
                    Display.HdrCapabilities.HDR_TYPE_HDR10,
                    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS,
                )
            else -> return true
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val display = context.getSystemService(DisplayManager::class.java)
            ?.getDisplay(Display.DEFAULT_DISPLAY)
            ?: return false
        val supportedTypes = display.hdrCapabilities.supportedHdrTypes
        return requiredHdrTypes.any(supportedTypes::contains)
    }


    private fun getMediaSource(
        uri: Uri,
        route: ChannelRoute,
        contentType: Int? = null,
    ): MediaSource? {
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .apply {
                liveTargetForPlayback(route.relayHls, liveOffsetTargetMs, route.nowNewsRelayId != null)?.let { targetOffsetMs ->
                    setLiveConfiguration(
                        MediaItem.LiveConfiguration.Builder()
                            .setTargetOffsetMs(targetOffsetMs)
                            .build()
                    )
                }
            }
            .build()
        val dataSourceFactory = dataSourceFactory(route)

        if (uri.toString().startsWith("rtp://")) {
            return RtspMediaSource.Factory().createMediaSource(mediaItem)
        }

        return when (val type = contentType ?: Util.inferContentType(uri)) {
            C.CONTENT_TYPE_HLS -> {
                val factory = HlsMediaSource.Factory(dataSourceFactory)
                if (liveOffsetTargetMs == null && isLiveSession(true, route.url)) {
                    liveGuard?.let { guard ->
                        val parser = LivePlaylistParser(guard)
                        liveParser = parser
                        factory.setPlaylistParserFactory(parser)
                    }
                }
                if (fastHandshakeFallback || route.relayHls) {
                    factory.setLoadErrorHandlingPolicy(startupPolicy)
                }
                if (route.relayHls) {
                    // Default 3.5 target durations can expire between two normal batches.
                    // The independent 12 s playback-stall watchdog remains active.
                    factory.setPlaylistTrackerFactory { data, errors, parsers, cmcd ->
                        DefaultHlsPlaylistTracker(data, errors, parsers, cmcd, 7.5)
                    }
                }
                val hls = factory.createMediaSource(mediaItem)
                val recovery = liveParser?.opening?.takeIf { liveGuard?.recovering == true }
                if ((useLiveReserve || bufferBatchedRelay || recovery != null) && liveOffsetTargetMs == null) {
                    ReservedLiveSource(hls, lowRam, recovery, batchOnly = !useLiveReserve)
                        .also { reserveSource = it }
                } else hls
            }

            C.CONTENT_TYPE_RTSP -> {
                RtspMediaSource.Factory().setDebugLoggingEnabled(true).createMediaSource(mediaItem)
            }

            C.CONTENT_TYPE_OTHER -> {
                val factory = ProgressiveMediaSource.Factory(dataSourceFactory, resilientExtractorsFactory)
                // Extensionless live endpoints can fail during a redirect before
                // Media3 has enough bytes to identify the actual container.
                if (fastHandshakeFallback && !route.relayHls) {
                    factory.setLoadErrorHandlingPolicy(startupPolicy)
                }
                factory.createMediaSource(mediaItem)
            }

            else -> {
                triggerError(
                    PlaybackException.UNSUPPORTED_TYPE.copy(
                        errorCodeName = "${PlaybackException.UNSUPPORTED_TYPE.message}_$type"
                    )
                )
                null
            }
        }
    }

    private val drainMonitor = RelayDrainMonitor()

    internal val relayBufferedMs get() = videoPlayer.totalBufferedDuration
    internal var onSupplyDiscontinuity: () -> Unit = {}

    internal fun resetDrain() = drainMonitor.reset()

    internal fun sampleDrain(): RelayDrainMonitor.Action? {
        if (!relayHls || liveOffsetTargetMs != null || !videoPlayer.isCurrentMediaItemLive ||
            videoPlayer.isPlayingAd
        ) return drainMonitor.reset()
        val list = (videoPlayer.currentManifest as? HlsManifest)?.mediaPlaylist ?: return drainMonitor.reset()
        if (list.hasEndTag) return drainMonitor.reset()
        return drainMonitor.sample(
            android.os.SystemClock.elapsedRealtime(), list.mediaSequence, list.segments.size,
            list.targetDurationUs / 1_000, videoPlayer.totalBufferedDuration,
        )
    }

    // The normal live default may leave just three segments after a batched
    // update. Start inside the newly published window without waiting for more.
    private fun seekPastExpiredWindow() {
        val route = currentRoute
        val timeline = videoPlayer.currentTimeline
        val window = if (timeline.windowCount == 1) timeline.getWindow(0, Timeline.Window()) else null
        val list = (window?.manifest as? HlsManifest)?.mediaPlaylist
        val targetUs = if (route?.relayHls == true && route.nowNewsRelayId == null &&
            adaptiveLive() && window?.isDynamic == true && window.isSeekable &&
            list != null && !list.hasEndTag && list.startOffsetUs == C.TIME_UNSET &&
            list.trailingParts.isEmpty() && list.segments.size in 16..120 &&
            list.segments.none { it.hasGapTag || it.relativeDiscontinuitySequence != 0 || it.parts.isNotEmpty() }
        ) {
            expiredWindowStartUs(
                videoPlayer.currentPosition, videoPlayer.totalBufferedDuration,
                list.durationUs, window.defaultPositionUs, list.segments.map { it.relativeStartTimeUs },
                lowRam, liveParser?.opening?.resumeAfter, list.mediaSequence,
                list.startTimeUs.takeIf { list.hasProgramDateTime },
            )
        } else null
        startupPolicy.recovery.reset(list?.mediaSequence?.takeIf {
            targetUs != null && list.segments.size == 16
        })
        if (targetUs != null) videoPlayer.seekTo(targetUs / 1_000L) else videoPlayer.seekToDefaultPosition()
    }

    private var liveStart = LiveVideoStart()
    private var startedLive = false

    private fun prepareInternal(route: ChannelRoute, contentType: Int? = null) {
        liveBuffer.reset()
        liveStart = LiveVideoStart()
        startupPolicy = StartupHandshakePolicy(relay = route.relayHls)
        startedLive = false
        playbackHealthJob?.cancel()
        playbackHealthReported = false
        recentAudioUnderruns.clear()
        liveOffsetAdjustmentAttempts = 0
        currentRoute = route
        val uri = Uri.parse(route.url.let { if (it.endsWith("?")) "${it}t" else it })
        val resolvedContentType = contentType ?: if (route.relayHls || isLikelyHlsStreamUrl(route.url)) {
            C.CONTENT_TYPE_HLS
        } else {
            Util.inferContentType(uri)
        }
        reserveSource = null
        liveParser = null
        val mediaSource = getMediaSource(uri, route, resolvedContentType)

        if (mediaSource != null) {
            contentTypeAttempts[resolvedContentType] = true
            // VideoPlayerScreen's overlay hides stale frames. Never lockCanvas() this
            // decoder surface: its CPU producer stays connected and blocks MediaCodec.
            videoPlayer.clearVideoSurface()
            videoPlayer.stop()
            videoPlayer.clearMediaItems()
            videoPlayer.setMediaSource(mediaSource)
            preparedMediaItemLiveOffsetTargetMs = liveOffsetTargetMs
            currentSurfaceView?.let(videoPlayer::setVideoSurfaceView)
            currentTextureView?.let(videoPlayer::setVideoTextureView)
            videoPlayer.prepare()
            if (canStartPlayback) videoPlayer.play()
            triggerPrepared()
        }
        updatePositionJob?.cancel()
        updatePositionJob = null
    }

    private val playerListener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            triggerResolution(videoSize.width, videoSize.height)
        }


        override fun onPlayerError(ex: androidx.media3.common.PlaybackException) {
            log.e("onPlayerError", ex)

            // A sliding playlist can still list media that has already expired.
            // Reopen the same source once without the extra delay, only before
            // playback. A mid-programme retry must not replay previous content.
            val causes = generateSequence<Throwable>(ex) { it.cause }.take(10).toList()
            if (causes.any { it is StaleLiveWindow }) {
                log.d("TVTune rejected stale live window")
                triggerPlaybackDegraded("playlist-stuck")
                return
            }
            val status = causes
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
            val route = currentRoute
            if (route != null && canStartPlayback && liveOffsetTargetMs == null &&
                retryAtNormalOffset(reserveSource?.extended == true, liveStart.started, status)
            ) {
                useLiveReserve = false
                bufferBatchedRelay = false
                opening = null
                log.d("TVTune expired reserve, retrying current source at normal offset")
                prepareInternal(route, C.CONTENT_TYPE_HLS)
                return
            }

            // No video reached the decoder. Avoid another full engine timeout on the
            // same failed handshake when another source or transport is available.
            if ((fastHandshakeFallback && startupHandshakeFailed(ex, liveStart.started)) ||
                ((fastHandshakeFallback || route?.relayHls == true) && startupCertificateRejected(ex, liveStart.started))
            ) {
                triggerError(PlaybackException(ex.errorCodeName, ex.errorCode, transportFailure = true))
                return
            }

            val activeLive = startedLive && canStartPlayback && videoPlayer.playWhenReady
            val recovery = startupPolicy.recovery
            val pending = recovery.sequence
            val eligible = activeLive && liveGuard != null && adaptiveLive()
            val canAdvance = if (pending != null && eligible && videoPlayer.currentTimeline.windowCount == 1) {
                val window = videoPlayer.currentTimeline.getWindow(0, Timeline.Window())
                val list = (window.manifest as? HlsManifest)?.mediaPlaylist
                window.isDynamic && window.isSeekable && list != null && !list.hasEndTag &&
                    canAdvancePastMissingReserve(
                        pending, status, list.mediaSequence, videoPlayer.currentPosition,
                        window.defaultPositionMs, window.durationMs,
                    )
            } else false
            when (recovery.onError(eligible, status, canAdvance)) {
                ExpiredLiveRecovery.Action.ADVANCE -> {
                    videoPlayer.seekToDefaultPosition()
                    videoPlayer.prepare()
                    return
                }
                ExpiredLiveRecovery.Action.WATCH -> {
                    triggerPlaybackDegraded("playlist-stuck")
                    return
                }
                ExpiredLiveRecovery.Action.NORMAL -> Unit
            }
            if (awaitingLiveSupply && (ex.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    ex.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW)
            ) {
                triggerPlaybackDegraded("playlist-stuck")
                return
            }
            if (liveStart.switchStuckPlaylist(
                    live = activeLive,
                    stuck = causes.any { it is HlsPlaylistTracker.PlaylistStuckException },
                    reset = causes.any { it is HlsPlaylistTracker.PlaylistResetException },
                )
            ) {
                triggerPlaybackDegraded("playlist-stuck")
                return
            }
            when (ex.errorCode) {
                androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
                androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED,
                androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> {
                    if (recoverableErrorRetries < MAX_RECOVERABLE_ERROR_RETRIES) {
                        if (activeLive && ex.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED) {
                            val timeline = videoPlayer.currentTimeline
                            val index = videoPlayer.currentMediaItemIndex
                            val restartMs = if (index in 0 until timeline.windowCount) {
                                timeline.getWindow(index, Timeline.Window()).defaultPositionMs
                            } else C.TIME_UNSET
                            if (liveStart.wouldReplay(activeLive, videoPlayer.currentPosition, restartMs)) {
                                triggerPlaybackDegraded("playlist-stuck")
                                return
                            }
                        }
                        recoverableErrorRetries += 1
                        if (activeLive && ex.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                            seekPastExpiredWindow()
                        } else {
                            videoPlayer.seekToDefaultPosition()
                        }
                        videoPlayer.prepare()
                    } else {
                        triggerError(PlaybackException(ex.errorCodeName, ex.errorCode))
                    }
                }

                // 非標準直播網址可能沒有副檔名；解析失敗時有限次嘗試其他容器。
                androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> {
                    videoPlayer.currentMediaItem?.localConfiguration?.uri?.let {
                        if (contentTypeAttempts[C.CONTENT_TYPE_HLS] != true) {
                            currentRoute?.let { route -> prepareInternal(route, C.CONTENT_TYPE_HLS) }
                        } else if (contentTypeAttempts[C.CONTENT_TYPE_OTHER] != true) {
                            currentRoute?.let { route -> prepareInternal(route, C.CONTENT_TYPE_OTHER) }
                        } else if (it.scheme.equals("rtsp", ignoreCase = true) &&
                            contentTypeAttempts[C.CONTENT_TYPE_RTSP] != true
                        ) {
                            currentRoute?.let { route -> prepareInternal(route, C.CONTENT_TYPE_RTSP) }
                        } else {
                            val type = Util.inferContentType(it)
                            triggerError(
                                PlaybackException.UNSUPPORTED_TYPE.copy(
                                    errorCodeName = "${PlaybackException.UNSUPPORTED_TYPE.message}_$type"
                                )
                            )
                        }
                    }
                }

                else -> {
                    triggerError(PlaybackException(ex.errorCodeName, ex.errorCode))
                }
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            refreshPrefetch()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                updatePositionJob?.cancel()
                cancelTimelineWatchdog()
                prefetch?.update(emptyList())
                if (startedLive && canStartPlayback && videoPlayer.playWhenReady) {
                    triggerPlaybackDegraded("live-ended")
                    return
                }
            }
            if (playbackState == Player.STATE_BUFFERING) {
                if (adaptiveLive()) liveBuffer.rebuffer()
                triggerBuffering(true)
            } else if (playbackState == Player.STATE_READY) {
                startupPolicy.recovery.reset()
                triggerReady()
                if (liveOffsetTargetMs != null) {
                    applyLiveOffsetTarget()
                }

                updatePositionJob?.cancel()
                val attempt = liveStart
                val isReplay = currentRoute?.url?.contains("playseek=", ignoreCase = true) == true
                updatePositionJob = coroutineScope.launch {
                    while (attempt === liveStart) {
                        val stalledLive = videoPlayer.playbackState == Player.STATE_BUFFERING &&
                            videoPlayer.playWhenReady && videoPlayer.isCurrentMediaItemLive &&
                            liveOffsetTargetMs == null && !isReplay && !videoPlayer.isPlayingAd
                        if (attempt.recoverExpiredPosition(
                                stalledLive, videoPlayer.currentPosition, videoPlayer.totalBufferedDuration,
                            )
                        ) {
                            seekPastExpiredWindow()
                        }
                        val livePosition =
                            System.currentTimeMillis() - videoPlayer.currentLiveOffset

                        triggerCurrentPosition(
                            if (livePosition > 0) livePosition else videoPlayer.currentPosition,
                            monitorTimelineStall = canStartPlayback && videoPlayer.playWhenReady,
                        )
                        delay(1000)
                    }
                }

                triggerDuration(videoPlayer.duration)
            }

            if (playbackState != Player.STATE_BUFFERING) {
                triggerBuffering(false)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            playbackHealthEpoch++
            triggerIsPlayingChanged(isPlaying)
            checkStart(rendered = false)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            liveBuffer.reset()
            playbackHealthEpoch++
            prefetch?.update(emptyList())
            onSupplyDiscontinuity()
        }

        override fun onRenderedFirstFrame() {
            startupPolicy.rendered = true
            checkStart(rendered = true)
        }

        private fun checkStart(rendered: Boolean) {
            if (liveStart.update(rendered, videoPlayer.isPlaying)) {
                // ENDLIST can turn a live timeline into a static one at completion.
                startedLive = isLiveSession(
                    videoPlayer.isCurrentMediaItemLive && videoPlayer.isCurrentMediaItemDynamic,
                    currentRoute?.url,
                )
                if (startedLive && (relayHls || useLiveReserve) && !videoPlayer.currentTimeline.isEmpty) {
                    val window = videoPlayer.currentTimeline.getWindow(0, Timeline.Window())
                    log.d("TVTune windowMs=${window.durationMs} targetMs=${window.liveConfiguration?.targetOffsetMs} queuedMs=${videoPlayer.totalBufferedDuration}")
                }
                triggerFirstFrame()
                startPlaybackHealthMonitor()
            }
        }
    }

    private fun startPlaybackHealthMonitor() {
        playbackHealthJob?.cancel()
        playbackHealthReported = false
        recentAudioUnderruns.clear()
        playbackHealthJob = coroutineScope.launch {
            val window = Timeline.Window()
            fun outputClockMs(): Long {
                val timeline = videoPlayer.currentTimeline
                val index = videoPlayer.currentMediaItemIndex
                val position = videoPlayer.currentPosition
                if (!startedLive || index !in 0 until timeline.windowCount) return position
                timeline.getWindow(index, window)
                if (window.firstPeriodIndex != window.lastPeriodIndex) return position
                return outputPositionMs(position, window.positionInFirstPeriodMs)
            }

            delay(2_000L)
            var counters = videoPlayer.videoDecoderCounters
            counters?.ensureUpdated()
            var previousRendered = counters?.renderedOutputBufferCount ?: 0
            var previousDropped = counters?.droppedBufferCount ?: 0
            var previousPosition = outputClockMs()
            var epoch = playbackHealthEpoch
            var warmingUp = true
            val output = VideoOutputWatch()

            while (!playbackHealthReported) {
                delay(3_000L)
                val active = videoPlayer.videoDecoderCounters
                active?.ensureUpdated()
                val position = outputClockMs()
                val rendered = active?.renderedOutputBufferCount ?: 0
                val dropped = active?.droppedBufferCount ?: 0
                if (active == null || active !== counters || epoch != playbackHealthEpoch ||
                    !videoPlayer.isPlaying || videoPlayer.playbackState != Player.STATE_READY ||
                    rendered < previousRendered || dropped < previousDropped
                ) {
                    // Also discard intervals that contained a brief seek or
                    // rebuffer even if we were already playing at both ends.
                    output.reset()
                } else {
                    val visible = videoPlayer.videoFormat != null &&
                        (currentSurfaceView?.let { it.isShown && it.holder.surface?.isValid == true } == true ||
                            currentTextureView?.let { it.isShown && it.isAvailable } == true)
                    val reason = output.degradation(
                        rendered - previousRendered, dropped - previousDropped, position - previousPosition,
                        visible, videoPlayer.totalBufferedDuration, warmingUp,
                    )
                    if (reason != null) {
                        playbackHealthReported = true
                        triggerPlaybackDegraded(reason)
                        return@launch
                    }
                }
                warmingUp = false
                counters = active
                epoch = playbackHealthEpoch
                previousRendered = rendered
                previousDropped = dropped
                previousPosition = position
            }
        }
    }

    override fun restartPlaybackHealthMonitoring() {
        startPlaybackHealthMonitor()
    }

    internal var receivedRelayPlaylist = false
        private set

    private val metadataListener = object : AnalyticsListener {
        private var firstSegment = true

        override fun onLoadCompleted(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData,
        ) {
            if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA && loadEventInfo.bytesLoaded > 0 &&
                mediaLoadData.mediaStartTimeMs != C.TIME_UNSET && mediaLoadData.mediaEndTimeMs != C.TIME_UNSET &&
                eventTime.timeline == videoPlayer.currentTimeline && adaptiveLive()
            ) {
                liveBuffer.segment(mediaLoadData.mediaEndTimeMs - mediaLoadData.mediaStartTimeMs, loadEventInfo.loadDurationMs)
                refreshPrefetch()
            }
            if (!relayHls || (receivedRelayPlaylist && !firstSegment)) return
            if (mediaLoadData.dataType == C.DATA_TYPE_MANIFEST && !receivedRelayPlaylist) {
                receivedRelayPlaylist = true
                log.d("TVTune playlistMs=${loadEventInfo.loadDurationMs}")
            } else if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA && firstSegment) {
                firstSegment = false
                log.d("TVTune segmentMs=${loadEventInfo.loadDurationMs}")
            }
        }

        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            metadata = metadata.copy(
                videoMimeType = format.sampleMimeType ?: "",
                videoWidth = format.width,
                videoHeight = format.height,
                videoColor = format.colorInfo?.toLogString() ?: "",
                // TODO 幀率、比特率目前是從tag中獲取，有的返回空，後續需要實時計算
                videoFrameRate = format.frameRate,
                videoBitrate = format.bitrate,
            )
            triggerMetadata(metadata)
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            metadata = metadata.copy(videoDecoder = decoderName)
            triggerMetadata(metadata)
        }

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            metadata = metadata.copy(
                audioMimeType = format.sampleMimeType ?: "",
                audioChannels = format.channelCount,
                audioSampleRate = format.sampleRate,
            )
            triggerMetadata(metadata)
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            metadata = metadata.copy(audioDecoder = decoderName)
            triggerMetadata(metadata)
        }

        override fun onAudioUnderrun(
            eventTime: AnalyticsListener.EventTime,
            bufferSize: Int,
            bufferSizeMs: Long,
            elapsedSinceLastFeedMs: Long,
        ) {
            if (
                playbackHealthReported ||
                !videoPlayer.isPlaying ||
                videoPlayer.playbackState != Player.STATE_READY
            ) return
            val rendered = if (startedLive) videoPlayer.videoDecoderCounters?.run {
                ensureUpdated()
                renderedOutputBufferCount
            } else null
            val count = recentAudioUnderruns.record(eventTime.realtimeMs, rendered)
            if (count == 0) return
            log.w(
                "Audio underrun: bufferSize=$bufferSize, bufferSizeMs=$bufferSizeMs, " +
                    "elapsedSinceLastFeedMs=$elapsedSinceLastFeedMs, " +
                    "samples=$count",
            )
            if (recentAudioUnderruns.shouldRecover(videoPlayer.totalBufferedDuration)) {
                playbackHealthReported = true
                triggerPlaybackDegraded("audio-underrun")
            }
        }
    }

    private val eventLogger = EventLogger()

    override fun initialize() {
        super.initialize()
        videoPlayer.addListener(playerListener)
        videoPlayer.addAnalyticsListener(metadataListener)
        videoPlayer.addAnalyticsListener(eventLogger)
    }

    override fun release() {
        prefetch?.update(emptyList())
        playbackHealthJob?.cancel()
        updatePositionJob?.cancel()
        videoPlayer.removeListener(playerListener)
        videoPlayer.removeAnalyticsListener(metadataListener)
        videoPlayer.removeAnalyticsListener(eventLogger)
        videoPlayer.release()
        super.release()
    }

    override fun prepare(route: ChannelRoute) {
        contentTypeAttempts.clear()
        recoverableErrorRetries = 0
        prepareInternal(route)
    }

    override fun play() {
        if (canStartPlayback) videoPlayer.play()
    }

    override fun pause() {
        cancelTimelineWatchdog()
        prefetch?.update(emptyList())
        videoPlayer.pause()
    }

    override fun seekTo(position: Long) {
        videoPlayer.seekTo(position)
    }

    override fun setLiveOffsetTargetMs(targetMs: Long?): Boolean {
        val normalizedTarget = targetMs?.coerceIn(
            MIN_CAPTION_LIVE_OFFSET_MS,
            MAX_CAPTION_LIVE_OFFSET_MS,
        )
        val previousTarget = liveOffsetTargetMs
        if (normalizedTarget != previousTarget) liveOffsetAdjustmentAttempts = 0
        liveOffsetTargetMs = normalizedTarget
        if (videoPlayer.currentMediaItem == null) return true
        // LiveConfiguration is immutable. The owner must rebuild this same route once
        // before verification whenever the desired target differs, including OFF/null.
        if (preparedMediaItemLiveOffsetTargetMs != normalizedTarget) return false
        return applyLiveOffsetTarget()
    }

    private fun applyLiveOffsetTarget(): Boolean {
        if (!videoPlayer.isCurrentMediaItemLive) return false
        val targetMs = liveOffsetTargetMs
        if (targetMs == null) {
            liveOffsetAdjustmentAttempts = 0
            return true
        }
        val currentOffsetMs = videoPlayer.currentLiveOffset
        if (currentOffsetMs == C.TIME_UNSET) return false
        val seekPositionMs = liveOffsetSeekPositionMs(
            currentPositionMs = videoPlayer.currentPosition,
            currentOffsetMs = currentOffsetMs,
            targetOffsetMs = targetMs,
            toleranceMs = LIVE_OFFSET_TOLERANCE_MS,
        ) ?: run {
            liveOffsetAdjustmentAttempts = 0
            return true
        }
        if (liveOffsetAdjustmentAttempts >= MAX_LIVE_OFFSET_ADJUSTMENT_ATTEMPTS) return false
        videoPlayer.seekTo(seekPositionMs)
        val adjustedOffsetMs = videoPlayer.currentLiveOffset
        val synchronized = adjustedOffsetMs != C.TIME_UNSET &&
            kotlin.math.abs(adjustedOffsetMs - targetMs) < LIVE_OFFSET_TOLERANCE_MS
        liveOffsetAdjustmentAttempts = updatedLiveOffsetAdjustmentAttempts(
            currentAttempts = liveOffsetAdjustmentAttempts,
            synchronized = synchronized,
        )
        return synchronized
    }

    override fun stop() {
        prefetch?.update(emptyList())
        playbackHealthJob?.cancel()
        recoverableErrorRetries = 0
        videoPlayer.stop()
        updatePositionJob?.cancel()
        super.stop()
    }

    override fun setVideoSurfaceView(surfaceView: SurfaceView) {
        currentSurfaceView = surfaceView
        currentTextureView = null
        videoPlayer.setVideoSurfaceView(surfaceView)
    }

    override fun setVideoTextureView(textureView: TextureView) {
        currentTextureView = textureView
        currentSurfaceView = null
        videoPlayer.setVideoTextureView(textureView)
    }

    companion object {
        private const val MIN_CAPTION_LIVE_OFFSET_MS = 6_000L
        private const val MAX_CAPTION_LIVE_OFFSET_MS = 14_000L
        private const val LIVE_OFFSET_TOLERANCE_MS = 600L
        private const val MAX_LIVE_OFFSET_ADJUSTMENT_ATTEMPTS = 4
        private const val MAX_RECOVERABLE_ERROR_RETRIES = 1
        internal fun requiresTvbHlsSession(route: ChannelRoute): Boolean =
            isTvbHlsSessionUrl(route.url)
    }
}
