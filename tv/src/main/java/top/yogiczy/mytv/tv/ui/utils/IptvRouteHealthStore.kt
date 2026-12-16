package top.yogiczy.mytv.tv.ui.utils

import top.yogiczy.mytv.core.data.entities.channel.ChannelQuality
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute
import top.yogiczy.mytv.core.data.utils.SP
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

data class IptvRouteHealth(
    val successCount: Int = 0,
    val failureCount: Int = 0,
    val consecutiveFailures: Int = 0,
    val averageStartupMs: Long = 0,
    val stableWatchMs: Long = 0,
    val quickExitCount: Int = 0,
    val lastSuccessAt: Long = 0,
    val lastFailureAt: Long = 0,
    val lastWatchAt: Long = 0,
    val lastStableAt: Long = 0,
    val preferredPlaybackMode: String? = null,
    val successEwma: Double? = null,
    val bufferRatioEwma: Double? = null,
    val lastBufferIssueAt: Long = 0,
    val lastBufferIssueMode: String? = null,
    val stableWatchSinceBufferIssueMs: Long = 0,
    val fatalErrorCount: Int = 0,
    val lastUpdatedAt: Long = 0,
)

enum class IptvPlaybackMode {
    IJK,
    IJK_SOFTWARE,
    MEDIA3,
}

internal fun preferredPlaybackModeAfterDegradation(
    previousMode: String?,
    reason: String,
): String? = previousMode.takeUnless { reason == "first-frame-timeout" }

/**
 * 長期分數只根據實際觀看結果學習；短期輕量 probe 由播放頁另外處理，唔會污染呢度。
 * 最近穩播過嘅組合優先，再比較成功率、啟動速度、卡頓及畫質。
 * 近期確實失敗嘅線路會進入冷卻，避免每次換台都重試同一條壞線。
 */
object IptvRouteHealthStore {
    private const val key = "IPTV_ROUTE_HEALTH_V2"
    private const val playbackProfileKey = "IPTV_PLAYBACK_PROFILE"
    private const val playbackProfile = "IJK_STABLE_MODE_V3"
    private const val initialCooldownMs = 2 * 60 * 1000L
    private const val maxCooldownMs = 30 * 60 * 1000L
    private const val decayHalfLifeMs = 7 * 24 * 60 * 60 * 1000L
    private const val switchScoreMargin = 20.0
    private const val maxLearnedWatchMs = 12 * 60 * 60 * 1000L
    private const val maxEntries = 250
    private val VOLATILE_ROUTE_PARAMETER = Regex(
        "(?:^|[_-])(?:token|auth|authorization|signature|sig|expires?|expiry|credential|" +
            "policy|session|jwt|nonce|timestamp|ts|hdnea|hdnts|wssecret|wstime)(?:[_-]|$)",
    )
    private val autoDeprioritizedHosts = setOf("120.234.44.98")
    private val gson = Gson()
    private val mapType = object : TypeToken<MutableMap<String, IptvRouteHealth>>() {}.type

    @Synchronized
    fun rankedIndices(
        routes: List<ChannelRoute>,
        now: Long = System.currentTimeMillis(),
        supports4k: Boolean = true,
        transportIds: List<String> = listOf(DIRECT_TRANSPORT_ID),
        networkScope: IptvNetworkScope? = null,
    ): List<Int> = rankedIndices(routes, read(), now, supports4k, transportIds, networkScope)

    internal fun rankedIndices(
        routes: List<ChannelRoute>,
        health: Map<String, IptvRouteHealth>,
        now: Long,
        supports4k: Boolean = true,
        transportIds: List<String> = listOf(DIRECT_TRANSPORT_ID),
        networkScope: IptvNetworkScope? = null,
    ): List<Int> {
        val evidence = routeEvidence(routes, health, now, supports4k, transportIds, networkScope)
        return routes.indices.sortedWith(
            compareBy<Int> { evidence[it].coolingDown }
                .thenBy { !supports4k && routes[it].quality == ChannelQuality.UHD_4K }
                .thenByDescending { evidence[it].stable }
                .thenByDescending { evidence[it].score }
                .thenByDescending { routes[it].quality.rank }
                .thenBy { routes[it].sourceOrder }
        )
    }

    // One snapshot per decision. Neither JSON decoding nor route hashing belongs in a sort comparator.
    @Synchronized
    internal fun snapshot(): Map<String, IptvRouteHealth> = read()

