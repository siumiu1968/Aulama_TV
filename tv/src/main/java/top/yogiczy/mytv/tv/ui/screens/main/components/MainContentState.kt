package top.yogiczy.mytv.tv.ui.screens.main.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine   // 1. 新增
import androidx.compose.ui.platform.LocalContext          // 2. 新增
import android.os.Build
import android.content.Context
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.LiveEdge
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.LiveFeedGuards
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.LivePlaylistGuard
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.LiveRestart
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.LiveRestartProbe
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.RelayDrainMonitor
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.prefersMedia3ForLive
import top.yogiczy.mytv.tv.ui.utils.Configs
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import androidx.core.content.ContextCompat
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList
import top.yogiczy.mytv.core.data.entities.channel.ChannelQuality
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList.Companion.channelIdx
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList.Companion.channelList
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeReserve
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeReserveList
import top.yogiczy.mytv.core.data.utils.ChannelUtil
import top.yogiczy.mytv.core.data.utils.Constants
import top.yogiczy.mytv.core.data.utils.Loggable
import top.yogiczy.mytv.tv.ui.material.Snackbar
import top.yogiczy.mytv.tv.ui.screens.settings.SettingsViewModel
import top.yogiczy.mytv.tv.ui.screens.videoplayer.VideoPlayerState
import top.yogiczy.mytv.tv.ui.screens.videoplayer.rememberVideoPlayerState
import top.yogiczy.mytv.tv.ui.utils.IptvDisplayCapabilities
import top.yogiczy.mytv.tv.ui.utils.IptvDegradationReason
import top.yogiczy.mytv.tv.ui.utils.IptvPlaybackHealthPolicy
import top.yogiczy.mytv.tv.ui.utils.IptvPlaybackMode
import top.yogiczy.mytv.tv.ui.utils.IptvNetworkScope
import top.yogiczy.mytv.tv.ui.utils.IptvRouteProbe
import top.yogiczy.mytv.tv.ui.utils.IptvRouteSessionPolicy
import top.yogiczy.mytv.tv.ui.utils.IptvRouteProbeResult
import top.yogiczy.mytv.tv.ui.utils.IptvRouteProbeStatus
import top.yogiczy.mytv.tv.ui.utils.IptvRouteHealth
import top.yogiczy.mytv.tv.ui.utils.IptvRouteHealthStore
import top.yogiczy.mytv.tv.ui.utils.IptvRoutePriorityStore
import top.yogiczy.mytv.tv.ui.utils.keepManualFourKFallbacksTogether
import top.yogiczy.mytv.tv.ui.utils.mergeRouteAttemptOrder
import top.yogiczy.mytv.tv.ui.utils.orderRoutesForDisplay
import top.yogiczy.mytv.tv.ui.utils.orderRoutesByProbe
import top.yogiczy.mytv.tv.ui.utils.remainingProbeViableRoutes
import top.yogiczy.mytv.tv.ui.utils.reorderUnattemptedRoutesByProbe
import top.yogiczy.mytv.tv.ui.utils.selectSoftRevisitRoute
import top.yogiczy.mytv.tv.ui.utils.currentIptvNetworkScope
import top.yogiczy.mytv.tv.ui.utils.isIptvNetworkHandover
import top.yogiczy.mytv.tv.account.AulamaAccount
import top.yogiczy.mytv.tv.account.RelayStandby
import top.yogiczy.mytv.tv.account.AulamaSyncProtocol
import top.yogiczy.mytv.tv.account.AulamaPlaybackCandidate
import top.yogiczy.mytv.tv.account.AulamaPlaybackAuthorization
import top.yogiczy.mytv.tv.account.NOW_NEWS_ENTRY
import top.yogiczy.mytv.tv.account.NowNewsRelayProbe
import top.yogiczy.mytv.tv.account.AulamaPlaybackPolicy
import top.yogiczy.mytv.tv.account.AulamaAccountManager
import top.yogiczy.mytv.tv.account.AulamaPlaybackTransport
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private const val STABLE_WATCH_SAMPLE_MS = 60_000L
private const val STABLE_WATCH_POLL_MS = 5_000L
private const val STABLE_WATCH_FINAL_CREDIT_MS = 45_000L
private const val QUICK_ROUTE_EXIT_MS = 25_000L
private const val RELAY_RESOLUTION_TIMEOUT_MS = 4_000L
private const val SAME_CANDIDATE_RELOAD_DELAY_MS = 260L
private const val ROUTE_REVISIT_MIN_INTERVAL_MS = 5_000L
private const val MAX_ROUTE_ATTEMPT_PASSES = 2

private enum class NetworkHandoverAction {
    NONE,
    RESTARTED,
    SUPPRESS_HEALTH,
}

// Credit only the uninterrupted tail of this session. Wall-clock time includes
// pauses, background time, loading an alternate decoder and network outages.
internal fun remainingStableWatchMs(continuousMs: Long, creditedMs: Long): Long =
    (continuousMs - creditedMs).coerceAtLeast(0L).takeIf { it >= STABLE_WATCH_FINAL_CREDIT_MS } ?: 0L

internal fun hasAutomaticStallAlternative(
    preference: String,
    nextTransportAllowed: Boolean,
    probeAgeMs: Long,
    nextProbe: IptvRouteProbeStatus?,
    nextSourceAllowed: Boolean = false,
): Boolean = when (preference) {
    "auto" -> nextTransportAllowed || nextSourceAllowed
    AulamaPlaybackPolicy.DEFAULT_PREFERENCE_ID -> preferStallBackup(true, false, probeAgeMs, nextProbe)
    else -> false
}

internal fun preferStallBackup(
    automaticLive: Boolean,
    hasTransport: Boolean,
    probeAgeMs: Long,
    nextProbe: IptvRouteProbeStatus?,
): Boolean = automaticLive && (hasTransport ||
    (probeAgeMs in 0L..30_000L && nextProbe == IptvRouteProbeStatus.AVAILABLE))

internal fun requiresImmediatePlaybackRecovery(reason: String): Boolean = when (reason) {
    IptvPlaybackHealthPolicy.reasonCode(IptvDegradationReason.FirstFrameTimeout),
    IptvPlaybackHealthPolicy.reasonCode(IptvDegradationReason.LongRebuffer),
    "audio-underrun",
    "playlist-stuck",
    "live-ended",
    "ijk-playback-stalled",
    "video-output-stalled",
    "ijk-decode-stalled" -> true
    else -> false
}

internal fun shouldReloadCurrentCandidate(
    reason: String,
    alternateModeTried: Boolean = false,
): Boolean =
    !alternateModeTried && requiresImmediatePlaybackRecovery(reason) &&
        reason != "live-ended" && reason != "playlist-stuck" &&
        reason != IptvPlaybackHealthPolicy.reasonCode(IptvDegradationReason.FirstFrameTimeout)

internal fun canStartRouteRevisit(currentPass: Int, routeCount: Int): Boolean =
    routeCount > 1 && currentPass + 1 < MAX_ROUTE_ATTEMPT_PASSES

internal fun routeRevisitDelayMs(lastAttemptAt: Long?, now: Long): Long =
    (ROUTE_REVISIT_MIN_INTERVAL_MS - (now - (lastAttemptAt ?: 0L))).coerceAtLeast(0L)

internal class PlaybackRecoveryBudget {
    private val reloadedCandidates = mutableSetOf<String>()

    fun tryUseCandidateReload(healthKey: String): Boolean =
        healthKey.isNotBlank() && reloadedCandidates.add(healthKey)

    fun restoreCandidateReload(healthKey: String) {
        reloadedCandidates.remove(healthKey)
    }

    fun reset() {
        reloadedCandidates.clear()
    }
}

internal class SoftDegradationNoticeBudget {
    private val notifiedCandidates = mutableSetOf<String>()

    fun tryNotify(healthKey: String): Boolean =
        healthKey.isNotBlank() && notifiedCandidates.add(healthKey)

    fun restore(healthKey: String) {
        notifiedCandidates.remove(healthKey)
    }

    fun reset() {
        notifiedCandidates.clear()
    }
}

// A playback interruption always cancels both neighbours. Unknown buffer
// levels (including older decoders) and metered connections stay idle.
internal fun canWarmNeighbours(bufferMs: Long, metered: Boolean, playing: Boolean, buffering: Boolean) =
    playing && !buffering && !metered && bufferMs in 5_000L..120_000L

// The input is only an identifier submitted to the signed plan API. Never
// issue a speculative GET to it. Even for a legacy station the returned
// manifest must pass the trusted HTTPS checks in RelayStandby.opening.
internal fun eligibleRelayInput(url: String, knownRelay: Boolean): Boolean =
    AulamaSyncProtocol.isSafePlanUrl(url) &&
        (url.startsWith("https://") || (knownRelay && url.startsWith("http://")))

// Some entries are an HTTP redirect and its final URL. Keep both for
// manual selection, but after a live failure exhaust independent feeds first.
internal fun sharesLiveFeed(active: ChannelRoute, candidate: ChannelRoute): Boolean =
    active.url == candidate.url || (candidate.quality == active.quality &&
        (("主線" in active.label && "同上游" in candidate.label) ||
            ("同上游" in active.label && "主線" in candidate.label)))

internal fun independentStandbys(candidates: Sequence<ChannelRoute>): List<ChannelRoute> {
    val selected = mutableListOf<ChannelRoute>()
    for (candidate in candidates) {
        if (selected.none { sharesLiveFeed(it, candidate) }) selected += candidate
        if (selected.size == 2) break
    }
    return selected
}

// A selected region may change feed, never region, on an early stall signal.
// Leave the normal recovery deadline and manual source selection alone.
internal fun mayCheckRegionalBackup(
    preference: String, currentId: String?, automaticSource: Boolean, live: Boolean,
    started: Boolean, pass: Int, missingPlaylist: Boolean = false,
): Boolean = automaticSource && live && (started || missingPlaylist) && pass == 0 && currentId == preference &&
    (preference == "hk_relay" || preference == "jp_relay" || preference == "sg_relay")

// Only automatic tuning may use neighbour plans. A selected relay can
// reuse the specific live opening that won the recovery check.
internal fun canReuseLivePlan(preference: String, retrying: Boolean, verifiedOpening: Boolean) =
    when (preference) {
        "auto" -> true
        "hk_relay", "jp_relay", "sg_relay" -> retrying && verifiedOpening
        else -> false
    }

internal fun regionalBackupIndex(
    current: ChannelRoute, routes: List<ChannelRoute>, remaining: List<Int>, verifiedUrl: String?,
): Int? = remaining.firstOrNull { index ->
    val route = routes.getOrNull(index) ?: return@firstOrNull false
    route.url == verifiedUrl && !sharesLiveFeed(current, route)
}

internal fun recoveryOrder(
    routes: List<ChannelRoute>, current: Int, remaining: List<Int>, automaticLive: Boolean,
): List<Int> {
    val active = routes.getOrNull(current) ?: return remaining
    if (!automaticLive) return remaining
    return remaining.sortedBy { sharesLiveFeed(active, routes[it]) }
}

internal fun bypassStaleFeed(
    reason: String, automaticLive: Boolean, alreadyPlaying: Boolean, independentBackup: Boolean,
    previousRelayFailed: Boolean, verified: Boolean, missedManifestDeadline: Boolean = false,
): Boolean {
    if (!automaticLive || !independentBackup) return false
    // An unanswered manifest after the deadline is also a dead end on a
    // channel that had rendered a picture before this particular attempt.
    if (reason == "first-frame-timeout" && missedManifestDeadline) return true
    // A cold tune can also lose its upstream. A regional probe winning
    // early is not a timeout and must retain its place in the queue.
    if (!alreadyPlaying) return when (reason) {
        "first-frame-timeout", "source-error" -> verified
        else -> false
    }
    return when (reason) {
        "playlist-stuck" -> true
        "first-frame-timeout", "long-rebuffer", "source-error" -> verified || previousRelayFailed
        else -> false
    }
}

// Poll only the HLS windows that actually rendered a picture on this tune.
// Restrict the watch to two small playlists at a time, never media segments.
private data class InterruptedLive(
    val index: Int,
    var candidate: AulamaPlaybackCandidate,
    val owner: String?,
    val guard: LivePlaylistGuard,
    val reason: String,
    var notified: LiveEdge? = null,
    val restartProbe: LiveRestartProbe = LiveRestartProbe(),
)

private data class LiveReturn(
    val target: InterruptedLive,
    val end: LiveEdge,
    val handoff: AulamaAccountManager.PreparedPlan?,
    val restart: LiveRestart?,
)

internal fun prepareCompetingRelay(
    relay: Boolean, automatic: Boolean, terminal: Boolean,
): Boolean = relay && automatic && !terminal

// Only race the lightweight plan GET. A selected region should not silently
// fall through to direct because a single request missed the tune deadline.
internal fun shouldRaceLivePlan(
    preference: String, startDirect: Boolean, live: Boolean, hasRelayHistory: () -> Boolean,
): Boolean = live && !startDirect && when (preference) {
    "auto" -> hasRelayHistory()
    "hk_relay", "jp_relay", "sg_relay" -> true
    else -> false
}