    private data class RouteEvidence(val coolingDown: Boolean, val stable: Boolean, val score: Double)

    private fun routeEvidence(
        routes: List<ChannelRoute>,
        health: Map<String, IptvRouteHealth>,
        now: Long,
        supports4k: Boolean,
        transportIds: List<String>,
        networkScope: IptvNetworkScope?,
    ): List<RouteEvidence> {
        val ids = transportIds.distinct().ifEmpty { listOf(DIRECT_TRANSPORT_ID) }
        val hasHd = routes.any { it.quality == ChannelQuality.FULL_HD || it.quality == ChannelQuality.HD }
        return routes.map { route ->
            val candidates = ids.map { candidateHealth(health, route.url, it, networkScope) }
            val known = candidates.filterNotNull()
            val stable = known.any { hasRecentStableSuccess(it, now) }
            // On a cold start UHD gets a capability bonus even without a single decoded frame.
            // Prefer untried HD (50 points) until UHD starts promptly or proves stable.
            val deferUhd = hasHd && route.quality == ChannelQuality.UHD_4K && !stable &&
                known.none {
                    it.successCount > 0 && it.lastSuccessAt > it.lastFailureAt &&
                        !recentBufferPressure(it, now) &&
                        it.averageStartupMs in 1..IptvPlaybackHealthPolicy.firstFrameTimeoutMs / 2
                }
            val score = candidates.maxOf { performanceScore(it, now, route.quality, supports4k) }
            val adjusted = when {
                !stable && relayPairStalled(route.url, ids, health, networkScope, now) -> min(40.0, score)
                deferUhd -> min(49.0, score)
                else -> score
            }
            RouteEvidence(
                coolingDown = known.isNotEmpty() && known.all { isCoolingDown(it, now) },
                stable = stable,
                score = adjusted - autoSelectionPenalty(route.url),
            )
        }
    }

    internal fun learnedScores(
        routes: List<ChannelRoute>,
        now: Long,
        supports4k: Boolean,
        transportIds: List<String>,
        networkScope: IptvNetworkScope,
    ): Map<Int, Double> = routeEvidence(routes, snapshot(), now, supports4k, transportIds, networkScope)
        .mapIndexed { index, evidence -> index to evidence.score }.toMap()

    fun candidateKey(routeUrl: String, transportId: String): String =
        "${transportId.ifBlank { DIRECT_TRANSPORT_ID }}::$routeUrl"

    fun scopedCandidateKey(
        routeUrl: String,
        transportId: String,
        networkScope: IptvNetworkScope,
    ): String = buildString {
        append("v3|")
        append(networkScope.name.lowercase(Locale.US))
        append('|')
        append(transportId.ifBlank { DIRECT_TRANSPORT_ID })
        append('|')
        append(routeFingerprint(routeUrl))
    }

    @Synchronized
    fun rankedTransportIds(
        routeUrl: String,
        orderedTransportIds: List<String>,
        quality: top.yogiczy.mytv.core.data.entities.channel.ChannelQuality,
        supports4k: Boolean,
        networkScope: IptvNetworkScope? = null,
        now: Long = System.currentTimeMillis(),
    ): List<String> = rankedTransportIds(
        routeUrl = routeUrl,
        orderedTransportIds = orderedTransportIds,
        health = read(),
        quality = quality,
        supports4k = supports4k,
        networkScope = networkScope,
        now = now,
    )

    internal fun rankedTransportIds(
        routeUrl: String,
        orderedTransportIds: List<String>,
        health: Map<String, IptvRouteHealth>,
        quality: top.yogiczy.mytv.core.data.entities.channel.ChannelQuality,
        supports4k: Boolean,
        networkScope: IptvNetworkScope? = null,
        now: Long,
    ): List<String> {
        val sourceOrder = orderedTransportIds.distinct()
        val rank = sourceOrder.withIndex().associate { (index, id) -> id to index }
        val records = sourceOrder.associateWith { candidateHealth(health, routeUrl, it, networkScope) }
        return sourceOrder.sortedWith(
            compareBy<String> { transportId ->
                if (isCoolingDown(records[transportId], now)) 1 else 0
            }.thenByDescending { transportId ->
                hasRecentStableSuccess(records[transportId], now)
            }.thenByDescending { transportId ->
                performanceScore(
                    health = records[transportId],
                    now = now,
                    quality = quality,
                    supports4k = supports4k,
                )
            }.thenBy { transportId -> rank.getValue(transportId) }
        )
    }

    // An isolated quick first frame is not enough to bypass normal plan resolution.
    internal fun prefersStableDirect(
        route: ChannelRoute,
        transportIds: List<String>,
        health: Map<String, IptvRouteHealth>,
        networkScope: IptvNetworkScope,
        supports4k: Boolean,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val direct = candidateHealth(health, route.url, DIRECT_TRANSPORT_ID, networkScope)
        if (!hasRecentStableSuccess(direct, now)) return false
        return rankedTransportIds(
            route.url, transportIds, health, route.quality, supports4k, networkScope, now,
        ).firstOrNull() == DIRECT_TRANSPORT_ID
    }

    internal fun autoSelectionPenalty(url: String): Double {
        val host = runCatching { URI(url).host }.getOrNull()
        return if (host in autoDeprioritizedHosts) 28.0 else 0.0
    }

    internal fun hasRecentStableSuccess(health: IptvRouteHealth?, now: Long): Boolean =
        health != null && health.lastStableAt > 0L &&
            now - health.lastStableAt in 0L..86_400_000L &&
            health.lastStableAt > health.lastFailureAt &&
            health.consecutiveFailures == 0 &&
            (health.bufferRatioEwma ?: 0.0) < 0.15 &&
            (health.lastBufferIssueAt == 0L || health.stableWatchSinceBufferIssueMs >= 60_000L)

    internal fun candidateHealth(
        health: Map<String, IptvRouteHealth>,
        routeUrl: String,
        transportId: String,
        networkScope: IptvNetworkScope? = null,
    ): IptvRouteHealth? = networkScope?.let {
        health[scopedCandidateKey(routeUrl, transportId, it)]
            ?: health[legacyRawScopedCandidateKey(routeUrl, transportId, it)]
    } ?: health[candidateKey(routeUrl, transportId)]
        ?: health[routeUrl].takeIf { transportId == DIRECT_TRANSPORT_ID }

    internal fun previousHealthForWrite(
        health: Map<String, IptvRouteHealth>,
        key: String,
        legacyKey: String? = null,
    ): IptvRouteHealth = health[key]
        ?: legacyKey?.let { oldKey ->
            health[oldKey] ?: oldKey.removePrefix("$DIRECT_TRANSPORT_ID::")
                .takeIf { oldKey.startsWith("$DIRECT_TRANSPORT_ID::") }
                ?.let(health::get)
        }
        ?: IptvRouteHealth()

    private fun removeMigratedLegacyHealth(
        health: MutableMap<String, IptvRouteHealth>,
        legacyKey: String?,
    ) {
        if (legacyKey == null) return
        health.remove(legacyKey)
        if (legacyKey.startsWith("$DIRECT_TRANSPORT_ID::")) {
            health.remove(legacyKey.removePrefix("$DIRECT_TRANSPORT_ID::"))
        }
    }

    private fun legacyRawScopedCandidateKey(
        routeUrl: String,
        transportId: String,
        networkScope: IptvNetworkScope,
    ): String = "${networkScope.name.lowercase(Locale.US)}::${candidateKey(routeUrl, transportId)}"

    /**
     * 新紀錄只保存不可逆 fingerprint；常見簽名參數會先移除值，token 更新後仍可沿用經驗。
     * 舊 V2 完整 URL 只作向後兼容讀取，不會複製到新 key。
     */
    private fun routeFingerprint(routeUrl: String): String {
        val canonical = canonicalRouteIdentity(routeUrl)
        val bytes = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        // Same persisted fingerprint as V3, without allocating 32 formatters per lookup.
        val hex = "0123456789abcdef"
        return buildString(bytes.size * 2) {
            for (byte in bytes) {
                val value = byte.toInt() and 0xff
                append(hex[value ushr 4])
                append(hex[value and 0xf])
            }
        }
    }