// A new playlist proves recovery from a frozen manifest, but says nothing
// about a slow segment download. Let the backup finish before returning to
// a starved feed. Keep polling for either failure once backups are exhausted.
internal fun canPollInterruptedFeed(reason: String, terminal: Boolean): Boolean =
    terminal || reason == "playlist-stuck"

internal fun liveReturnDelayMs(round: Int): Long = when {
    round < 30 -> 1_000L
    round < 100 -> 2_000L
    else -> 5_000L
}

private data class VerifiedBackup(
    val region: AulamaPlaybackCandidate? = null,
    val source: AulamaAccountManager.PreparedPlan? = null,
)

// A decoder attempt can restart during the same programme. Keep the opening
// tied to what the viewer selected, not to the lifetime of an individual route.
internal class PlaybackOpening {
    private var selection: Triple<String, String, Long?>? = null
    var awaitingPicture by mutableStateOf(true)
        private set

    fun select(channel: Channel, programmeStart: Long?) {
        val next = Triple(channel.id, channel.name, programmeStart)
        if (selection != next) awaitingPicture = true
        selection = next
    }

    fun firstFrame() { awaitingPicture = false }
}

@Stable
class MainContentState(
    private val coroutineScope: CoroutineScope,
    private val videoPlayerState: VideoPlayerState,
    private val channelGroupListProvider: () -> ChannelGroupList = { ChannelGroupList() },
    private val settingsViewModel: SettingsViewModel,
    private val context: Context,
) : Loggable() {
    internal val opening = PlaybackOpening()
    private var _currentChannel by mutableStateOf(Channel())
    val currentChannel get() = _currentChannel

    private var _currentChannelUrlIdx by mutableIntStateOf(0)
    val currentChannelUrlIdx get() = _currentChannelUrlIdx
    val isManualRoute get() = routeSelection.manualRouteIndex == _currentChannelUrlIdx

    private var _currentPlaybackEpgProgramme by mutableStateOf<EpgProgramme?>(null)
    val currentPlaybackEpgProgramme get() = _currentPlaybackEpgProgramme

    private var routeAttemptOrder = emptyList<Int>()
    private var routeAttemptCursor = 0
    private val liveGuards = mutableMapOf<Int, LiveFeedGuards>()
    private val interruptedLive = mutableMapOf<Int, InterruptedLive>()
    private var liveReturnJob: Job? = null
    private var routeAttemptPass = 0
    private val firstPassDirectModes = mutableMapOf<Int, IptvPlaybackMode>()
    private val routeLastAttemptAt = mutableMapOf<Int, Long>()
    private var routeProbeResults = emptyList<IptvRouteProbeResult>()
    private var lastStartupProbeAt = 0L
    private var routeProbeJob: Job? = null
    private var routeProbeCompletedAt = 0L
    private val routeSelection = IptvRouteSessionPolicy()
    private var transportResolutionJob: Job? = null
    private var recoveryPlanJob: Job? = null
    private var recoveryPlan: AulamaAccountManager.PreparedPlan? = null
    private var neighbourJob: Job? = null
    private val neighbourPlans = mutableMapOf<ChannelRoute, AulamaAccountManager.PreparedPlan>()
    private var routeRevisitJob: Job? = null
    private var softRouteRescanJob: Job? = null
    private var transportAttempts by mutableStateOf(emptyList<AulamaPlaybackCandidate>())
    private var transportAttemptCursor by mutableIntStateOf(0)
    private var transportResolutionGeneration = 0L
    private var startedBeforeSignIn = false
    private var transportOwner: String? = null
    private var _playbackTransportPreferenceId by mutableStateOf(
        "auto"
    )
    val playbackTransportPreferenceId get() = if (AulamaAccount.manager.isSuperAdmin()) {
        _playbackTransportPreferenceId
    } else {
        AulamaPlaybackPolicy.DEFAULT_PREFERENCE_ID
    }
    val actualPlaybackTransportLabel get() = currentPlaybackCandidate()?.label ?: "正在連線"
    private var routeStartedAt = 0L
    /** 每個 attempt 固定網絡 scope；真實換網故障會重新排序而不懲罰舊網絡。 */
    private var activeNetworkScope = IptvNetworkScope.UNKNOWN
    private var routeFirstFrameAt = 0L
    private var creditedContinuousMs = 0L
    private var routeSuccessRecorded = false
    private var stableWatchLearningJob: Job? = null
    private var lastFailureHandledKey: String? = null
    private val recoveryBudget = PlaybackRecoveryBudget()
    private val softDegradationNoticeBudget = SoftDegradationNoticeBudget()
    private var recoveryGeneration = 0L
    private var networkHandoverRestartUsed = false
    private val supportsHdrOutput by lazy {
        IptvDisplayCapabilities.supportsHdrOutput(context)
    }
    private val hdrFallbackNotifiedChannels = mutableSetOf<String>()

    private var hideChannelInfoJob: Job? = null
    private var _isTempChannelScreenVisible by mutableStateOf(false)
    var isTempChannelScreenVisible
        get() = _isTempChannelScreenVisible
        set(value) {
            _isTempChannelScreenVisible = value
        }

    private var _isChannelScreenVisible by mutableStateOf(false)
    var isChannelScreenVisible
        get() = _isChannelScreenVisible
        set(value) {
            _isChannelScreenVisible = value
        }

    private var _isSettingsScreenVisible by mutableStateOf(false)
    var isSettingsScreenVisible
        get() = _isSettingsScreenVisible
        set(value) {
            _isSettingsScreenVisible = value
        }

    private var _isVideoPlayerControllerScreenVisible by mutableStateOf(false)
    var isVideoPlayerControllerScreenVisible
        get() = _isVideoPlayerControllerScreenVisible
        set(value) {
            _isVideoPlayerControllerScreenVisible = value
        }

    private var _isQuickOpScreenVisible by mutableStateOf(false)
    var isQuickOpScreenVisible
        get() = _isQuickOpScreenVisible
        set(value) {
            _isQuickOpScreenVisible = value
        }

    private var _isEpgScreenVisible by mutableStateOf(false)
    var isEpgScreenVisible
        get() = _isEpgScreenVisible
        set(value) {
            _isEpgScreenVisible = value
        }

    private var _isChannelUrlScreenVisible by mutableStateOf(false)
    var isChannelUrlScreenVisible
        get() = _isChannelUrlScreenVisible
        set(value) {
            _isChannelUrlScreenVisible = value
        }

    private var _isVideoPlayerDisplayModeScreenVisible by mutableStateOf(false)
    var isVideoPlayerDisplayModeScreenVisible
        get() = _isVideoPlayerDisplayModeScreenVisible
        set(value) {
            _isVideoPlayerDisplayModeScreenVisible = value
        }

    private var _isLiveCaptionModeScreenVisible by mutableStateOf(false)
    var isLiveCaptionModeScreenVisible
        get() = _isLiveCaptionModeScreenVisible
        set(value) {
            _isLiveCaptionModeScreenVisible = value
        }

    init {
        val channelGroupList = channelGroupListProvider()

        changeCurrentChannel(channelGroupList.channelList.getOrElse(settingsViewModel.iptvLastChannelIdx) {
            channelGroupList.channelList.firstOrNull() ?: Channel()
        })

        /* 新增：監聽 RESTART_PLAY 廣播，收到後重新 prepare 當前頻道 */
        coroutineScope.launch {
            suspendCancellableCoroutine<Unit> { cont ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context, intent: Intent) {
                        if (intent.action == "top.yogiczy.mytv.tv.RESTART_PLAY") {
                            finishCurrentWatchSession()
                            resetPlaybackRecoveryBudget()
                            prepareCurrentRoute()
                            startRoutePreflight()
                        }
                    }
                }
                val filter = IntentFilter("top.yogiczy.mytv.tv.RESTART_PLAY")
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                cont.invokeOnCancellation { context.unregisterReceiver(receiver) }
                // 永久掛起，直到作用域被取消
            }
        }

        videoPlayerState.onFirstFrame {
            opening.firstFrame()
            liveReturnJob?.cancel()
            liveReturnJob = null
            // Leave bandwidth to the live picture. A later failure can start a fresh check.
            routeProbeJob?.cancel()
            routeProbeJob = null
            val route = currentRouteOrNull() ?: return@onFirstFrame
            val healthKey = currentPlaybackHealthKey()
            val legacyHealthKey = currentPlaybackLegacyHealthKey()
            if (!routeSuccessRecorded) {
                val now = System.currentTimeMillis()
                routeSuccessRecorded = true
                routeFirstFrameAt = now
                IptvRouteHealthStore.markSuccess(
                    healthKey,
                    now - routeStartedAt,
                    playbackMode = videoPlayerState.playbackMode,
                    legacyKey = legacyHealthKey,
                )
                startStableWatchLearning(healthKey, legacyHealthKey)
                prepareNeighbourPlans()
            }
            if (currentPlaybackTransport() == AulamaPlaybackTransport.DIRECT) {
                settingsViewModel.iptvPlayableHostList += getUrlHost(route.url)
            }
            // A rapid left/right sequence may return to the same source before its old timer fires.
            hideChannelInfoJob?.cancel()
            hideChannelInfoJob = coroutineScope.launch {
                val name = _currentChannel.name
                val urlIdx = _currentChannelUrlIdx
                delay(Constants.UI_TEMP_CHANNEL_SCREEN_SHOW_DURATION)
                if (name == _currentChannel.name && urlIdx == _currentChannelUrlIdx) {
                    _isTempChannelScreenVisible = false
                    settingsViewModel.setIptvChannelUrlIdx(name, urlIdx)
                }
            }
        }

        // A stream that already decoded video but then ran dry for 12 s should
        // use a ready network alternative before reopening the very same URL.
        videoPlayerState.hasReadyStallBackup = {
            val next = remainingProbeViableRoutes(
                routeAttemptOrder, routeAttemptCursor, routeProbeResults,
            ).firstOrNull()
            !isManualRoute && _currentPlaybackEpgProgramme == null &&
                currentIptvNetworkScope(context) == activeNetworkScope &&
                (verifiedRegionalTarget() != null || hasAutomaticStallAlternative(
                    preference = playbackTransportPreferenceId,
                    nextTransportAllowed = nextAllowedTransport() != null,
                    nextSourceAllowed = next != null && relayPlanAllowed(),
                    probeAgeMs = System.currentTimeMillis() - lastStartupProbeAt,
                    nextProbe = routeProbeResults.firstOrNull { it.routeIndex == next }?.status,
                ))
        }

        // Once live delivery has actually failed, a regional preference still
        // allows the remaining transports of the same source. A stale direct
        // probe must not force another decoder timeout on an empty stream.
        videoPlayerState.hasLiveFallback = {
            _currentPlaybackEpgProgramme == null && activeNetworkScope == currentIptvNetworkScope(context) &&
                (nextAllowedTransport() != null || (!isManualRoute && recoveryIndices().isNotEmpty()))
        }
        videoPlayerState.canSwitchBlankRelay = { automaticLiveRecovery() || canCheckRegionalBackup() }
        videoPlayerState.cancelNeighbourWork = ::cancelNeighbours
        // During startup and recovery, use one of the two manifest checks
        // for an independent feed rather than racing only regional mirrors.
        videoPlayerState.confirmRelayStandby = standby@{ startup ->
            val generation = transportResolutionGeneration
            val cursor = transportAttemptCursor
            val attempts = transportAttempts
            val network = activeNetworkScope
            val preference = playbackTransportPreferenceId
            val regional = preference != "auto"
            if (regional && startup) {
                if (isManualRoute || currentPlaybackTransport() != AulamaPlaybackTransport.RELAY ||
                    preference != currentPlaybackCandidate()?.id
                ) return@standby false
                // Repeated gateway failures can leave no initial playlist at all.
                // Keep the normal 4K decoder grace once any manifest arrives.
                delay(IptvPlaybackHealthPolicy.longRebufferTimeoutMs)
            }
            fun valid() = generation == transportResolutionGeneration && cursor == transportAttemptCursor &&
                attempts === transportAttempts && !isManualRoute && _currentPlaybackEpgProgramme == null &&
                playbackTransportPreferenceId == preference && relayPlanAllowed() &&
                currentIptvNetworkScope(context) == network && videoPlayerState.isPlaybackForeground &&
                (!regional || (canCheckRegionalBackup() && (!startup || videoPlayerState.relayPlaylistOverdue)))
            if (!valid()) return@standby false
            val alternatives = if (regional) emptyList() else attempts.drop(cursor + 1)
            val nowNews = currentRouteOrNull()?.url == NOW_NEWS_ENTRY
            val sources = if ((regional || automaticLiveRecovery()) &&
                currentPlaybackTransport() == AulamaPlaybackTransport.RELAY &&
                network in listOf(IptvNetworkScope.WIFI, IptvNetworkScope.ETHERNET, IptvNetworkScope.VPN)
            ) recoverySources() else emptyList()
            if (regional && sources.isEmpty()) return@standby false
            val ready = if (sources.isEmpty()) {
                RelayStandby.firstReady(alternatives) { RelayStandby.progressing(it, startup, ::valid, nowNews) }
            } else {
                // Once another region has already failed, spend both bounded
                // checks on independent feeds. A frozen 200 is not a winner.
                val checks = mutableListOf<suspend () -> VerifiedBackup?>()
                if (alternatives.firstOrNull()?.transport == AulamaPlaybackTransport.RELAY &&
                    (!previousRelayFailed() || sources.size == 1)
                ) {
                    checks.add {
                        RelayStandby.firstReady(alternatives.take(1)) {
                            RelayStandby.progressing(it, startup, ::valid, nowNews)
                        }?.let { VerifiedBackup(region = it) }
                    }
                }
                // After 12 s with no manifest, use both slots on the selected
                // relay. An ordinary rebuffer still checks only one playlist.
                for (source in sources.take(if (regional && !startup) 1 else 2 - checks.size)) {
                    checks.add {
                        delay(1_100L)
                        if (!valid()) null else verifyRecoverySource(
                            source, ::valid, retryUnchanged = regional && startup,
                        )?.let { VerifiedBackup(source = it) }
                    }
                }
                val winner = RelayStandby.firstVerified(checks) ?: return@standby false
                if (!valid()) return@standby false
                if (winner.source != null && recoverySources().any { it.url == winner.source.url }) {
                    recoveryPlanJob?.cancel()
                    recoveryPlan = winner.source
                    return@standby true
                }
                winner.region
            } ?: return@standby false
            if (!valid()) return@standby false
            // Only reorder untried backups. The player still makes the final
            // decision after checking generation, buffering and video progress.
            if (attempts.getOrNull(cursor + 1) != ready) {
                transportAttempts = attempts.toMutableList().apply {
                    remove(ready)
                    add(cursor + 1, ready)
                }
            }
            true
        }

        videoPlayerState.onLiveSupply = supply@{ ratio ->
            if (_currentPlaybackEpgProgramme != null || activeNetworkScope == IptvNetworkScope.UNKNOWN ||
                !routeSuccessRecorded || activeNetworkScope != currentIptvNetworkScope(context)
            ) return@supply
            val candidate = currentPlaybackCandidate() ?: return@supply
            if (candidate.transport == AulamaPlaybackTransport.RELAY && !relayPlanAllowed()) return@supply
            IptvRouteHealthStore.markSupply(currentPlaybackHealthKey(), ratio)
            log.d("TVTune supplyPct=${(ratio * 100).toInt()}")
        }

        videoPlayerState.onRelayDrain = { action, bufferedMs ->
            clearRecoveryPlan()
            if (action == RelayDrainMonitor.Action.WARM) {
                cancelNeighbours()
                warmRecoveryPlan(bufferedMs)
            }
        }

        videoPlayerState.onPlaybackIssueObserved { reason ->
            val latestScope = currentIptvNetworkScope(context)
            if (latestScope != activeNetworkScope) {
                return@onPlaybackIssueObserved
            }
            IptvRouteHealthStore.markBufferingIssue(
                currentPlaybackHealthKey(),
                reason,
                playbackMode = videoPlayerState.playbackMode,
                legacyKey = currentPlaybackLegacyHealthKey(),
            )
        }

        videoPlayerState.onPlaybackDegraded { reason ->
            val failedRoute = currentRouteOrNull() ?: return@onPlaybackDegraded
            val handoverAction = handleNetworkHandoverFailure()
            if (handoverAction == NetworkHandoverAction.RESTARTED) return@onPlaybackDegraded
            val shouldRecordHealth = handoverAction != NetworkHandoverAction.SUPPRESS_HEALTH
            val failedHealthKey = currentPlaybackHealthKey()
            val failedLegacyHealthKey = currentPlaybackLegacyHealthKey()
            if (lastFailureHandledKey == failedHealthKey) return@onPlaybackDegraded
            val mustRecover = requiresImmediatePlaybackRecovery(reason)
            if (!mustRecover && !routeSelection.allowsSoftSwitch(_currentChannelUrlIdx)) {
                videoPlayerState.keepCurrentRoute()
                startStableWatchLearning(failedHealthKey, failedLegacyHealthKey)
                return@onPlaybackDegraded
            }
            if (!mustRecover && !softDegradationNoticeBudget.tryNotify(failedHealthKey)) {
                videoPlayerState.keepCurrentRoute()
                startStableWatchLearning(failedHealthKey, failedLegacyHealthKey)
                return@onPlaybackDegraded
            }
            lastFailureHandledKey = failedHealthKey
            if (routeSuccessRecorded && _currentPlaybackEpgProgramme == null &&
                (reason == "playlist-stuck" || reason == "long-rebuffer")
            ) {
                val feed = _currentChannel.routes.indexOfFirst { sharesLiveFeed(failedRoute, it) }
                val candidate = currentPlaybackCandidate()
                val guard = candidate?.let { liveGuards[feed]?.forTransport(it.id) }
                if (guard?.hasFailure == true && candidate != null) {
                    interruptedLive[feed] = InterruptedLive(_currentChannelUrlIdx, candidate, transportOwner, guard, reason)
                    // Do not let an earlier frozen feed preempt this handoff either.
                    if (canPollInterruptedFeed(reason, terminal = false)) watchLiveReturn()
                }
            }
            finishCurrentWatchSession()
            val useBackup = videoPlayerState.preferBackupForStall(reason)
            if (mustRecover) startRoutePreflight()
            val shouldReload = shouldReloadCurrentCandidate(
                reason, videoPlayerState.hasTriedAlternatePlaybackMode,
            )
            if (shouldReload && !useBackup && scheduleSameCandidateReload(failedHealthKey)) {
                Snackbar.show("播放停頓，原線重試中")
                return@onPlaybackDegraded
            }

            if (shouldRecordHealth) {
                IptvRouteHealthStore.markDegraded(
                    failedHealthKey,
                    reason,
                    playbackMode = videoPlayerState.playbackMode,
                    legacyKey = failedLegacyHealthKey,
                )
            }
            if (
                shouldRecordHealth &&
                currentPlaybackTransport() == AulamaPlaybackTransport.DIRECT
            ) {
                settingsViewModel.iptvPlayableHostList -= getUrlHost(failedRoute.url)
            }

            // When two regions stop advancing on one upstream, try another
            // source before exhausting every region on the same stale window.
            val changeSource = shouldRecordHealth && (reason == "long-rebuffer" || reason == "playlist-stuck") &&
                routeAttemptPass == 0 && !isManualRoute && _currentPlaybackEpgProgramme == null &&
                playbackTransportPreferenceId == "auto" && relayPlanAllowed() &&
                currentPlaybackTransport() == AulamaPlaybackTransport.RELAY &&
                IptvRouteHealthStore.relayPairStalled(
                    failedRoute.url, selectionTransportIds(), IptvRouteHealthStore.snapshot(),
                    activeNetworkScope, System.currentTimeMillis(),
                )
            val bypass = shouldBypassStaleFeed(reason, shouldRecordHealth)
            if (playNextRoute(forceSwitch = mustRecover, preferNewSource = bypass || changeSource || reason == "live-ended")) {
                val nextRoute = currentRouteOrNull()
                val target = nextRoute?.quality?.label ?: "後備"
                Snackbar.show("正在切換至 $target 線路")
                log.w("線路播放質素下降（$reason），自動切換")
            } else if (mustRecover) {
                showPlaybackExhausted(reason)
            } else if (scheduleSoftRouteRescan(failedHealthKey)) {
                lastFailureHandledKey = null
                videoPlayerState.keepCurrentRoute()
                startStableWatchLearning(failedHealthKey, failedLegacyHealthKey)
                Snackbar.show("正在檢查其他線路")
            } else {
                lastFailureHandledKey = null
                videoPlayerState.keepCurrentRoute()
                startStableWatchLearning(failedHealthKey, failedLegacyHealthKey)
                Snackbar.show("繼續使用目前線路")
                log.w("線路播放質素下降（$reason），保留目前線路")
            }
        }

        videoPlayerState.onError { error ->
            val failedRoute = currentRouteOrNull() ?: return@onError false
            val handoverAction = handleNetworkHandoverFailure()
            if (handoverAction == NetworkHandoverAction.RESTARTED) return@onError true
            val shouldRecordHealth = handoverAction != NetworkHandoverAction.SUPPRESS_HEALTH
            val failedHealthKey = currentPlaybackHealthKey()
            val failedLegacyHealthKey = currentPlaybackLegacyHealthKey()
            if (lastFailureHandledKey == failedHealthKey) return@onError true
            lastFailureHandledKey = failedHealthKey
            finishCurrentWatchSession()
            startRoutePreflight()

            if (shouldRecordHealth) {
                IptvRouteHealthStore.markFailure(
                    failedHealthKey,
                    legacyKey = failedLegacyHealthKey,
                )
            }
            if (
                shouldRecordHealth &&
                currentPlaybackTransport() == AulamaPlaybackTransport.DIRECT
            ) {
                settingsViewModel.iptvPlayableHostList -= getUrlHost(failedRoute.url)
            }

            if (_currentPlaybackEpgProgramme != null) {
                // 回放播放錯誤時先返回同一頻道直播，再按線路健康度回退。
                changeCurrentChannel(_currentChannel, _currentChannelUrlIdx, null, retrying = true)
                return@onError true
            }

            if (playNextRoute(forceSwitch = true,
                    preferNewSource = shouldBypassStaleFeed("source-error", shouldRecordHealth))) {
                true
            } else {
                showPlaybackExhausted(error)
                true
            }
        }

        videoPlayerState.onInterrupt {
            val handoverAction = handleNetworkHandoverFailure()
            if (handoverAction == NetworkHandoverAction.RESTARTED) return@onInterrupt
            val shouldRecordHealth = handoverAction != NetworkHandoverAction.SUPPRESS_HEALTH
            currentRouteOrNull()?.let { route ->
                val failedHealthKey = currentPlaybackHealthKey()
                val failedLegacyHealthKey = currentPlaybackLegacyHealthKey()
                if (lastFailureHandledKey == failedHealthKey) return@onInterrupt
                lastFailureHandledKey = failedHealthKey
                finishCurrentWatchSession()
                startRoutePreflight()
                if (scheduleSameCandidateReload(failedHealthKey)) return@onInterrupt

                if (shouldRecordHealth) {
                    IptvRouteHealthStore.markFailure(
                        failedHealthKey,
                        legacyKey = failedLegacyHealthKey,
                    )
                }
                if (
                    shouldRecordHealth &&
                    currentPlaybackTransport() == AulamaPlaybackTransport.DIRECT
                ) {
                    settingsViewModel.iptvPlayableHostList -= getUrlHost(route.url)
                }
            }
            if (!playNextRoute(forceSwitch = true)) showPlaybackExhausted("playback-interrupted")
        }
    }

    private fun getPrevFavoriteChannel(): Channel? {
        if (!settingsViewModel.iptvChannelFavoriteListVisible) return null

        val channelGroupList = channelGroupListProvider()

        val favoriteChannelNameList = settingsViewModel.iptvChannelFavoriteList
        val favoriteChannelList =
            channelGroupList.channelList.filter { it.name in favoriteChannelNameList }

        return if (_currentChannel in favoriteChannelList && _currentChannel != favoriteChannelList.first()) {
            val currentIdx = favoriteChannelList.indexOf(_currentChannel)
            favoriteChannelList[currentIdx - 1]
        } else if (settingsViewModel.iptvChannelFavoriteChangeBoundaryJumpOut) {
            settingsViewModel.iptvChannelFavoriteListVisible = false
            channelGroupList.channelList.lastOrNull()
        } else {
            favoriteChannelList.lastOrNull()
        }

    }

    private fun getNextFavoriteChannel(): Channel? {
        if (!settingsViewModel.iptvChannelFavoriteListVisible) return null

        val channelGroupList = channelGroupListProvider()

        val favoriteChannelNameList = settingsViewModel.iptvChannelFavoriteList
        val favoriteChannelList =
            channelGroupList.channelList.filter { it.name in favoriteChannelNameList }

        return if (_currentChannel in favoriteChannelList && _currentChannel != favoriteChannelList.last()) {
            val currentIdx = favoriteChannelList.indexOf(_currentChannel)
            favoriteChannelList[currentIdx + 1]
        } else if (settingsViewModel.iptvChannelFavoriteChangeBoundaryJumpOut) {
            settingsViewModel.iptvChannelFavoriteListVisible = false
            channelGroupList.channelList.firstOrNull()
        } else {
            favoriteChannelList.firstOrNull()
        }
    }

    private fun getPrevChannel(): Channel {
        return getPrevFavoriteChannel() ?: run {
            val channelGroupList = channelGroupListProvider()
            val currentIdx = channelGroupList.channelIdx(_currentChannel)
            return channelGroupList.channelList.getOrElse(currentIdx - 1) {
                channelGroupList.channelList.lastOrNull() ?: Channel()
            }
        }
    }

    private fun getNextChannel(): Channel {
        return getNextFavoriteChannel() ?: run {
            val channelGroupList = channelGroupListProvider()
            val currentIdx = channelGroupList.channelIdx(_currentChannel)
            return channelGroupList.channelList.getOrElse(currentIdx + 1) {
                channelGroupList.channelList.firstOrNull() ?: Channel()
            }
        }
    }

    private fun getUrlIdx(urlList: List<String>, urlIdx: Int? = null): Int {
        if (urlList.isEmpty()) return 0
        val idx = if (urlIdx == null) settingsViewModel.getIptvChannelUrlIdx(_currentChannel.name)
//            urlList.indexOfFirst {
//            settingsViewModel.iptvPlayableHostList.contains(getUrlHost(it))
//        }
        else (urlIdx + urlList.size) % urlList.size

        return max(0, min(idx, urlList.size - 1))
    }

    private fun currentRouteOrNull(): ChannelRoute? =
        _currentChannel.routes.getOrNull(_currentChannelUrlIdx)

    private fun currentPlaybackTransport(): AulamaPlaybackTransport =
        transportAttempts.getOrNull(transportAttemptCursor)?.transport
            ?: AulamaPlaybackTransport.DIRECT

    private fun currentPlaybackCandidate(): AulamaPlaybackCandidate? =
        transportAttempts.getOrNull(transportAttemptCursor)

    private fun currentPlaybackHealthKey(): String = IptvRouteHealthStore.scopedCandidateKey(
        routeUrl = currentRouteOrNull()?.url.orEmpty(),
        transportId = currentPlaybackCandidate()?.id.orEmpty(),
        networkScope = activeNetworkScope,
    )

    private fun currentPlaybackLegacyHealthKey(): String = IptvRouteHealthStore.candidateKey(
        routeUrl = currentRouteOrNull()?.url.orEmpty(),
        transportId = currentPlaybackCandidate()?.id.orEmpty(),
    )

    /**
     * Android 換 default network 時會終止舊 socket。第一次相關故障只按新網絡重新排序，
     * 不會把 handover 當成舊線路本身失敗。穩播 60 秒前只特別重啟一次；其後網絡
     * 再抖動只略過錯誤樣本，仍沿用原有有界恢復，避免繞過 terminal 狀態。
     */
    private fun handleNetworkHandoverFailure(): NetworkHandoverAction {
        val latestScope = currentIptvNetworkScope(context)
        if (latestScope == activeNetworkScope) return NetworkHandoverAction.NONE
        if (
            activeNetworkScope == IptvNetworkScope.UNKNOWN ||
            latestScope == IptvNetworkScope.UNKNOWN
        ) {
            // Offline/indeterminate state still follows normal bounded recovery, but it is not
            // evidence that the route itself is bad.
            return NetworkHandoverAction.SUPPRESS_HEALTH
        }
        if (!isIptvNetworkHandover(activeNetworkScope, latestScope)) {
            return NetworkHandoverAction.NONE
        }
        if (networkHandoverRestartUsed) return NetworkHandoverAction.SUPPRESS_HEALTH

        val previousScope = activeNetworkScope
        networkHandoverRestartUsed = true
        finishCurrentWatchSession()
        // Relay resolution can take several seconds. Invalidate the old physical player now so
        // its queued native callbacks cannot race a new transport attempt during that window.
        videoPlayerState.stop()
        resetPlaybackRecoveryBudget(resetNetworkHandoverGuard = false)
        routeSelection.beginSession(routeSelection.manualRouteIndex)
        routeAttemptOrder = buildRouteAttemptOrder(_currentChannel, routeSelection.manualRouteIndex)
        routeAttemptCursor = 0
        _currentChannelUrlIdx = routeAttemptOrder.firstOrNull()
            ?: return NetworkHandoverAction.SUPPRESS_HEALTH
        Snackbar.show("網絡已切換，正在重新選擇線路")
        log.i("網絡由 $previousScope 切換至 $latestScope，重新排序播放候選")
        prepareCurrentRoute(retrying = true)
        startRoutePreflight()
        return NetworkHandoverAction.RESTARTED
    }

    private fun scheduleSameCandidateReload(healthKey: String): Boolean {
        // A 4K attempt already gets one complete Media3 -> IJK pass inside
        // VideoPlayerState. Repeating the same candidate would delay the other 4K
        // backups and contradict the manual fallback order.
        if (currentRouteOrNull()?.quality == ChannelQuality.UHD_4K ||
            videoPlayerState.hasTriedAlternatePlaybackMode
        ) return false

        if (!recoveryBudget.tryUseCandidateReload(healthKey)) return false

        val expectedChannel = _currentChannel
        val routeUrl = currentRouteOrNull()?.url ?: return false
        val attemptCursor = transportAttemptCursor
        val expectedRecoveryGeneration = recoveryGeneration
        videoPlayerState.showRetryNotice("播放有波動，原線重試中")
        coroutineScope.launch {
            delay(SAME_CANDIDATE_RELOAD_DELAY_MS)
            if (!awaitPlaybackForeground(expectedRecoveryGeneration, expectedChannel)) return@launch
            val baseRoute = currentRouteOrNull() ?: return@launch
            val stillCurrentAttempt =
                baseRoute.url == routeUrl &&
                transportAttemptCursor == attemptCursor &&
                currentPlaybackHealthKey() == healthKey
            if (!stillCurrentAttempt) {
                if (recoveryGeneration == expectedRecoveryGeneration) {
                    recoveryBudget.restoreCandidateReload(healthKey)
                }
                return@launch
            }

            lastFailureHandledKey = null
            prepareTransportAttempt(
                baseRoute = baseRoute,
                directRoute = withPlaybackProgramme(baseRoute),
                retrying = true,
            )
        }
        return true
    }

    private fun startStableWatchLearning(healthKey: String, legacyHealthKey: String) {
        stableWatchLearningJob?.cancel()
        stableWatchLearningJob = coroutineScope.launch {
            creditedContinuousMs = 0L
            while (currentPlaybackHealthKey() == healthKey) {
                delay(STABLE_WATCH_POLL_MS)
                if (currentPlaybackHealthKey() != healthKey ||
                    currentIptvNetworkScope(context) != activeNetworkScope
                ) return@launch
                val continuousHealthyMs = videoPlayerState.continuousHealthyPlaybackMs()
                if (continuousHealthyMs < creditedContinuousMs) creditedContinuousMs = 0L
                if (continuousHealthyMs >= creditedContinuousMs + STABLE_WATCH_SAMPLE_MS) {
                    IptvRouteHealthStore.markStableWatch(
                        healthKey,
                        STABLE_WATCH_SAMPLE_MS,
                        playbackMode = videoPlayerState.playbackMode,
                        continuousHealthyMs = continuousHealthyMs,
                        legacyKey = legacyHealthKey,
                    )
                    creditedContinuousMs += STABLE_WATCH_SAMPLE_MS
                    networkHandoverRestartUsed = false
                    recoveryBudget.restoreCandidateReload(healthKey)
                    softDegradationNoticeBudget.restore(healthKey)
                }
            }
        }
    }

    private fun finishCurrentWatchSession(quickExit: Boolean = false) {
        stableWatchLearningJob?.cancel()
        stableWatchLearningJob = null
        val route = currentRouteOrNull()
        if (route != null && routeFirstFrameAt > 0L && activeNetworkScope == currentIptvNetworkScope(context)) {
            val healthKey = currentPlaybackHealthKey()
            val legacyHealthKey = currentPlaybackLegacyHealthKey()
            val watchedMs = (System.currentTimeMillis() - routeFirstFrameAt).coerceAtLeast(0L)
            val continuousMs = videoPlayerState.continuousHealthyPlaybackMs()
            val uncreditedMs = remainingStableWatchMs(continuousMs, creditedContinuousMs)
            if (uncreditedMs > 0L) {
                IptvRouteHealthStore.markStableWatch(
                    healthKey,
                    uncreditedMs,
                    playbackMode = videoPlayerState.playbackMode,
                    continuousHealthyMs = continuousMs,
                    legacyKey = legacyHealthKey,
                )
            }
            if (quickExit && watchedMs in 1 until QUICK_ROUTE_EXIT_MS) {
                IptvRouteHealthStore.markQuickExit(healthKey, legacyKey = legacyHealthKey)
            }
        }
        routeFirstFrameAt = 0L
        creditedContinuousMs = 0L
        routeSuccessRecorded = false
    }

    private fun mayProbeDirect() = AulamaPlaybackPolicy.mayProbeDirect(
        _playbackTransportPreferenceId,
        AulamaAccount.manager.isSuperAdmin(),
    )

    private fun resetPlaybackRecoveryBudget(resetNetworkHandoverGuard: Boolean = true) {
        recoveryGeneration += 1
        transportResolutionGeneration += 1
        transportResolutionJob?.cancel()
        transportResolutionJob = null
        routeProbeCompletedAt = 0L
        lastStartupProbeAt = 0L
        recoveryBudget.reset()
        liveReturnJob?.cancel()
        liveReturnJob = null
        interruptedLive.clear()
        liveGuards.clear()
        softDegradationNoticeBudget.reset()
        lastFailureHandledKey = null
        routeProbeJob?.cancel()
        routeProbeJob = null
        routeRevisitJob?.cancel()
        routeRevisitJob = null
        softRouteRescanJob?.cancel()
        softRouteRescanJob = null
        routeProbeResults = emptyList()
        routeAttemptPass = 0
        routeLastAttemptAt.clear()
        firstPassDirectModes.clear()
        if (resetNetworkHandoverGuard) networkHandoverRestartUsed = false
    }

    /**
     * 只測尚未播放嘅候選；同一 session 短時間重用結果，避免背景測線搶走直播連線。
     * Probe 唔可推翻手動選擇，亦唔會把 HTTP 成功當成實際穩播。
     */
    private fun startRoutePreflight() {
        if (_currentPlaybackEpgProgramme != null || _currentChannel.routes.size <= 1) return
        if (routeSuccessRecorded) return
        // A direct probe cannot determine whether an authorized relay can play a source.
        if (playbackTransportPreferenceId != AulamaPlaybackPolicy.DEFAULT_PREFERENCE_ID || isManualRoute) return
        if (_currentChannel.routes.all { ChannelUtil.isHybridWebViewUrl(it.url) }) return
        if (softRouteRescanJob?.isActive == true) return
        if (routeProbeJob?.isActive == true) return
        if (routeProbeCompletedAt > 0L &&
            System.currentTimeMillis() - routeProbeCompletedAt < 20_000L
        ) return

        val expectedGeneration = recoveryGeneration
        val expectedPass = routeAttemptPass
        val expectedChannel = _currentChannel
        val expectedScope = currentIptvNetworkScope(context)
        routeProbeJob = coroutineScope.launch {
            delay(AulamaPlaybackPolicy.STARTUP_PROBE_DELAY_MS)
            if (expectedGeneration != recoveryGeneration ||
                !videoPlayerState.isPlaybackForeground
            ) return@launch
            fun sessionIsCurrent() = expectedGeneration == recoveryGeneration &&
                expectedPass == routeAttemptPass && expectedChannel == _currentChannel &&
                expectedScope == currentIptvNetworkScope(context) && videoPlayerState.isPlaybackForeground &&
                !routeSuccessRecorded && !isManualRoute &&
                playbackTransportPreferenceId == AulamaPlaybackPolicy.DEFAULT_PREFERENCE_ID &&
                currentPlaybackCandidate()?.transport == AulamaPlaybackTransport.DIRECT

            if (!sessionIsCurrent()) return@launch
            val limit = AulamaPlaybackPolicy.startupProbeLimit(
                playbackTransportPreferenceId, routeSuccessRecorded, System.currentTimeMillis() - routeStartedAt,
            )
            val backups = routeAttemptOrder.drop(routeAttemptCursor + 1)
                .filterNot { ChannelUtil.isHybridWebViewUrl(expectedChannel.routes[it].url) }
                .take(limit)
            if (backups.isEmpty()) return@launch
            val scores by lazy { routeLearnedScores() }
            val priority = IptvRoutePriorityStore.priorities(expectedChannel.name)
            val results = mutableListOf<IptvRouteProbeResult>()
            IptvRouteProbe.probeAll(
                routes = expectedChannel.routes,
                excludedUrls = setOfNotNull(currentRouteOrNull()?.url),
                indices = backups,
                stillNeeded = { index ->
                    sessionIsCurrent() && routeAttemptOrder.indexOf(index) > routeAttemptCursor &&
                        expectedChannel.routes[index].url != currentRouteOrNull()?.url
                },
                onResult = { result ->
                    results.add(result)
                    lastStartupProbeAt = System.currentTimeMillis()
                    // For direct-only guests a failed probe demotes a backup but never removes it.
                    routeProbeResults = if (mayProbeDirect()) results.toList()
                    else results.filter { it.status == IptvRouteProbeStatus.AVAILABLE }
                    routeAttemptOrder = reorderUnattemptedRoutesByProbe(
                        routes = expectedChannel.routes,
                        attemptOrder = routeAttemptOrder,
                        currentCursor = routeAttemptCursor,
                        results = results,
                        learnedScores = scores,
                        supports4k = supportsHdrOutput,
                        priorityUrls = priority,
                        manualRouteIndex = routeSelection.manualRouteIndex,
                    )
                },
            )
            if (sessionIsCurrent()) routeProbeCompletedAt = System.currentTimeMillis()
        }
    }

    /** 所有後備用盡後只回頭重試一輪，避免停喺尾線亦避免無限循環。 */
    private fun scheduleRouteRevisit(): Boolean {
        if (!canStartRouteRevisit(routeAttemptPass, _currentChannel.routes.size)) return false
        if (routeRevisitJob?.isActive == true) return true

        val expectedGeneration = recoveryGeneration
        val expectedChannel = _currentChannel
        val baseOrder = buildRouteAttemptOrder(expectedChannel, requestedIndex = null)
        if (baseOrder.isEmpty()) return false

        routeAttemptPass += 1
        softRouteRescanJob?.cancel()
        softRouteRescanJob = null
        routeProbeJob?.cancel()
        routeProbeJob = null
        routeProbeResults = emptyList()
        videoPlayerState.stop()
        videoPlayerState.showRetryNotice("後備線路有波動，重新檢測高清線路")
        routeRevisitJob = coroutineScope.launch {
            val freshResults = if (
                _currentPlaybackEpgProgramme == null &&
                mayProbeDirect()
            ) {
                IptvRouteProbe.probeAll(expectedChannel.routes)
            } else {
                emptyList()
            }
            if (
                expectedGeneration != recoveryGeneration ||
                expectedChannel != _currentChannel
            ) {
                return@launch
            }
            if (!awaitPlaybackForeground(expectedGeneration, expectedChannel)) return@launch
            routeProbeResults = freshResults
            val revisitOrder = if (freshResults.isEmpty()) baseOrder else orderRoutesByProbe(
                routes = expectedChannel.routes,
                attemptOrder = baseOrder,
                results = freshResults,
                learnedScores = routeLearnedScores(),
                supports4k = supportsHdrOutput,
                priorityUrls = IptvRoutePriorityStore.priorities(_currentChannel.name),
            )
            val firstIndex = revisitOrder.firstOrNull() ?: return@launch
            val finalWaitMs = routeRevisitDelayMs(
                lastAttemptAt = routeLastAttemptAt[firstIndex],
                now = System.currentTimeMillis(),
            )
            if (finalWaitMs > 0L) delay(finalWaitMs)
            if (
                expectedGeneration != recoveryGeneration ||
                expectedChannel != _currentChannel
            ) {
                return@launch
            }
            if (!awaitPlaybackForeground(expectedGeneration, expectedChannel)) return@launch
            routeAttemptOrder = revisitOrder
            routeAttemptCursor = 0
            _currentChannelUrlIdx = firstIndex
            log.i("所有後備已用盡，開始第${routeAttemptPass + 1}輪有界線路重試")
            prepareCurrentRoute(retrying = true)
        }
        return true
    }

    /** App 暫時入背景時保留有界重試，返前景後先建立新播放器 attempt。 */
    private suspend fun awaitPlaybackForeground(
        expectedGeneration: Long,
        expectedChannel: Channel,
    ): Boolean {
        while (!videoPlayerState.isPlaybackForeground) {
            if (
                expectedGeneration != recoveryGeneration ||
                expectedChannel != _currentChannel
            ) {
                return false
            }
            delay(250L)
        }
        return expectedGeneration == recoveryGeneration && expectedChannel == _currentChannel
    }

    /**
     * 尾線仍有軟卡頓時，保持目前畫面播放並重新輕量測試前面線路；
     * 只回升至可用嘅高清線，或同畫質而健康分明顯更好嘅線，整個 session 最多一次。
     */
    private fun scheduleSoftRouteRescan(expectedHealthKey: String): Boolean {
        if (!canStartRouteRevisit(routeAttemptPass, _currentChannel.routes.size)) return false
        if (!routeSelection.allowsSoftSwitch(_currentChannelUrlIdx)) return false
        if (_currentPlaybackEpgProgramme != null) return false
        if (!mayProbeDirect()) return false
        if (_currentChannel.routes.all { ChannelUtil.isHybridWebViewUrl(it.url) }) return false
        if (softRouteRescanJob?.isActive == true) return true

        val expectedGeneration = recoveryGeneration
        val expectedChannel = _currentChannel
        val expectedRouteIndex = _currentChannelUrlIdx
        val baseOrder = buildRouteAttemptOrder(expectedChannel, requestedIndex = null)
        routeProbeJob?.cancel()
        routeProbeJob = null
        softRouteRescanJob = coroutineScope.launch {
            val freshResults = IptvRouteProbe.probeAll(
                expectedChannel.routes,
                excludedUrls = setOfNotNull(currentRouteOrNull()?.url),
            )
            if (
                expectedGeneration != recoveryGeneration ||
                expectedChannel != _currentChannel ||
                expectedRouteIndex != _currentChannelUrlIdx ||
                currentPlaybackHealthKey() != expectedHealthKey ||
                !routeSelection.allowsSoftSwitch(_currentChannelUrlIdx) ||
                !videoPlayerState.isPlaybackForeground
            ) {
                return@launch
            }

            routeProbeResults = freshResults
            val learnedScores = routeLearnedScores()
            val targetIndex = selectSoftRevisitRoute(
                routes = expectedChannel.routes,
                currentRouteIndex = expectedRouteIndex,
                results = freshResults,
                learnedScores = learnedScores,
                supports4k = supportsHdrOutput,
            ) ?: return@launch

            val waitMs = routeRevisitDelayMs(
                lastAttemptAt = routeLastAttemptAt[targetIndex],
                now = System.currentTimeMillis(),
            )
            if (waitMs > 0L) delay(waitMs)
            if (
                expectedGeneration != recoveryGeneration ||
                expectedChannel != _currentChannel ||
                expectedRouteIndex != _currentChannelUrlIdx ||
                currentPlaybackHealthKey() != expectedHealthKey ||
                !routeSelection.allowsSoftSwitch(_currentChannelUrlIdx) ||
                !videoPlayerState.isPlaybackForeground
            ) {
                return@launch
            }

            routeAttemptPass += 1
            val revisitOrder = orderRoutesByProbe(
                routes = expectedChannel.routes,
                attemptOrder = baseOrder,
                results = freshResults,
                learnedScores = learnedScores,
                supports4k = supportsHdrOutput,
                priorityUrls = IptvRoutePriorityStore.priorities(_currentChannel.name),
            )
            routeAttemptOrder = listOf(targetIndex) + revisitOrder.filterNot { it == targetIndex }
            routeAttemptCursor = 0
            _currentChannelUrlIdx = targetIndex
            finishCurrentWatchSession()
            Snackbar.show("前面高清線路已恢復，自動切換返高清播放")
            log.i("尾線播放有波動，回訪已恢復高清線路：index=$targetIndex")
            prepareCurrentRoute(retrying = true)
        }
        return true
    }

    private fun selectionTransportIds(): List<String> = AulamaPlaybackPolicy.allowedTransportIds(
        playbackTransportPreferenceId,
        AulamaAccount.manager.isSuperAdmin(),
    )

    private fun routeLearnedScores(): Map<Int, Double> = IptvRouteHealthStore.learnedScores(
        routes = _currentChannel.routes,
        now = System.currentTimeMillis(),
        supports4k = supportsHdrOutput,
        transportIds = selectionTransportIds(),
        networkScope = currentIptvNetworkScope(context),
    )

    private fun showPlaybackExhausted(reason: String) {
        val route = currentRouteOrNull()
        log.w("所有播放候選已用盡（$reason）：host=${getUrlHost(route?.url.orEmpty())}")
        videoPlayerState.showTerminalError(
            message = "所有可用線路暫時無法播放，請重新嘗試或切換頻道",
            onRetry = ::retryPlaybackSession,
        )
        if (interruptedLive.isNotEmpty() && _currentPlaybackEpgProgramme == null &&
            liveReturnJob?.isActive != true
        ) watchLiveReturn()
    }

    private fun watchLiveReturn() {
        liveReturnJob?.cancel()
        val generation = recoveryGeneration
        val channel = _currentChannel
        val feeds = interruptedLive.values.toList().asReversed()
        fun valid() = generation == recoveryGeneration && channel == _currentChannel &&
            videoPlayerState.canResumeLive && !routeSuccessRecorded && _currentPlaybackEpgProgramme == null
        fun allowed(target: InterruptedLive) = target.candidate.transport == AulamaPlaybackTransport.DIRECT ||
            (target.owner != null && target.owner == AulamaAccount.manager.accountOwnerId() &&
                AulamaAccount.manager.isSuperAdmin() && target.candidate.id in selectionTransportIds())
        suspend fun awaitFresh(lane: List<InterruptedLive>, phaseMs: Long): LiveReturn? {
            var round = 0
            // The two lanes have independent clocks. One slow upstream or
            // authorization renewal cannot delay polling the other one.
            delay(phaseMs)
            val nowProbes = mutableMapOf<String, NowNewsRelayProbe>()
            while (true) {
                delay(liveReturnDelayMs(round))
                if (!awaitPlaybackForeground(generation, channel) || !valid()) return null
                val target = lane[round % lane.size]
                round++
                if (!canPollInterruptedFeed(target.reason, videoPlayerState.hasTerminalRetry) || !allowed(target)) continue
                val route = channel.routes[target.index]
                val edge = if (target.candidate.transport == AulamaPlaybackTransport.RELAY) {
                    val probe = if (route.url == NOW_NEWS_ENTRY) {
                        nowProbes.getOrPut(target.candidate.id) { NowNewsRelayProbe(target.candidate.id) }
                    } else null
                    val window = RelayStandby.readWindow(target.candidate, probe)
                    if (probe == null && window == null && round % 6 == 0 && valid() && allowed(target)) {
                        // A signed URL may expire during a long outage.
                        val refreshed = withTimeoutOrNull(RELAY_RESOLUTION_TIMEOUT_MS) {
                            AulamaAccount.manager.playbackCandidates(route.url, route.referrer, route.userAgent)
                        }?.firstOrNull { it.id == target.candidate.id && it.transport == AulamaPlaybackTransport.RELAY }
                        if (refreshed != null && valid() && allowed(target)) target.candidate = refreshed
                    }
                    window?.let { LiveEdge(it.sequence + it.segments, null) }
                } else {
                    IptvRouteProbe.liveEdgeFor(route)
                }
                if (!valid() || !allowed(target)) continue
                val restart = if (videoPlayerState.hasTerminalRetry && target.notified == null) {
                    target.restartProbe.observe(target.guard.resumeAfter, edge, android.os.SystemClock.elapsedRealtime())
                } else null
                if (edge != null && (target.guard.ready(edge, target.notified) || restart != null)) {
                    // Keep the backup decoding while renewing the recovered relay.
                    // Its first frame cancels this watcher, including the plan GET.
                    val competing = prepareCompetingRelay(
                        target.candidate.transport == AulamaPlaybackTransport.RELAY,
                        !isManualRoute && playbackTransportPreferenceId == "auto",
                        videoPlayerState.hasTerminalRetry,
                    )
                    val handoff = if (competing) {
                        val plan = withTimeoutOrNull(RELAY_RESOLUTION_TIMEOUT_MS) {
                            AulamaAccount.manager.prepareRelayPlan(route.url, route.referrer, route.userAgent)
                        }
                        if (!valid() || !allowed(target) || activeNetworkScope != currentIptvNetworkScope(context)) return null
                        if (plan == null || plan.candidates.none {
                                it.id == target.candidate.id && it.transport == AulamaPlaybackTransport.RELAY
                            }
                        ) {
                            // Do not tear down the other player for a missing relay.
                            // The normal token refresh path remains available at exhaustion.
                            delay(1_000L)
                            continue
                        }
                        plan
                    } else null
                    return LiveReturn(target, edge, handoff, restart)
                }
            }
        }
        liveReturnJob = coroutineScope.launch {
            // Give a ready backup the first opportunity. If a replacement
            // hangs, don't wait for the whole route/decoder pass to finish.
            val lanes = feeds.filter(::allowed).withIndex().groupBy({ it.index % 2 }, { it.value })
            val (target, end, handoff, restart) = RelayStandby.firstVerified(lanes.map { (index, lane) ->
                suspend { awaitFresh(lane, index * 150L) }
            }) ?: return@launch
            if (!valid() || !allowed(target)) return@launch
            if (restart != null) {
                if (!videoPlayerState.hasTerminalRetry) return@launch
                target.guard.armRestart(restart)
            }
            target.notified = end
            recoveryGeneration++
            routeRevisitJob?.cancel()
            softRouteRescanJob?.cancel()
            // Keep the failed edge through prepare. A stale CDN response
            // between this check and the first real GET must still fail.
            routeAttemptPass = 0
            routeProbeResults = emptyList()
            routeAttemptOrder = listOf(target.index) +
                buildRouteAttemptOrder(channel, null).filterNot { it == target.index }
            routeAttemptCursor = 0
            _currentChannelUrlIdx = target.index
            log.d("TVTune new live segment, resuming")
            prepareCurrentRoute(retrying = true, handoff = handoff, resumeTransport = target.candidate.id)
        }
    }

    private fun retryPlaybackSession() {
        resetPlaybackRecoveryBudget()
        routeSelection.beginSession(requestedIndex = null)
        finishCurrentWatchSession()
        routeAttemptOrder = buildRouteAttemptOrder(_currentChannel, requestedIndex = null)
        routeAttemptCursor = 0
        _currentChannelUrlIdx = routeAttemptOrder.firstOrNull() ?: return
        prepareCurrentRoute(retrying = true)
        startRoutePreflight()
    }

    private fun buildRouteAttemptOrder(
        channel: Channel,
        requestedIndex: Int?,
        health: Map<String, IptvRouteHealth> = IptvRouteHealthStore.snapshot(),
    ): List<Int> {
        if (channel.routes.isEmpty()) return emptyList()
        val requested = requestedIndex?.let { getUrlIdx(channel.urlList, it) }
        val scope = currentIptvNetworkScope(context)
        val transportIds = selectionTransportIds()
        val now = System.currentTimeMillis()
        val ranked = IptvRouteHealthStore.rankedIndices(
            routes = channel.routes,
            health = health,
            now = now,
            supports4k = supportsHdrOutput,
            transportIds = transportIds,
            networkScope = scope,
        )
        val automaticOrder = orderRoutesForDisplay(
            routes = channel.routes,
            rankedIndices = ranked,
            requestedIndex = null,
            supportsHdrOutput = supportsHdrOutput,
        )

        val mergedOrder = mergeRouteAttemptOrder(
            routes = channel.routes,
            priorityUrls = IptvRoutePriorityStore.priorities(channel.name),
            automaticIndices = automaticOrder,
            requestedIndex = requested,
        )
        val liveOrder = IptvRouteHealthStore.recoveredLiveOrder(
            channel.routes, mergedOrder,
            requested == null && _currentPlaybackEpgProgramme == null && routeAttemptPass == 0 &&
                playbackTransportPreferenceId == "auto" && AulamaAccount.manager.isSuperAdmin(),
            transportIds, health, scope, now,
        )
        return keepManualFourKFallbacksTogether(
            routes = channel.routes,
            attemptOrder = liveOrder,
            requestedIndex = requested,
        )
    }

    private fun notifyHdrRouteDecision(channel: Channel, requestedIndex: Int?) {
        if (supportsHdrOutput) return

        val manuallyRequested4k = requestedIndex != null &&
            channel.routes.getOrNull(getUrlIdx(channel.urlList, requestedIndex))
                ?.quality == ChannelQuality.UHD_4K
        val manuallyPrioritized4k = requestedIndex == null &&
            IptvRoutePriorityStore.priorities(channel.name)
                .firstNotNullOfOrNull { url -> channel.routes.firstOrNull { it.url == url } }
                ?.quality == ChannelQuality.UHD_4K
        if (manuallyRequested4k || manuallyPrioritized4k) {
            Snackbar.show("呢部電視未支援 HDR，4K 顏色可能偏淡")
            return
        }

        val selectedRoute = currentRouteOrNull() ?: return
        if (
            requestedIndex == null &&
            selectedRoute.quality != ChannelQuality.UHD_4K &&
            channel.routes.any { it.quality == ChannelQuality.UHD_4K } &&
            hdrFallbackNotifiedChannels.add(channel.name)
        ) {
            Snackbar.show(
                "呢部電視未支援 HDR，已自動選用${selectedRoute.quality.label}正常色彩線路"
            )
        }
    }

    private fun clearRecoveryPlan() {
        recoveryPlanJob?.cancel()
        recoveryPlanJob = null
        recoveryPlan = null
    }

    private fun watchedViaRelay(
        url: String, network: IptvNetworkScope, ids: List<String>, health: Map<String, IptvRouteHealth>,
    ) = ids.any { id ->
        id.endsWith("_relay") &&
            (health[IptvRouteHealthStore.scopedCandidateKey(url, id, network)]?.successCount ?: 0) > 0
    }

    private fun automaticLiveRecovery() = !isManualRoute &&
        (!opening.awaitingPicture || currentPlaybackTransport() == AulamaPlaybackTransport.RELAY) &&
        _currentPlaybackEpgProgramme == null && routeAttemptPass == 0 &&
        playbackTransportPreferenceId == "auto" && relayPlanAllowed() &&
        activeNetworkScope == currentIptvNetworkScope(context)

    private fun canCheckRegionalBackup() = mayCheckRegionalBackup(
        playbackTransportPreferenceId, currentPlaybackCandidate()?.id, !isManualRoute,
        _currentPlaybackEpgProgramme == null, !opening.awaitingPicture, routeAttemptPass,
        missingPlaylist = videoPlayerState.relayPlaylistOverdue,
    ) && relayPlanAllowed() && activeNetworkScope == currentIptvNetworkScope(context)

    private fun verifiedRegionalTarget(): Int? {
        val plan = recoveryPlan ?: return null
        if (!canCheckRegionalBackup() || plan.session !== AulamaAccount.manager.state.value ||
            plan.opening?.isFresh() != true
        ) return null
        return regionalBackupIndex(
            currentRouteOrNull() ?: return null, _currentChannel.routes, recoveryIndices(), plan.url,
        )
    }

    private fun previousRelayFailed() = transportAttempts.take(transportAttemptCursor).any {
        it.transport == AulamaPlaybackTransport.RELAY
    }

    private fun recoveryIndices(): List<Int> {
        val remaining = remainingProbeViableRoutes(routeAttemptOrder, routeAttemptCursor, routeProbeResults)
        return recoveryOrder(_currentChannel.routes, _currentChannelUrlIdx, remaining, automaticLiveRecovery())
    }

    private fun recoverySources(): List<ChannelRoute> {
        val active = currentRouteOrNull() ?: return emptyList()
        val eligible = recoveryIndices().asSequence().map { _currentChannel.routes[it] }.filter {
            !sharesLiveFeed(active, it) && !ChannelUtil.isHybridWebViewUrl(it.url) &&
                eligibleRelayInput(it.url, it.url.startsWith("http://") && watchedViaRelay(
                    it.url, activeNetworkScope, selectionTransportIds(), IptvRouteHealthStore.snapshot(),
                ))
        }
        return independentStandbys(eligible)
    }

    private fun shouldBypassStaleFeed(reason: String, recordHealth: Boolean): Boolean {
        if (!recordHealth) return false
        if ((reason == "long-rebuffer" || reason == "first-frame-timeout") &&
            verifiedRegionalTarget() != null
        ) return true
        val active = currentRouteOrNull() ?: return false
        val remaining = recoveryIndices()
        val next = remaining.firstOrNull() ?: return false
        return bypassStaleFeed(
            reason, automaticLive = automaticLiveRecovery(), alreadyPlaying = !opening.awaitingPicture,
            missedManifestDeadline = videoPlayerState.missedRelayManifestDeadline,
            independentBackup = !sharesLiveFeed(active, _currentChannel.routes[next]),
            previousRelayFailed = currentPlaybackTransport() == AulamaPlaybackTransport.RELAY && previousRelayFailed(),
            verified = recoveryPlan?.let { plan ->
                plan.opening?.isFresh() == true && remaining.any { _currentChannel.routes[it].url == plan.url }
            } == true,
        )
    }

    private suspend fun verifyRecoverySource(
        route: ChannelRoute, valid: () -> Boolean,
        retryUnchanged: Boolean = false,
        remainingMs: () -> Long = { 0L },
        onPlan: (AulamaAccountManager.PreparedPlan) -> Unit = {},
    ): AulamaAccountManager.PreparedPlan? {
        val plan = withTimeoutOrNull(2_000L) {
            AulamaAccount.manager.prepareRelayPlan(route.url, route.referrer, route.userAgent)
        } ?: return null
        if (!valid()) return null
        onPlan(plan)
        val first = rankTransportAttempts(route, AulamaPlaybackPolicy.candidates(
            route.url, true, plan.candidates,
        )).firstOrNull() ?: return null
        if (first.transport != AulamaPlaybackTransport.RELAY) return null
        if (playbackTransportPreferenceId != "auto" && first.id != playbackTransportPreferenceId) return null
        plan.opening = RelayStandby.advancingOpening(valid, remainingMs, retryUnchanged) {
            AulamaAccount.manager.prepareOpening(plan, first.id, Configs.videoPlayerUserAgent)
        } ?: return null
        return plan
    }

    // Only the second regional attempt (or the last available transport)
    // is likely to need a different source. Never wait for speculative work.
    private fun warmRecoveryPlan(bufferedMs: Long) {
        val drainAt = android.os.SystemClock.elapsedRealtime() + bufferedMs
        val generation = transportResolutionGeneration
        val cursor = transportAttemptCursor
        val network = activeNetworkScope
        if (network !in listOf(IptvNetworkScope.WIFI, IptvNetworkScope.ETHERNET, IptvNetworkScope.VPN) ||
            (nextAllowedTransport() != null && transportAttempts.take(cursor).none {
                it.transport == AulamaPlaybackTransport.RELAY
            })
        ) return
        fun valid() = generation == transportResolutionGeneration && cursor == transportAttemptCursor &&
            !isManualRoute && routeAttemptPass == 0 && _currentPlaybackEpgProgramme == null &&
            playbackTransportPreferenceId == "auto" && relayPlanAllowed() &&
            videoPlayerState.isPlaybackForeground && currentIptvNetworkScope(context) == network
        if (!valid()) return
        val route = recoverySources().firstOrNull() ?: return
        recoveryPlanJob = coroutineScope.launch {
            try {
                verifyRecoverySource(
                    route, ::valid,
                    remainingMs = { drainAt - android.os.SystemClock.elapsedRealtime() },
                    onPlan = { recoveryPlan = it },
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // An optional probe cannot terminate the active player.
                recoveryPlan = null
            }
        }
    }

    private fun cancelNeighbours() {
        neighbourJob?.cancel()
        neighbourJob = null
        neighbourPlans.clear()
    }

    // One job per direction. Only small signed plans and playlist GETs,
    // never video, audio, segment requests or a second decoder.
    private fun prepareNeighbourPlans() {
        cancelNeighbours()
        val network = activeNetworkScope
        if (playbackTransportPreferenceId != "auto" || !relayPlanAllowed() ||
            _currentPlaybackEpgProgramme != null || settingsViewModel.iptvChannelFavoriteListVisible ||
            network !in listOf(IptvNetworkScope.WIFI, IptvNetworkScope.ETHERNET, IptvNetworkScope.VPN)
        ) return
        val generation = transportResolutionGeneration
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            ?: return
        fun active() = generation == transportResolutionGeneration && relayPlanAllowed() &&
            videoPlayerState.isPlaybackForeground && !settingsViewModel.iptvChannelFavoriteListVisible &&
            playbackTransportPreferenceId == "auto" && currentIptvNetworkScope(context) == network
        fun settled() = active() && canWarmNeighbours(
            videoPlayerState.queuedLiveMs, runCatching { connectivity.isActiveNetworkMetered }.getOrDefault(true),
            videoPlayerState.isPlaying, videoPlayerState.isBuffering,
        )
        neighbourJob = coroutineScope.launch {
            // Limit background traffic to the channel-surfing window.
            val until = android.os.SystemClock.elapsedRealtime() + 45_000L
            delay(500L)
            while (android.os.SystemClock.elapsedRealtime() < until && active()) {
                if (!settled()) {
                    delay(1_000L)
                    continue
                }
                val ids = selectionTransportIds()
                val health = IptvRouteHealthStore.snapshot()
                val routes = listOf(getPrevChannel(), getNextChannel()).distinct().filter { it != _currentChannel }
                    .mapNotNull { channel ->
                        val index = buildRouteAttemptOrder(channel, null, health).firstOrNull()
                        index?.let { channel.routes.getOrNull(it) }
                    }.distinct().filter { route ->
                        watchedViaRelay(route.url, network, ids, health) &&
                            eligibleRelayInput(route.url, knownRelay = true) && !ChannelUtil.isHybridWebViewUrl(route.url) &&
                            !IptvRouteHealthStore.prefersStableDirect(route, ids, health, network, supportsHdrOutput)
                    }
                if (routes.isEmpty()) return@launch
                val batch = android.os.SystemClock.elapsedRealtime()
                coroutineScope {
                    routes.forEach { route ->
                        launch warm@{
                            try {
                                if (!settled()) return@warm
                                val plan = withTimeoutOrNull(2_000L) {
                                    AulamaAccount.manager.prepareRelayPlan(route.url, route.referrer, route.userAgent)
                                } ?: return@warm
                                if (!settled()) return@warm
                                neighbourPlans[route] = plan
                                log.d("TVTune neighboursReady=${neighbourPlans.size}")
                                val first = rankTransportAttempts(route, AulamaPlaybackPolicy.candidates(
                                    route.url, true, plan.candidates,
                                )).firstOrNull() ?: return@warm
                                if (first.transport != AulamaPlaybackTransport.RELAY) return@warm
                                // Don't continuously poll two channels. A response is single-use
                                // and expires in 2 s even if the job is cancelled during a tune.
                                repeat(3) {
                                    if (it > 0) delay(2_500L)
                                    if (!settled() || android.os.SystemClock.elapsedRealtime() >= min(until, batch + 15_000L)) return@warm
                                    // A cold remux can take 8–10 s to publish its first playlist.
                                    // Never wait for it on a tune, or keep it beyond the signed plan.
                                    val budget = min(until, batch + 17_000L) - android.os.SystemClock.elapsedRealtime()
                                    val opening = withTimeoutOrNull(min(11_000L, budget)) {
                                        AulamaAccount.manager.prepareOpening(
                                            plan, first.id, Configs.videoPlayerUserAgent, neighbour = true,
                                        )
                                    } ?: return@warm
                                    if (!settled()) return@warm
                                    plan.opening = opening
                                    log.d("TVTune neighbourPlaylistReady")
                                    delay(2_000L)
                                    plan.opening = null
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                // A failed neighbour must not cancel the foreground player.
                            }
                        }
                    }
                }
                delay((batch + 17_000L - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                neighbourPlans.clear()
            }
        }
    }

    private fun prepareCurrentRoute(
        retrying: Boolean = false,
        selectionHealth: Map<String, IptvRouteHealth>? = null,
        handoff: AulamaAccountManager.PreparedPlan? = null,
        resumeTransport: String? = null,
    ) {
        clearRecoveryPlan()
        neighbourJob?.cancel()
        neighbourJob = null
        val baseRoute = currentRouteOrNull() ?: return
        routeProbeJob?.cancel()
        routeProbeJob = null
        IptvRouteProbe.cancelForUrl(baseRoute.url)
        transportResolutionJob?.cancel()
        transportResolutionJob = null
        startedBeforeSignIn = false
        transportOwner = null
        val generation = ++transportResolutionGeneration
        routeLastAttemptAt[_currentChannelUrlIdx] = System.currentTimeMillis()
        stableWatchLearningJob?.cancel()
        stableWatchLearningJob = null
        routeFirstFrameAt = 0L
        creditedContinuousMs = 0L
        routeSuccessRecorded = false
        val directRoute = withPlaybackProgramme(baseRoute)

        hideChannelInfoJob?.cancel()
        _isTempChannelScreenVisible = true
        routeStartedAt = System.currentTimeMillis()
        lastFailureHandledKey = null
        val priorityRank = IptvRoutePriorityStore.priorities(_currentChannel.name)
            .indexOf(baseRoute.url)
            .takeIf { it >= 0 }
            ?.plus(1)
        val selectionLabel = priorityRank?.let { "優先$it" } ?: "自動線路"
        log.d(
            "播放${_currentChannel.name}（${baseRoute.quality.label}，$selectionLabel，" +
                "線路${_currentChannelUrlIdx + 1}/${_currentChannel.routes.size}）"
        )

        if (ChannelUtil.isHybridWebViewUrl(directRoute.url)) {
            transportAttempts = listOf(
                AulamaPlaybackPolicy.candidates(directRoute.url, false, emptyList()).single()
            )
            transportAttemptCursor = 0
            videoPlayerState.stop()
            return
        }

        if (!AulamaAccount.manager.isSuperAdmin() ||
            playbackTransportPreferenceId == AulamaPlaybackPolicy.DEFAULT_PREFERENCE_ID
        ) {
            startedBeforeSignIn = !AulamaAccount.manager.isSuperAdmin() && _playbackTransportPreferenceId == "auto"
            transportAttempts = AulamaPlaybackPolicy.candidates(
                directRoute.url,
                isSuperAdmin = false,
                plan = emptyList(),
            )
            transportAttemptCursor = 0
            prepareTransportAttempt(baseRoute, directRoute, retrying)
            return
        }

        // Only bypass a relay plan for a proven direct winner or a paired
        // outage. A late plan adds backups without replacing the live player.
        val startDirect = resumeTransport == "direct" || (resumeTransport == null &&
            _currentPlaybackEpgProgramme == null && handoff?.opening == null &&
            _playbackTransportPreferenceId == "auto" && run {
                val health = selectionHealth ?: IptvRouteHealthStore.snapshot()
                val network = currentIptvNetworkScope(context)
                val ids = selectionTransportIds()
                IptvRouteHealthStore.prefersStableDirect(baseRoute, ids, health, network, supportsHdrOutput) ||
                    (!isManualRoute && routeAttemptPass == 0 && _currentChannelUrlIdx !in firstPassDirectModes &&
                        IptvRouteHealthStore.tryDirectDuringRelayOutage(baseRoute, ids, health, network))
            })
        transportAttemptCursor = 0
        if (startDirect) {
            transportAttempts = AulamaPlaybackPolicy.candidates(directRoute.url, false, emptyList())
            prepareTransportAttempt(baseRoute, directRoute, retrying)
        } else {
            videoPlayerState.stop()
            transportAttempts = emptyList()
            videoPlayerState.showRetryNotice(if (retrying) "自動切換線路中" else "正在選擇最佳線路")
        }
        resolveTransportPlan(baseRoute, directRoute, generation, startDirect, retrying, handoff, resumeTransport)
    }

    // A cold start may have begun playing before the account was restored. Attach
    // authorised backups to that exact live attempt without restarting the stream.
    private fun relayPlanAllowed(): Boolean =
        transportOwner != null && transportOwner == AulamaAccount.manager.accountOwnerId() &&
            AulamaAccount.manager.isSuperAdmin()

    fun onRelayOwnerChanged(owner: String?) {
        if (owner == null || owner != transportOwner) {
            clearRecoveryPlan()
            neighbourJob?.cancel()
            neighbourPlans.clear()
        }
        if (transportOwner != null && transportOwner != owner) {
            transportResolutionGeneration++
            transportResolutionJob?.cancel()
            transportResolutionJob = null
            transportOwner = null
            val active = currentPlaybackCandidate()
            if (active == null || active.transport == AulamaPlaybackTransport.RELAY) {
                finishCurrentWatchSession()
                prepareCurrentRoute(retrying = true)
                return
            }
            transportAttempts = listOf(active)
            transportAttemptCursor = 0
            startedBeforeSignIn = true
        }
        if (owner == null) return
        if (!startedBeforeSignIn || !AulamaAccount.manager.isSuperAdmin() ||
            _playbackTransportPreferenceId != "auto" || _currentPlaybackEpgProgramme != null
        ) return
        startedBeforeSignIn = false
        if (videoPlayerState.hasTerminalRetry) {
            retryPlaybackSession()
            return
        }
        val baseRoute = currentRouteOrNull() ?: return
        if (currentPlaybackCandidate()?.transport != AulamaPlaybackTransport.DIRECT) return
        resolveTransportPlan(baseRoute, baseRoute, transportResolutionGeneration, startDirect = true, retrying = false)
    }

    private fun resolveTransportPlan(
        baseRoute: ChannelRoute,
        directRoute: ChannelRoute,
        generation: Long,
        startDirect: Boolean,
        retrying: Boolean,
        handoff: AulamaAccountManager.PreparedPlan? = null,
        resumeTransport: String? = null,
    ) {
        val owner = AulamaAccount.manager.accountOwnerId()
        transportOwner = owner
        val prepared = if (!startDirect && _currentPlaybackEpgProgramme == null &&
            activeNetworkScope == currentIptvNetworkScope(context) &&
            canReuseLivePlan(playbackTransportPreferenceId, retrying, handoff?.opening?.isFresh() == true)
        ) {
            if (retrying) handoff?.takeIf { !isManualRoute && it.url == directRoute.url }
            else neighbourPlans[directRoute]
        } else null
        neighbourPlans.clear()
        if (prepared != null) log.d("TVTune preparedPlan retry=$retrying opening=${prepared.opening != null}")
        transportResolutionJob = coroutineScope.launch {
            val racePlan = shouldRaceLivePlan(
                playbackTransportPreferenceId, startDirect, live = _currentPlaybackEpgProgramme == null,
            ) {
                val network = currentIptvNetworkScope(context)
                val health = IptvRouteHealthStore.snapshot()
                selectionTransportIds().any { id ->
                    id.endsWith("_relay") &&
                        (health[IptvRouteHealthStore.scopedCandidateKey(baseRoute.url, id, network)]?.successCount ?: 0) > 0
                }
            }
            val resolved = withTimeoutOrNull(RELAY_RESOLUTION_TIMEOUT_MS) {
                AulamaAccount.manager.playbackCandidates(
                    url = directRoute.url,
                    referrer = directRoute.referrer,
                    userAgent = directRoute.userAgent,
                    prepared = prepared,
                    knownRelay = racePlan,
                    trace = { log.d("TVTune $it") },
                )
            } ?: AulamaPlaybackPolicy.candidates(directRoute.url, false, emptyList())
            if (generation != transportResolutionGeneration || currentRouteOrNull()?.url != baseRoute.url) {
                return@launch
            }
            val authorized = if (owner == transportOwner && relayPlanAllowed()) resolved else
                AulamaPlaybackPolicy.candidates(directRoute.url, false, emptyList())
            val ranked = rankTransportAttempts(baseRoute, authorized)
            if (startDirect) {
                transportAttempts = AulamaPlaybackPolicy.appendRelayBackups(
                    currentPlaybackCandidate(), directRoute.url, ranked, AulamaAccount.manager.isSuperAdmin(),
                ) ?: return@launch
                AulamaPlaybackAuthorization.keepForPlayback(transportAttempts)
                return@launch
            }
            transportAttempts = if (resumeTransport == null) ranked else ranked.sortedBy { it.id != resumeTransport }
            transportAttemptCursor = 0
            if (transportAttempts.isEmpty()) {
                if (!playNextRoute(forceSwitch = true)) showPlaybackExhausted("relay-unavailable")
                return@launch
            }
            prepareTransportAttempt(baseRoute, directRoute, retrying, prepared?.opening)
        }
    }

    private fun rankTransportAttempts(
        baseRoute: ChannelRoute,
        candidates: List<AulamaPlaybackCandidate>,
    ): List<AulamaPlaybackCandidate> {
        val prioritized = AulamaPlaybackPolicy.prioritize(
            candidates = candidates,
            preferenceId = _playbackTransportPreferenceId,
        )
        if (_playbackTransportPreferenceId != "auto") return prioritized
        val rankedIds = IptvRouteHealthStore.rankedTransportIds(
            routeUrl = baseRoute.url,
            orderedTransportIds = prioritized.map { it.id },
            quality = baseRoute.quality,
            supports4k = supportsHdrOutput,
            networkScope = currentIptvNetworkScope(context),
        )
        return rankedIds.flatMap { id -> prioritized.filter { it.id == id } } +
            prioritized.filter { it.id !in rankedIds }
    }

    private fun prepareTransportAttempt(
        baseRoute: ChannelRoute,
        directRoute: ChannelRoute,
        retrying: Boolean,
        opening: okhttp3.Interceptor? = null,
    ) {
        if (currentPlaybackTransport() == AulamaPlaybackTransport.RELAY && !relayPlanAllowed()) {
            transportAttempts = AulamaPlaybackPolicy.candidates(directRoute.url, false, emptyList())
            transportAttemptCursor = 0
        }
        AulamaPlaybackAuthorization.keepForPlayback(transportAttempts)
        clearRecoveryPlan()
        val attempt = transportAttempts.getOrNull(transportAttemptCursor)
            ?: AulamaPlaybackPolicy.candidates(directRoute.url, false, emptyList()).single()
        val route = if (attempt.transport == AulamaPlaybackTransport.RELAY) {
            directRoute.copy(
                url = attempt.url,
                relayHls = true,
                nowNewsRelayId = attempt.id.takeIf { directRoute.url == NOW_NEWS_ENTRY },
                label = attempt.label,
                referrer = null,
                userAgent = null,
            )
        } else {
            AulamaPlaybackAuthorization.clearForUrl(directRoute.url)
            directRoute
        }
        activeNetworkScope = currentIptvNetworkScope(context)
        lastFailureHandledKey = null
        routeStartedAt = System.currentTimeMillis()
        log.d("播放方式 ${attempt.id.takeIf { it in selectionTransportIds() } ?: "other"}")
        val learnedHealth = IptvRouteHealthStore.healthFor(baseRoute.url, attempt.id, activeNetworkScope)
        val guard = if (_currentPlaybackEpgProgramme == null) {
            val feed = _currentChannel.routes.indexOfFirst { sharesLiveFeed(baseRoute, it) }
            liveGuards.getOrPut(feed) { LiveFeedGuards() }.forTransport(attempt.id)
        } else null
        videoPlayerState.prepare(
            route,
            retrying = retrying,
            liveGuard = guard,
            preferredPlaybackMode = if (attempt.transport == AulamaPlaybackTransport.RELAY || guard?.recovering == true) {
                // Media3's shared OkHttp factory keeps the bearer header on every HLS segment.
                IptvPlaybackMode.MEDIA3
            } else {
                IptvRouteHealthStore.initialLiveMode(
                    learnedHealth,
                    preferMedia3 = route.prefersMedia3ForLive(isLive = _currentPlaybackEpgProgramme == null),
                    userChosePlayer = Configs.hasUserPlayerChoice,
                    sdk = Build.VERSION.SDK_INT,
                    previousAttempt = firstPassDirectModes[_currentChannelUrlIdx].takeIf { routeAttemptPass > 0 },
                )
            },
            learnedHealth = learnedHealth,
            opening = opening.takeIf { route.relayHls },
            fastHandshakeFallback = attempt.transport == AulamaPlaybackTransport.DIRECT &&
                _currentPlaybackEpgProgramme == null && routeAttemptPass == 0 &&
                (route.quality == ChannelQuality.UHD_4K || (!isManualRoute && !Configs.hasUserPlayerChoice)) &&
                (nextAllowedTransport() != null || remainingProbeViableRoutes(
                    routeAttemptOrder, routeAttemptCursor, routeProbeResults,
                ).isNotEmpty()),
            freshTune = this.opening.awaitingPicture && _currentPlaybackEpgProgramme == null,
            automaticRelay = routeAttemptPass == 0 &&
                playbackTransportPreferenceId == "auto" && relayPlanAllowed() &&
                attempt.transport == AulamaPlaybackTransport.RELAY && !isManualRoute &&
                _currentPlaybackEpgProgramme == null,
            firstFrameTimeoutMs = IptvPlaybackHealthPolicy.firstFrameTimeoutMsFor(
                quality = baseRoute.quality,
                isRelay = attempt.transport == AulamaPlaybackTransport.RELAY,
                recoveringLive = interruptedLive.isNotEmpty() && _currentPlaybackEpgProgramme == null,
            ),
        )
        if (routeAttemptPass == 0 && attempt.transport == AulamaPlaybackTransport.DIRECT) {
            firstPassDirectModes[_currentChannelUrlIdx] = videoPlayerState.playbackMode
        }
    }

    private fun nextAllowedTransport() = transportAttempts.indices.firstOrNull { index ->
        index > transportAttemptCursor &&
            (transportAttempts[index].transport == AulamaPlaybackTransport.DIRECT || relayPlanAllowed())
    }

    private fun playNextRoute(forceSwitch: Boolean = false, preferNewSource: Boolean = false): Boolean {
        if (!forceSwitch && !routeSelection.allowsSoftSwitch(_currentChannelUrlIdx)) return false
        val pending = transportResolutionJob
        if (forceSwitch && pending?.isActive == true &&
            currentPlaybackCandidate()?.transport == AulamaPlaybackTransport.DIRECT
        ) {
            // A fast failure must still get the original bounded relay fallback.
            val generation = transportResolutionGeneration
            val expectedChannel = _currentChannel
            val expectedRecovery = recoveryGeneration
            coroutineScope.launch {
                pending.join()
                if (pending.isCancelled || generation != transportResolutionGeneration ||
                    !awaitPlaybackForeground(expectedRecovery, expectedChannel) ||
                    generation != transportResolutionGeneration
                ) return@launch
                if (!playNextRoute(forceSwitch = true, preferNewSource = preferNewSource)) {
                    showPlaybackExhausted("relay-unavailable")
                }
            }
            return true
        }
        val viableRouteIndices = recoveryIndices()
        val verifiedIndex = when {
            !preferNewSource -> null
            automaticLiveRecovery() -> {
                val verified = recoveryPlan?.takeIf { it.opening?.isFresh() == true }
                viableRouteIndices.firstOrNull { _currentChannel.routes[it].url == verified?.url }
            }
            else -> verifiedRegionalTarget()
        }
        // Keep all remaining transports for a single source or a second pass.
        val nextTransport = nextAllowedTransport()
        val switchSource = verifiedIndex != null || (preferNewSource && viableRouteIndices.firstOrNull()?.let { index ->
            _currentChannel.routes.getOrNull(index)?.url?.let { it != currentRouteOrNull()?.url }
        } == true)
        if (nextTransport != null && !switchSource) {
            val baseRoute = currentRouteOrNull() ?: return false
            transportAttemptCursor = nextTransport
            val directRoute = withPlaybackProgramme(baseRoute)
            prepareTransportAttempt(baseRoute, directRoute, retrying = true)
            return true
        }
        if (routeAttemptCursor + 1 >= routeAttemptOrder.size) {
            return finishRoutePass(forceSwitch)
        }
        val currentRoute = currentRouteOrNull() ?: return false
        if (viableRouteIndices.isEmpty()) return finishRoutePass(forceSwitch)
        var targetIndex = verifiedIndex ?: viableRouteIndices.first()
        if (!forceSwitch) {
            val now = System.currentTimeMillis()
            val snapshot = IptvRouteHealthStore.snapshot()
            val currentTransportId = currentPlaybackCandidate()?.id.orEmpty()
            val currentScore = IptvRouteHealthStore.performanceScore(
                IptvRouteHealthStore.candidateHealth(
                    snapshot,
                    currentRoute.url,
                    currentTransportId,
                    activeNetworkScope,
                ),
                now,
                currentRoute.quality,
                supportsHdrOutput,
            )
            val nextTransportIds = selectionTransportIds()
            targetIndex = viableRouteIndices
                .mapNotNull { routeIndex ->
                    val route = _currentChannel.routes.getOrNull(routeIndex)
                        ?: return@mapNotNull null
                    val health = nextTransportIds.mapNotNull { transportId ->
                        IptvRouteHealthStore.candidateHealth(
                            snapshot,
                            route.url,
                            transportId,
                            activeNetworkScope,
                        )
                    }.maxByOrNull { candidateHealth ->
                        IptvRouteHealthStore.performanceScore(
                            candidateHealth,
                            now,
                            route.quality,
                            supportsHdrOutput,
                        )
                    }
                    val score = IptvRouteHealthStore.performanceScore(
                        health,
                        now,
                        route.quality,
                        supportsHdrOutput,
                    ) - IptvRouteHealthStore.autoSelectionPenalty(route.url)
                    val qualityRank = if (
                        !supportsHdrOutput && route.quality == ChannelQuality.UHD_4K
                    ) {
                        -1
                    } else {
                        route.quality.rank
                    }
                    routeIndex.takeIf {
                        IptvRouteHealthStore.shouldAutoSwitch(currentScore, score)
                    }?.let { Triple(routeIndex, qualityRank, score) }
                }
                .maxWithOrNull(
                    compareBy<Triple<Int, Int, Double>> { it.third }
                        .thenBy { it.second },
                )
                ?.first
                ?: return false
        }
        val prefix = routeAttemptOrder.take(routeAttemptCursor + 1)
        routeAttemptOrder = prefix + targetIndex + viableRouteIndices.filterNot { it == targetIndex }
        routeAttemptCursor += 1
        _currentChannelUrlIdx = routeAttemptOrder[routeAttemptCursor]
        prepareCurrentRoute(retrying = true, handoff = recoveryPlan.takeIf {
            forceSwitch && (playbackTransportPreferenceId == "auto" || verifiedIndex == targetIndex)
        })
        return true
    }

    private fun finishRoutePass(forceSwitch: Boolean): Boolean {
        return forceSwitch && scheduleRouteRevisit()
    }

    private fun withPlaybackProgramme(baseRoute: ChannelRoute): ChannelRoute {
        val programme = _currentPlaybackEpgProgramme ?: return baseRoute
        val timeFormat = SimpleDateFormat("yyyyMMddHHmmss", Locale.getDefault())
        val query = "playseek=${timeFormat.format(programme.startAt)}-${timeFormat.format(programme.endAt)}"
        val playbackUrl = if (URI(baseRoute.url).query.isNullOrBlank()) {
            "${baseRoute.url}?$query"
        } else {
            "${baseRoute.url}&$query"
        }
        return baseRoute.copy(url = playbackUrl)
    }

    fun changeCurrentChannel(
        channel: Channel,
        urlIdx: Int? = null,
        playbackEpgProgramme: EpgProgramme? = null,
        retrying: Boolean = false,
    ) {
        if (channel.routes.isEmpty()) return
        if (
            channel == _currentChannel &&
            !videoPlayerState.hasTerminalRetry &&
            urlIdx != null &&
            getUrlIdx(channel.urlList, urlIdx) == _currentChannelUrlIdx &&
            playbackEpgProgramme == _currentPlaybackEpgProgramme
        ) {
            if (!retrying) {
                routeSelection.selectManual(_currentChannelUrlIdx)
                liveReturnJob?.cancel()
                softRouteRescanJob?.cancel()
                softRouteRescanJob = null
            }
            return
        }

        if (!retrying) {
            resetPlaybackRecoveryBudget()
            routeSelection.beginSession(urlIdx?.let { getUrlIdx(channel.urlList, it) })
        }

        val isManualRouteChange = !retrying &&
            channel.name == _currentChannel.name &&
            urlIdx != null &&
            getUrlIdx(channel.urlList, urlIdx) != _currentChannelUrlIdx
        finishCurrentWatchSession(quickExit = isManualRouteChange)

        opening.select(channel, playbackEpgProgramme?.startAt)
        _currentChannel = channel
        settingsViewModel.iptvLastChannelIdx =
            channelGroupListProvider().channelIdx(_currentChannel)
        _currentPlaybackEpgProgramme = playbackEpgProgramme
        val health = IptvRouteHealthStore.snapshot()
        routeAttemptOrder = buildRouteAttemptOrder(channel, urlIdx, health)
        routeAttemptCursor = 0
        _currentChannelUrlIdx = routeAttemptOrder.firstOrNull() ?: return
        notifyHdrRouteDecision(channel, urlIdx)
        prepareCurrentRoute(retrying = retrying, selectionHealth = health)
        startRoutePreflight()
    }

    fun changeCurrentChannelToPrev() {
        changeCurrentChannel(getPrevChannel())
    }

    fun changeCurrentChannelToNext() {
        changeCurrentChannel(getNextChannel())
    }

    fun stepCurrentChannelRoute(forward: Boolean): Boolean {
        val nextRouteIdx = routeSelection.adjacentIndex(
            _currentChannelUrlIdx, _currentChannel.routes.size, forward,
        ) ?: return false
        changeCurrentChannel(
            channel = _currentChannel,
            urlIdx = nextRouteIdx,
            playbackEpgProgramme = _currentPlaybackEpgProgramme,
        )
        return true
    }

    fun refreshCurrentChannel() {
        if (videoPlayerState.hasTerminalRetry) return
        finishCurrentWatchSession()
        prepareCurrentRoute()
    }

    fun changePlaybackTransportPreference(preferenceId: String) {
        if (!AulamaAccount.manager.isSuperAdmin()) return
        val allowed = setOf(
            "hk_relay",
            "jp_relay",
            "sg_relay",
            "auto",
            AulamaPlaybackPolicy.DEFAULT_PREFERENCE_ID,
        )
        _playbackTransportPreferenceId = preferenceId.takeIf { it in allowed }
            ?: AulamaPlaybackPolicy.DEFAULT_PREFERENCE_ID
        Snackbar.show(AulamaPlaybackPolicy.preferenceLabel(_playbackTransportPreferenceId))
        finishCurrentWatchSession()
        resetPlaybackRecoveryBudget()
        // Changing the transport starts a new pass, including candidates already
        // exhausted under the old preference. Respect an explicitly pinned source.
        val requested = routeSelection.sourceOnTransportChange(
            _currentChannelUrlIdx, automatic = _playbackTransportPreferenceId == "auto",
        )
        routeAttemptOrder = buildRouteAttemptOrder(_currentChannel, requested)
        routeAttemptCursor = 0
        _currentChannelUrlIdx = routeAttemptOrder.firstOrNull() ?: return
        prepareCurrentRoute(retrying = true)
        startRoutePreflight()
    }

    fun favoriteChannelOrNot(channel: Channel) {
        if (!settingsViewModel.iptvChannelFavoriteEnable) return

        if (settingsViewModel.iptvChannelFavoriteList.contains(channel.name)) {
            settingsViewModel.iptvChannelFavoriteList -= channel.name
            Snackbar.show("取消收藏：${channel.name}")
        } else {
            settingsViewModel.iptvChannelFavoriteList += channel.name
            Snackbar.show("已收藏：${channel.name}")
        }
    }

    fun reverseEpgProgrammeOrNot(channel: Channel, programme: EpgProgramme) {
        val reverse = settingsViewModel.epgChannelReserveList.firstOrNull {
            it.test(channel, programme)
        }

        if (reverse != null) {
            settingsViewModel.epgChannelReserveList =
                EpgProgrammeReserveList(settingsViewModel.epgChannelReserveList - reverse)
            Snackbar.show("取消預約：${reverse.channel} - ${reverse.programme}")
        } else {
            val newReserve = EpgProgrammeReserve(
                channel = channel.name,
                programme = programme.title,
                startAt = programme.startAt,
                endAt = programme.endAt,
            )

            settingsViewModel.epgChannelReserveList =
                EpgProgrammeReserveList(settingsViewModel.epgChannelReserveList + newReserve)
            Snackbar.show("已預約：${channel.name} - ${programme.title}")
        }
    }

    fun supportPlayback(
        channel: Channel = _currentChannel,
        urlIdx: Int? = _currentChannelUrlIdx,
    ): Boolean {
        val currentUrlIdx = getUrlIdx(channel.urlList, urlIdx)
        return ChannelUtil.urlSupportPlayback(channel.urlList[currentUrlIdx])
    }
}

@Composable
fun rememberMainContentState(
    coroutineScope: CoroutineScope = rememberCoroutineScope(),
    videoPlayerState: VideoPlayerState = rememberVideoPlayerState(),
    channelGroupListProvider: () -> ChannelGroupList = { ChannelGroupList() },
    settingsViewModel: SettingsViewModel = viewModel(),
):MainContentState {
    val context = LocalContext.current.applicationContext  // 先在Composable體內獲取context
    return remember {
        MainContentState(
            coroutineScope = coroutineScope,
            videoPlayerState = videoPlayerState,
            channelGroupListProvider = channelGroupListProvider,
            settingsViewModel = settingsViewModel,
            context = context,  // 傳遞context
        )
    }
}

private fun getUrlHost(url: String): String {
    return url.split("://").getOrElse(1) { "" }.split("/").firstOrNull() ?: url
}