    internal fun canonicalRouteIdentity(routeUrl: String): String {
        val trimmed = routeUrl.trim().substringBefore('#')
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return trimmed
        val scheme = uri.scheme?.lowercase(Locale.US)
        val host = uri.host?.lowercase(Locale.US)
        val authority = when {
            host != null -> buildString {
                append(host)
                val isDefaultPort = (scheme == "http" && uri.port == 80) ||
                    (scheme == "https" && uri.port == 443)
                if (uri.port >= 0 && !isDefaultPort) append(":${uri.port}")
            }
            uri.rawAuthority != null -> uri.rawAuthority.substringAfterLast('@').lowercase(Locale.US)
            else -> null
        }
        val normalizedQuery = uri.rawQuery
            ?.split('&')
            ?.filter { it.isNotBlank() }
            ?.map { part ->
                val rawName = part.substringBefore('=')
                val rawValue = part.substringAfter('=', missingDelimiterValue = "")
                val decodedName = runCatching {
                    URLDecoder.decode(rawName, Charsets.UTF_8.name())
                }.getOrDefault(rawName)
                if (isVolatileRouteParameter(decodedName)) "$rawName=*" else "$rawName=$rawValue"
            }
            ?.sorted()
            ?.joinToString("&")
            .orEmpty()
        return buildString {
            if (scheme != null) append("$scheme:")
            if (authority != null) append("//$authority")
            append(uri.rawPath.orEmpty())
            if (normalizedQuery.isNotEmpty()) append("?$normalizedQuery")
        }
    }

    private fun isVolatileRouteParameter(name: String): Boolean {
        val normalized = name.lowercase(Locale.US)
        if (normalized.startsWith("x-amz-")) return true
        return VOLATILE_ROUTE_PARAMETER.containsMatchIn(normalized)
    }

    // Isolate recent trouble by source, network and transport. Historical
    // success should not keep a stuttering 4K feed ahead of untried HD.
    internal fun recentBufferPressure(record: IptvRouteHealth, now: Long): Boolean =
        record.lastBufferIssueAt > 0L && now - record.lastBufferIssueAt in 0L..BUFFER_ISSUE_PROFILE_EXPIRY_MS &&
            record.stableWatchSinceBufferIssueMs < 60_000L

    // Two recent, failed buffering episodes on distinct regional relays
    // suggest an upstream problem. Never mix networks, legacy records or a
    // brief stall that recovered without failing the playback attempt.
    internal fun relayPairStalled(
        url: String,
        transportIds: List<String>,
        health: Map<String, IptvRouteHealth>,
        networkScope: IptvNetworkScope?,
        now: Long,
    ): Boolean {
        return stalledPairAt(url, transportIds, health, networkScope, now, 300_000L) != null
    }

    private fun stalledPairAt(
        url: String,
        transportIds: List<String>,
        health: Map<String, IptvRouteHealth>,
        networkScope: IptvNetworkScope?,
        now: Long,
        windowMs: Long,
    ): Long? {
        if (networkScope == null || networkScope == IptvNetworkScope.UNKNOWN) return null
        var failedRelays = 0
        var latest = 0L
        for (id in transportIds.distinct()) {
            val record = health[scopedCandidateKey(url, id, networkScope)] ?: continue
            if (hasRecentStableSuccess(record, now)) return null
            if (id.endsWith("_relay") && record.lastFailureAt == record.lastBufferIssueAt &&
                now - record.lastFailureAt in 0L..windowMs && recentBufferPressure(record, now)
            ) {
                failedRelays++
                latest = maxOf(latest, record.lastFailureAt)
            }
        }
        return latest.takeIf { failedRelays >= 2 }
    }

    // A favourite stays saved. A second, stronger signal (one minute of
    // healthy playback *after* both failures) can temporarily move the
    // working source ahead of it on the next automatic live tune.
    internal fun recoveredLiveOrder(
        routes: List<ChannelRoute>,
        order: List<Int>,
        automaticLive: Boolean,
        transportIds: List<String>,
        health: Map<String, IptvRouteHealth>,
        networkScope: IptvNetworkScope,
        now: Long,
    ): List<Int> {
        if (!automaticLive || order.size < 2) return order
        val failedAt = stalledPairAt(
            routes[order.first()].url, transportIds, health, networkScope, now, 600_000L,
        ) ?: return order
        val recovered = order.drop(1).firstOrNull { index ->
            transportIds.any { id ->
                val key = scopedCandidateKey(routes[index].url, id, networkScope)
                val record = health[key]
                record != null && record.lastStableAt > failedAt && hasRecentStableSuccess(record, now)
            }
        } ?: return order
        return listOf(recovered) + order.filterNot { it == recovered }
    }

    internal fun performanceScore(
        health: IptvRouteHealth?,
        now: Long = System.currentTimeMillis(),
        quality: top.yogiczy.mytv.core.data.entities.channel.ChannelQuality =
            top.yogiczy.mytv.core.data.entities.channel.ChannelQuality.UNKNOWN,
        supports4k: Boolean = true,
    ): Double {
        val qualityBonus = if (
            supports4k &&
            quality == top.yogiczy.mytv.core.data.entities.channel.ChannelQuality.UHD_4K
        ) 12.0 else 0.0
        if (health == null) return 50.0 + qualityBonus

        val observations = health.successCount + health.failureCount
        val betaSuccess = (health.successCount + 2.0) / (observations + 4.0)
        val success = health.successEwma?.takeIf { it in 0.0..1.0 } ?: betaSuccess
        val successScore = (success - 0.5) * 80.0
        val startupScore = if (health.averageStartupMs <= 0L) {
            0.0
        } else {
            ((2_000L - health.averageStartupMs) / 350.0).coerceIn(-22.0, 5.0)
        }
        val stableMinutes = health.stableWatchMs / 60_000.0
        val stableWatchBonus = min(30.0, stableMinutes * 0.75)
        val bufferPenalty = (health.bufferRatioEwma ?: 0.0).coerceIn(0.0, 1.0) * 120.0
        val fatalPenalty = min(health.fatalErrorCount, 3) * 18.0
        val repeatedFailurePenalty = min(health.consecutiveFailures, 5) * 9.0
        val quickExitPenalty = min(health.quickExitCount, 4) * 6.0
        val lastActivity = maxOf(
            health.lastUpdatedAt,
            health.lastSuccessAt,
            health.lastFailureAt,
            health.lastWatchAt,
        )
        val ageMs = (now - lastActivity).coerceAtLeast(0L)
        val decay = 0.5.pow(ageMs.toDouble() / decayHalfLifeMs)

        val evidence = successScore + startupScore + stableWatchBonus - bufferPenalty -
            fatalPenalty - repeatedFailurePenalty - quickExitPenalty
        val score = 50.0 + qualityBonus + evidence * decay
        return if (recentBufferPressure(health, now)) min(46.0, score) else score
    }

    internal fun cooldownDurationMs(consecutiveFailures: Int): Long {
        if (consecutiveFailures <= 0) return 0L
        val multiplier = 1L shl (consecutiveFailures - 1).coerceAtMost(4)
        return (initialCooldownMs * multiplier).coerceAtMost(maxCooldownMs)
    }

    internal fun shouldAutoSwitch(
        currentScore: Double,
        candidateScore: Double,
        currentUnavailable: Boolean = false,
    ): Boolean = currentUnavailable || candidateScore >= currentScore + switchScoreMargin

    internal fun learnedMode(health: IptvRouteHealth?): IptvPlaybackMode? = health?.preferredPlaybackMode
        ?.let { value -> runCatching { IptvPlaybackMode.valueOf(value) }.getOrNull() }

    // Keep the learned decoder for this exact path. A fresh, automatic live HLS
    // session on current Android can use Media3's fragment buffer immediately.
    internal fun initialLiveMode(
        health: IptvRouteHealth?,
        automaticHls: Boolean,
        userChosePlayer: Boolean,
        sdk: Int,
        previousAttempt: IptvPlaybackMode? = null,
    ): IptvPlaybackMode? {
        if (userChosePlayer) return null
        val learned = learnedMode(health)
        if (!automaticHls || sdk < 26) return learned
        return when {
            previousAttempt == null -> learned ?: IptvPlaybackMode.MEDIA3
            // If a learned mode already failed this pass, give the other engine a turn.
            previousAttempt == IptvPlaybackMode.MEDIA3 -> IptvPlaybackMode.IJK
            else -> IptvPlaybackMode.MEDIA3
        }
    }

    @Synchronized
    fun preferredPlaybackMode(url: String): IptvPlaybackMode? = learnedMode(read()[url])

    @Synchronized
    fun preferredPlaybackMode(
        routeUrl: String,
        transportId: String,
        networkScope: IptvNetworkScope? = null,
    ): IptvPlaybackMode? = learnedMode(candidateHealth(read(), routeUrl, transportId, networkScope))

    @Synchronized
    internal fun healthFor(url: String): IptvRouteHealth? = read()[url]

    @Synchronized
    internal fun healthFor(
        routeUrl: String,
        transportId: String,
        networkScope: IptvNetworkScope? = null,
    ): IptvRouteHealth? = candidateHealth(read(), routeUrl, transportId, networkScope)

    @Synchronized
    fun markSuccess(
        url: String,
        startupMs: Long,
        playbackMode: IptvPlaybackMode? = null,
        legacyKey: String? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        val health = read()
        val previous = previousHealthForWrite(health, url, legacyKey)
        removeMigratedLegacyHealth(health, legacyKey)
        val sample = startupMs.coerceIn(100, 60_000)
        val average = if (previous.successCount == 0 || previous.averageStartupMs == 0L) {
            sample
        } else {
            (previous.averageStartupMs * 0.72 + sample * 0.28).roundToLong()
        }
        health[url] = previous.copy(
            successCount = previous.successCount + 1,
            consecutiveFailures = 0,
            averageStartupMs = average,
            lastSuccessAt = now,
            preferredPlaybackMode = playbackMode?.name ?: previous.preferredPlaybackMode,
            successEwma = ewma(previous.successEwma, 1.0),
            lastUpdatedAt = now,
        )
        write(trim(health))
    }

    @Synchronized
    fun markFailure(
        url: String,
        legacyKey: String? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        val health = read()
        val previous = previousHealthForWrite(health, url, legacyKey)
        removeMigratedLegacyHealth(health, legacyKey)
        val consecutiveFailures = previous.consecutiveFailures + 1
        health[url] = previous.copy(
            failureCount = previous.failureCount + 1,
            consecutiveFailures = consecutiveFailures,
            lastFailureAt = now,
            preferredPlaybackMode = previous.preferredPlaybackMode.takeIf {
                consecutiveFailures < 2
            },
            successEwma = ewma(previous.successEwma, 0.0),
            fatalErrorCount = previous.fatalErrorCount + 1,
            lastUpdatedAt = now,
        )
        write(trim(health))
    }

    @Synchronized
    fun markDegraded(
        url: String,
        reason: String,
        playbackMode: IptvPlaybackMode? = null,
        legacyKey: String? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        val health = read()
        val previous = previousHealthForWrite(health, url, legacyKey)
        removeMigratedLegacyHealth(health, legacyKey)
        val ratio = reason.substringAfter("buffer-ratio:", "")
            .toDoubleOrNull()
            ?.coerceIn(0.0, 1.0)
        health[url] = previous.copy(
            failureCount = previous.failureCount + 1,
            consecutiveFailures = previous.consecutiveFailures + 1,
            lastFailureAt = now,
            // This callback is reached only after the bounded same-route engine fallback
            // is exhausted. Forget only this candidate's stale engine preference so the
            // next pass can start from the normal 4K Media3 policy.
            preferredPlaybackMode = preferredPlaybackModeAfterDegradation(
                previous.preferredPlaybackMode,
                reason,
            ),
            successEwma = ewma(previous.successEwma, 0.25),
            bufferRatioEwma = ratio?.let { ewma(previous.bufferRatioEwma, it) }
                ?: previous.bufferRatioEwma,
            lastBufferIssueAt = if (isBufferingIssue(reason)) now else previous.lastBufferIssueAt,
            lastBufferIssueMode = if (isBufferingIssue(reason)) {
                playbackMode?.name
            } else {
                previous.lastBufferIssueMode
            },
            stableWatchSinceBufferIssueMs = if (isBufferingIssue(reason)) 0L else {
                previous.stableWatchSinceBufferIssueMs
            },
            lastUpdatedAt = now,
        )
        write(trim(health))
    }

    /**
     * 即使同線重載尚未計作一次失敗，都先記低真實重緩衝經驗，
     * 令下一個 physical player session 可以立即採用穩定緩衝檔。
     */
    @Synchronized
    fun markBufferingIssue(
        url: String,
        reason: String,
        playbackMode: IptvPlaybackMode? = null,
        legacyKey: String? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        if (!isBufferingIssue(reason)) return
        val health = read()
        val previous = previousHealthForWrite(health, url, legacyKey)
        removeMigratedLegacyHealth(health, legacyKey)
        health[url] = previous.copy(
            lastBufferIssueAt = now,
            lastBufferIssueMode = playbackMode?.name,
            stableWatchSinceBufferIssueMs = 0L,
            lastUpdatedAt = now,
        )
        write(trim(health))
    }

    // Apply the same EWMA weight to each full minute of uninterrupted
    // playback. Exit credits must not count an additional healthy window.
    internal fun recoveredBufferRatio(previous: Double?, watchedMs: Long, continuousMs: Long): Double? =
        if (previous != null && watchedMs >= 60_000L && continuousMs >= 60_000L) {
            ewma(previous, 0.0)
        } else previous

    @Synchronized
    fun markStableWatch(
        url: String,
        watchedMs: Long,
        playbackMode: IptvPlaybackMode? = null,
        continuousHealthyMs: Long = 0L,
        legacyKey: String? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        if (watchedMs <= 0L) return
        val health = read()
        val previous = previousHealthForWrite(health, url, legacyKey)
        removeMigratedLegacyHealth(health, legacyKey)
        val sample = watchedMs.coerceAtMost(30 * 60 * 1000L)
        val recoveredQuickExits = (sample / (2 * 60 * 1000L)).toInt().coerceAtLeast(1)
        // A working alternate decoder rehabilitates this route too. A picture
        // followed by silence must never clear a recent stall.
        val recoveredAfterBufferIssue = previous.lastBufferIssueAt > 0L &&
            (previous.lastBufferIssueMode == playbackMode?.name || continuousHealthyMs >= 60_000L)
        health[url] = previous.copy(
            stableWatchMs = (previous.stableWatchMs + sample).coerceAtMost(maxLearnedWatchMs),
            bufferRatioEwma = recoveredBufferRatio(previous.bufferRatioEwma, sample, continuousHealthyMs),
            quickExitCount = (previous.quickExitCount - recoveredQuickExits).coerceAtLeast(0),
            lastSuccessAt = maxOf(previous.lastSuccessAt, now),
            lastWatchAt = now,
            lastStableAt = if (continuousHealthyMs >= 60_000L) now else previous.lastStableAt,
            fatalErrorCount = if (continuousHealthyMs >= 60_000L) {
                (previous.fatalErrorCount - 1).coerceAtLeast(0)
            } else previous.fatalErrorCount,
            preferredPlaybackMode = playbackMode?.name ?: previous.preferredPlaybackMode,
            stableWatchSinceBufferIssueMs = if (recoveredAfterBufferIssue) {
                (previous.stableWatchSinceBufferIssueMs + sample)
                    .coerceAtMost(BUFFER_ISSUE_RECOVERY_WATCH_MS)
            } else {
                previous.stableWatchSinceBufferIssueMs
            },
            lastUpdatedAt = now,
        )
        write(trim(health))
    }

    @Synchronized
    fun markQuickExit(
        url: String,
        legacyKey: String? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        val health = read()
        val previous = previousHealthForWrite(health, url, legacyKey)
        removeMigratedLegacyHealth(health, legacyKey)
        health[url] = previous.copy(
            quickExitCount = (previous.quickExitCount + 1).coerceAtMost(10),
            lastWatchAt = now,
            lastUpdatedAt = now,
        )
        write(trim(health))
    }

    internal fun isCoolingDown(health: IptvRouteHealth?, now: Long): Boolean {
        if (health == null || health.consecutiveFailures == 0) return false
        if (health.lastSuccessAt > health.lastFailureAt) return false
        val duration = cooldownDurationMs(health.consecutiveFailures)
        return now < health.lastFailureAt + duration
    }

    private fun ewma(previous: Double?, sample: Double): Double =
        previous?.let { it * 0.72 + sample * 0.28 } ?: sample

    private const val DIRECT_TRANSPORT_ID = "direct"

    private fun read(): MutableMap<String, IptvRouteHealth> = try {
        val json = SP.getString(key, "{}")
        val health = gson.fromJson<MutableMap<String, IptvRouteHealth>>(json, mapType)
            ?: mutableMapOf()
        if (SP.getString(playbackProfileKey, "") != playbackProfile) {
            health.entries.forEach { entry ->
                entry.setValue(entry.value.copy(preferredPlaybackMode = null))
            }
            write(health)
            SP.putString(playbackProfileKey, playbackProfile)
        }
        health
    } catch (_: Exception) {
        mutableMapOf()
    }

    private fun write(value: Map<String, IptvRouteHealth>) {
        SP.putString(key, gson.toJson(value))
    }

    private fun trim(value: MutableMap<String, IptvRouteHealth>): Map<String, IptvRouteHealth> {
        if (value.size <= maxEntries) return value
        return value.entries
            .sortedByDescending {
                maxOf(it.value.lastSuccessAt, it.value.lastFailureAt, it.value.lastWatchAt)
            }
            .take(maxEntries)
            .associate { it.toPair() }
    }
}
