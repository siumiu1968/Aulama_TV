package top.yogiczy.mytv.tv.ui.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yogiczy.mytv.core.data.entities.channel.ChannelQuality
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute
import top.yogiczy.mytv.tv.account.NOW_NEWS_ENTRY

class IptvRouteHealthStoreTest {
    private val now = 10_000_000L

    @Test fun refreshableNewsBreaksOnlyAnUntriedRelayTie() {
        val store = IptvRouteHealthStore
        val routes = listOf("other", NOW_NEWS_ENTRY).mapIndexed { i, url ->
            route(url, ChannelQuality.FULL_HD, i)
        }
        val ids = listOf("direct", "hk_relay")
        val wifi = IptvNetworkScope.WIFI
        val news = store.scopedCandidateKey(NOW_NEWS_ENTRY, "hk_relay", wifi)
        val other = store.scopedCandidateKey("other", "hk_relay", wifi)
        fun order(records: Map<String, IptvRouteHealth>, transports: List<String> = ids) =
            store.rankedIndices(routes, records, now, transportIds = transports, networkScope = wifi)
        assertEquals(listOf(1, 0), order(emptyMap()))
        assertEquals(listOf(0, 1), order(emptyMap(), listOf("direct")))
        assertEquals(listOf(0, 1), order(mapOf(other to successfulHealth(3, 900))))
        assertEquals(listOf(0, 1), order(mapOf(news to IptvRouteHealth(failureCount = 1, lastFailureAt = now))))
        assertEquals(listOf(0, 1), mergeRouteAttemptOrder(routes, listOf("other"), order(emptyMap()), null))
        assertEquals(listOf(0, 1), mergeRouteAttemptOrder(routes, emptyList(), order(emptyMap()), 0))
    }

    @Test fun anUnavailablePathDoesNotCancelAConfirmedShortageElsewhere() {
        val store = IptvRouteHealthStore
        val wifi = IptvNetworkScope.WIFI
        val ids = listOf("direct", "hk_relay", "jp_relay", "sg_relay")
        val routes = listOf(route("limited", ChannelQuality.FULL_HD, 0), route("spare", ChannelQuality.FULL_HD, 1))
        val slow = store.withSupply(successfulHealth(3, 700), 0.44, now)
        val unavailable = IptvRouteHealth(consecutiveFailures = 1, lastFailureAt = now)
        fun first(vararg records: IptvRouteHealth, at: Long = now) = store.rankedIndices(
            routes, ids.zip(records.asList()).associate { (id, record) ->
                store.scopedCandidateKey(routes[0].url, id, wifi) to record
            }, at, transportIds = ids, networkScope = wifi,
        ).first()

        assertEquals(1, first(slow, unavailable))
        assertEquals(1, first(unavailable, slow))
        assertEquals(0, first(slow, unavailable, successfulHealth(1, 900)))
        assertEquals(0, first(slow, unavailable, at = now + store.cooldownDurationMs(1)))
        // When the only tried path is cooling, the existing cooldown rule still applies.
        assertEquals(1, first(unavailable))
        assertEquals(0, first(unavailable, IptvRouteHealth()))
        assertEquals(0, first(slow))
    }

    @Test fun untestedRegionsDoNotHideAConfirmedSupplyShortageOnTheCurrentNetwork() {
        val store = IptvRouteHealthStore
        val wifi = IptvNetworkScope.WIFI
        val ids = listOf("direct", "hk_relay", "jp_relay", "sg_relay")
        val routes = listOf(route("slow", ChannelQuality.FULL_HD, 0), route("other", ChannelQuality.FULL_HD, 1))
        val direct = store.scopedCandidateKey("slow", "direct", wifi)
        val hk = store.scopedCandidateKey("slow", "hk_relay", wifi)
        val slow = store.withSupply(successfulHealth(4, 700), .42, now)
        val failed = slow.copy(lastFailedBufferAt = now, lastFailureAt = now, lastBufferIssueAt = now)
        val both = mapOf(direct to slow, hk to slow)
        fun order(records: Map<String, IptvRouteHealth>, time: Long = now, scope: IptvNetworkScope = wifi) =
            store.rankedIndices(routes, records, time, transportIds = ids, networkScope = scope)
        assertEquals(listOf(1, 0), order(both))
        assertEquals(listOf(1, 0), order(mapOf(hk to failed)))
        assertEquals(listOf(0, 1), order(mapOf(hk to slow)))
        assertEquals(listOf(0, 1), order(both + (hk to successfulHealth(2, 900))))
        assertEquals(listOf(0, 1), order(both, scope = IptvNetworkScope.VPN))
        assertEquals(listOf(0, 1), order(both, now + BUFFER_ISSUE_PROFILE_EXPIRY_MS + 1))
        assertEquals(listOf(0, 1), order(mapOf(store.candidateKey("slow", "direct") to failed)))
    }

    @Test
    fun untestedDirectIsOnlyTriedForHttpsHdDuringAPairedOutage() {
        val store = IptvRouteHealthStore
        val wifi = IptvNetworkScope.WIFI
        val ids = listOf("direct", "hk_relay", "jp_relay")
        val hd = route("https://example.test/live", ChannelQuality.FULL_HD, 0)
        val failed = IptvRouteHealth(lastFailureAt = now - 2_000, lastBufferIssueAt = now - 2_000)
        val stalled = ids.drop(1).associate { store.scopedCandidateKey(hd.url, it, wifi) to failed }
        val key = store.scopedCandidateKey(hd.url, "direct", wifi)
        fun trial(r: ChannelRoute = hd, records: Map<String, IptvRouteHealth> = stalled, t: Long = now) =
            store.tryDirectDuringRelayOutage(r, ids, records, wifi, t)
        assertTrue(trial())
        assertFalse(trial(records = stalled + (key to IptvRouteHealth(lastFailureAt = now))))
        assertFalse(trial(records = stalled - stalled.keys.first()))
        assertFalse(trial(t = now + 600_000L))
        assertFalse(trial(route(hd.url, ChannelQuality.UHD_4K, 0)))
        assertFalse(store.tryDirectDuringRelayOutage(hd, ids, stalled, IptvNetworkScope.UNKNOWN, now))
        assertFalse(store.tryDirectDuringRelayOutage(hd, ids.drop(1), stalled, wifi, now))
    }

    @Test
    fun directRescueRequiresTwoRegionalStallsAndAHealthyStartHere() {
        val store = IptvRouteHealthStore
        val wifi = IptvNetworkScope.WIFI
        val ids = listOf("hk_relay", "jp_relay", "direct")
        val routes = listOf(route("main", ChannelQuality.FULL_HD, 0), route("backup", ChannelQuality.FULL_HD, 1))
        val failed = IptvRouteHealth(lastFailureAt = now - 2_000, lastBufferIssueAt = now - 2_000)
        val direct = IptvRouteHealth(successCount = 1, lastSuccessAt = now - 7_000, averageStartupMs = 2_000)
        val records = routes.flatMap { route ->
            ids.take(2).map { id -> store.scopedCandidateKey(route.url, id, wifi) to failed }
        }.toMap()
        val key = store.scopedCandidateKey("backup", "direct", wifi)
        val healthy = records + (key to direct)
        fun choose(history: Map<String, IptvRouteHealth>, t: Long = now) =
            store.prefersStableDirect(routes.last(), ids, history, wifi, true, t)
        assertTrue(choose(healthy))
        assertFalse(choose(records))
        assertFalse(choose(healthy - store.scopedCandidateKey("backup", "jp_relay", wifi)))
        assertFalse(choose(healthy, now + BUFFER_ISSUE_PROFILE_EXPIRY_MS))
        assertFalse(choose(healthy + (key to direct.copy(lastFailureAt = now))))
        assertFalse(choose(healthy + (key to direct.copy(lastBufferIssueAt = now))))
        assertFalse(choose(healthy + (key to direct.copy(averageStartupMs = 8_000))))
        assertFalse(store.prefersStableDirect(routes.last(), ids, healthy, IptvNetworkScope.VPN, true, now))
        assertFalse(store.prefersStableDirect(routes.last(), ids.take(2), healthy, wifi, true, now))
        val order = listOf(0, 1)
        assertEquals(listOf(1, 0), store.recoveredLiveOrder(routes, order, true, ids, healthy, wifi, now))
        assertEquals(order, store.recoveredLiveOrder(routes, order, false, ids, healthy, wifi, now))
    }

    @Test
    fun repeatedRelayStallsSurviveAQuickRestartAndLaterStartupTimeout() {
        val store = IptvRouteHealthStore
        val wifi = IptvNetworkScope.WIFI
        val ids = listOf("direct", "hk_relay", "jp_relay")
        val routes = listOf(route("star", ChannelQuality.UHD_4K, 0), route("hd", ChannelQuality.FULL_HD, 1))
        val failed = successfulHealth(5, 780L).copy(
            failureCount = 2, lastFailureAt = now - 20_000L, lastBufferIssueAt = now - 20_000L,
        )
        val timeout = failed.copy(lastFailureAt = now, lastFailedBufferAt = store.failedBufferAt(failed))
        val original = listOf(0, 1)
        // Check after the ten-minute fast-backup window. Within that window
        // a quick HD start alone is sufficient during repeated paired stalls.
        val later = now + 660_000L
        fun order(
            second: IptvRouteHealth, stableAt: Long = now - 240_000L,
            automatic: Boolean = true, time: Long = later,
        ) =
            store.recoveredLiveOrder(routes, original, automatic, ids, mapOf(
                store.scopedCandidateKey("star", "hk_relay", wifi) to failed,
                store.scopedCandidateKey("star", "jp_relay", wifi) to second,
                store.scopedCandidateKey("hd", "direct", wifi) to successfulHealth(4, 950L).copy(lastStableAt = stableAt),
            ), wifi, time)
        assertEquals(listOf(1, 0), order(timeout, stableAt = 0L, time = now))
        assertEquals(listOf(1, 0), order(timeout))
        assertEquals(original, order(timeout, automatic = false))
        assertEquals(original, order(timeout, stableAt = 0L))
        assertEquals(original, order(timeout, stableAt = later - BUFFER_ISSUE_PROFILE_EXPIRY_MS - 1L))
        assertEquals(original, order(timeout.copy(lastFailedBufferAt = 0L)))
        assertEquals(original, order(timeout.copy(stableWatchSinceBufferIssueMs = 60_000L)))
    }

    @Test
    fun shortVisitsCannotAddUpToContinuousStallRecovery() {
        val store = IptvRouteHealthStore
        val issue = IptvRouteHealth(lastBufferIssueAt = now - 100_000L, stableWatchSinceBufferIssueMs = 40_000L)
        assertEquals(40_000L, store.recoveryWatchMs(issue, 20_000L, 20_000L))
        assertEquals(100_000L, store.recoveryWatchMs(issue, 60_000L, 60_000L))
    }

    @Test
    fun `fast proven relay breaks a close tie without crossing a direct or stability boundary`() {
        val store = IptvRouteHealthStore
        val wifi = IptvNetworkScope.WIFI
        val ids = listOf("jp_relay", "hk_relay")
        val fast = successfulHealth(6, 900L).copy(lastStableAt = now - 2_000L)
        val slow = fast.copy(averageStartupMs = 3_200L, stableWatchMs = 1_000_000L)
        fun rank(other: IptvRouteHealth, order: List<String> = ids) = store.rankedTransportIds(
            "live", order, mapOf(
                store.scopedCandidateKey("live", ids[0], wifi) to slow,
                store.scopedCandidateKey("live", ids[1], wifi) to other,
                store.scopedCandidateKey("live", "direct", wifi) to slow.copy(stableWatchMs = 600_000L),
            ), ChannelQuality.FULL_HD, true, wifi, now,
        )
        assertEquals(ids.reversed(), rank(fast))
        assertEquals(ids, rank(fast.copy(lastStableAt = 0L)))
        assertEquals(ids, rank(fast.copy(averageStartupMs = 2_700L)))
        assertEquals(ids, rank(fast.copy(lastBufferIssueAt = now)))
        assertEquals(ids, rank(fast.copy(lastFailureAt = now, consecutiveFailures = 1)))
        val directBetween = listOf(ids[0], "direct", ids[1])
        assertEquals(directBetween, rank(fast, directBetween))
    }

    @Test
    fun `only repeated paired stalls can extend a confirmed backup or briefly use a recent fast source`() {
        val store = IptvRouteHealthStore
        val wifi = IptvNetworkScope.WIFI
        val routes = listOf(route("star", ChannelQuality.UHD_4K, 0), route("hd", ChannelQuality.FULL_HD, 1))
        val ids = listOf("direct", "hk_relay", "jp_relay")
        val bad = IptvRouteHealth(failureCount = 2, lastFailureAt = now - 80_000L, lastBufferIssueAt = now - 80_000L)
        val good = successfulHealth(3, 1_100L).copy(lastStableAt = now)
        val original = listOf(0, 1)
        val fallback = listOf(1, 0)
        fun order(
            backup: IptvRouteHealth = good, second: IptvRouteHealth = bad,
            time: Long = now, network: IptvNetworkScope = wifi, manual: Boolean = false,
        ) = store.recoveredLiveOrder(routes, original, !manual, ids, mapOf(
            store.scopedCandidateKey("star", "hk_relay", wifi) to bad,
            store.scopedCandidateKey("star", "jp_relay", wifi) to second,
            store.scopedCandidateKey("hd", "direct", wifi) to backup,
        ), network, time)
        val later = now + 3_600_000L
        assertEquals(fallback, order(time = later))
        assertEquals(original, order(time = now + 7_200_000L))
        assertEquals(original, order(second = bad.copy(failureCount = 1), time = later))
        assertEquals(original, order(second = bad.copy(stableWatchSinceBufferIssueMs = 60_000L)))
        assertEquals(original, order(second = bad.copy(lastFailureAt = now - 900_000L, lastBufferIssueAt = now - 900_000L)))
        assertEquals(original, order(network = IptvNetworkScope.ETHERNET))
        assertEquals(original, order(manual = true))
        val short = good.copy(lastStableAt = 0L)
        assertEquals(fallback, order(short))
        assertEquals(original, order(short, time = later))
        assertEquals(original, order(short.copy(lastBufferIssueAt = now)))
        assertEquals(original, order(short.copy(lastFailureAt = now)))
        assertEquals(original, order(short.copy(averageStartupMs = 6_000L)))
    }

    @Test
    fun `resume a proven recovery temporarily without moving a manual selection`() {
        val store = IptvRouteHealthStore
        val wifi = IptvNetworkScope.WIFI
        val routes = listOf(route("star", ChannelQuality.UHD_4K, 0), route("hd", ChannelQuality.FULL_HD, 1))
        val ids = listOf("direct", "hk_relay", "jp_relay")
        val failed = IptvRouteHealth(lastFailureAt = now - 90_000L, lastBufferIssueAt = now - 90_000L)
        val records = ids.drop(1).associate { store.scopedCandidateKey("star", it, wifi) to failed }
        val original = listOf(0, 1)
        fun order(stableAt: Long, automatic: Boolean = true, time: Long = now) = store.recoveredLiveOrder(
            routes, original, automatic, ids,
            records + (store.scopedCandidateKey("hd", "direct", wifi) to
                successfulHealth(2, 500L).copy(lastStableAt = stableAt)),
            wifi, time,
        )
        assertEquals(listOf(1, 0), order(now))
        assertEquals(original, order(now, automatic = false))
        assertEquals(original, order(now - 100_000L))
        assertEquals(original, order(0L))
        assertEquals(original, order(now, time = now + 600_000L))
    }

    @Test
    fun `multiple regions failing demotes the source without poisoning other networks`() {
        val ids = listOf("direct", "hk_relay", "jp_relay", "sg_relay")
        val wifi = IptvNetworkScope.WIFI
        val store = IptvRouteHealthStore
        fun key(id: String) = store.scopedCandidateKey("original", id, wifi)
        val bad = successfulHealth(10, 500).copy(
            lastBufferIssueAt = now - 2_000L, lastFailureAt = now - 2_000L, consecutiveFailures = 1,
        )
        val previous = successfulHealth(12, 700)
        val records = mapOf(key("hk_relay") to bad, key("jp_relay") to bad, key("direct") to previous)
        val routes = listOf(route("original", ChannelQuality.FULL_HD, 0), route("other", ChannelQuality.FULL_HD, 1))
        assertTrue(store.relayPairStalled("original", ids, records, wifi, now))
        assertEquals(listOf(1, 0), store.rankedIndices(routes, records, now, true, ids, wifi))
        assertEquals(listOf(0, 1), store.rankedIndices(routes, records, now, true, ids, IptvNetworkScope.ETHERNET))
        assertFalse(store.relayPairStalled("original", ids, records, wifi, now + 300_000L))
        assertFalse(store.relayPairStalled("original", ids, records, null, now))
        assertFalse(store.relayPairStalled("original", listOf("hk_relay", "hk_relay"), records, wifi, now))
        assertFalse(store.relayPairStalled("original", ids, records + (
            key("direct") to previous.copy(lastStableAt = now - 100L)
        ), wifi, now))
        assertFalse(store.relayPairStalled("original", ids, records + (
            key("jp_relay") to bad.copy(stableWatchSinceBufferIssueMs = 60_000L)
        ), wifi, now))
        assertFalse(store.relayPairStalled("original", ids, records + (
            key("jp_relay") to bad.copy(lastFailureAt = 0L)
        ), wifi, now))
        assertFalse(store.relayPairStalled("original", ids, mapOf(
            key("hk_relay") to bad, key("direct") to bad, store.candidateKey("original", "jp_relay") to bad,
        ), wifi, now))
    }

    @Test
    fun `recent stable Japan relay is tried before an old direct success`() {
        val url = "https://example.test/news.m3u8"
        val health = mapOf(
            IptvRouteHealthStore.candidateKey(url, "direct") to successfulHealth(20, 500),
            IptvRouteHealthStore.candidateKey(url, "jp_relay") to successfulHealth(2, 1_500).copy(
                lastStableAt = now - 1_000L,
            ),
        )
        assertEquals(
            listOf("jp_relay", "direct", "hk_relay"),
            IptvRouteHealthStore.rankedTransportIds(
                url, listOf("direct", "hk_relay", "jp_relay"), health,
                ChannelQuality.FULL_HD, true, now = now,
            ),
        )
    }

    @Test
    fun `a new failure removes the recent stable relay advantage`() {
        val url = "https://example.test/news.m3u8"
        val health = mapOf(
            IptvRouteHealthStore.candidateKey(url, "jp_relay") to successfulHealth(2, 800).copy(
                lastStableAt = now - 5_000L,
                lastSuccessAt = now - 5_000L,
                lastFailureAt = now - 1_000L,
                consecutiveFailures = 1,
            ),
        )
        assertEquals(
            listOf("direct", "jp_relay"),
            IptvRouteHealthStore.rankedTransportIds(
                url, listOf("jp_relay", "direct"), health,
                ChannelQuality.FULL_HD, true, now = now,
            ),
        )
    }

    @Test
    fun `old or briefly connected sessions do not count as recent stable playback`() {
        val clock = 172_800_000L
        assertFalse(IptvRouteHealthStore.hasRecentStableSuccess(
            successfulHealth(10, 500).copy(lastStableAt = clock - 86_400_001L), clock,
        ))
        assertFalse(IptvRouteHealthStore.hasRecentStableSuccess(
            successfulHealth(1, 500).copy(lastSuccessAt = clock), clock,
        ))
        assertFalse(IptvRouteHealthStore.hasRecentStableSuccess(
            successfulHealth(3, 500).copy(lastStableAt = clock - 1_000L, bufferRatioEwma = 0.4), clock,
        ))
    }

    @Test
    fun `recent stable source outranks an untried higher resolution source`() {
        val routes = listOf(
            route("untried", ChannelQuality.FULL_HD, 0),
            route("stable", ChannelQuality.HD, 1),
        )
        val health = mapOf("stable" to successfulHealth(1, 1_000).copy(lastStableAt = now - 1_000L))
        assertEquals(listOf(1, 0), IptvRouteHealthStore.rankedIndices(routes, health, now))
    }

    @Test
    fun `recent real buffering outweighs advertised resolution`() {
        val routes = listOf(
            route("stuttering-1080", ChannelQuality.FULL_HD, 0),
            route("stable-720", ChannelQuality.HD, 1),
        )
        val health = mapOf(
            "stuttering-1080" to successfulHealth(20, 500).copy(
                bufferRatioEwma = 0.45,
                lastUpdatedAt = now,
            ),
            "stable-720" to successfulHealth(20, 800),
        )
        assertEquals(listOf(1, 0), IptvRouteHealthStore.rankedIndices(routes, health, now))
    }

    @Test
    fun `exhausted first frame timeout forgets only the learned player mode`() {
        assertNull(preferredPlaybackModeAfterDegradation("IJK", "first-frame-timeout"))
        assertEquals(
            "IJK",
            preferredPlaybackModeAfterDegradation("IJK", "long-rebuffer"),
        )
    }

    @Test
    fun `4K gets a capability bonus only when output supports it`() {
        val routes = listOf(
            route("1080", ChannelQuality.FULL_HD, 0),
            route("4k", ChannelQuality.UHD_4K, 1),
        )
        val health = mapOf(
            "1080" to successfulHealth(successCount = 20, startupMs = 900),
            "4k" to successfulHealth(successCount = 1, startupMs = 4_000),
        )

        assertEquals(listOf(0, 1), IptvRouteHealthStore.rankedIndices(routes, health, now, false))
        assertEquals(
            true,
            IptvRouteHealthStore.performanceScore(
                health["4k"], now, ChannelQuality.UHD_4K, true,
            ) > IptvRouteHealthStore.performanceScore(
                health["4k"], now, ChannelQuality.UHD_4K, false,
            ),
        )
    }

    @Test
    fun `cooling route is placed behind a usable candidate`() {
        val routes = listOf(
            route("4k", ChannelQuality.UHD_4K, 0),
            route("1080", ChannelQuality.FULL_HD, 1),
        )
        val health = mapOf(
            "4k" to IptvRouteHealth(
                failureCount = 1,
                consecutiveFailures = 1,
                lastFailureAt = now - 1_000,
            ),
            "1080" to successfulHealth(successCount = 2, startupMs = 1_500),
        )

        assertEquals(listOf(1, 0), IptvRouteHealthStore.rankedIndices(routes, health, now))
    }

    @Test
    fun `past performance selects the best route and leaves a poor route behind unknown`() {
        val routes = listOf(
            route("unknown", ChannelQuality.FULL_HD, 0),
            route("slow", ChannelQuality.FULL_HD, 1),
            route("fast", ChannelQuality.FULL_HD, 2),
        )
        val health = mapOf(
            "slow" to successfulHealth(successCount = 2, startupMs = 12_000),
            "fast" to successfulHealth(successCount = 4, startupMs = 1_200),
        )

        assertEquals(listOf(2, 0, 1), IptvRouteHealthStore.rankedIndices(routes, health, now))
    }

    @Test
    fun `substantially more stable 720 route outranks slow 1080 route`() {
        val routes = listOf(
            route("fast-720", ChannelQuality.HD, 0),
            route("slower-1080", ChannelQuality.FULL_HD, 1),
        )
        val health = mapOf(
            "fast-720" to successfulHealth(successCount = 20, startupMs = 500),
            "slower-1080" to successfulHealth(successCount = 2, startupMs = 3_000),
        )

        assertEquals(listOf(0, 1), IptvRouteHealthStore.rankedIndices(routes, health, now))
    }

    @Test
    fun `unknown routes retain source order`() {
        val routes = listOf(
            route("second", ChannelQuality.FULL_HD, 2),
            route("first", ChannelQuality.FULL_HD, 1),
        )

        assertEquals(listOf(1, 0), IptvRouteHealthStore.rankedIndices(routes, emptyMap(), now))
    }

    @Test
    fun `known stuttering host is not automatically preferred for low startup time`() {
        val stableUrl = "http://stable.example/news.m3u8"
        val stutteringUrl = "http://120.234.44.98/live/news.m3u8"
        val routes = listOf(
            route(stableUrl, ChannelQuality.FULL_HD, 0),
            route(stutteringUrl, ChannelQuality.FULL_HD, 1),
        )
        val health = mapOf(
            stableUrl to successfulHealth(successCount = 2, startupMs = 2_500),
            stutteringUrl to successfulHealth(successCount = 20, startupMs = 200),
        )

        assertEquals(listOf(0, 1), IptvRouteHealthStore.rankedIndices(routes, health, now))
    }

    @Test
    fun `transport health is isolated for the same route`() {
        val routeUrl = "https://example.test/live.m3u8"
        val health = mapOf(
            IptvRouteHealthStore.candidateKey(routeUrl, "hk_relay") to IptvRouteHealth(
                failureCount = 2,
                consecutiveFailures = 2,
                lastFailureAt = now - 1_000L,
            ),
            IptvRouteHealthStore.candidateKey(routeUrl, "jp_relay") to
                successfulHealth(successCount = 8, startupMs = 1_100L),
        )

        assertEquals(
            listOf("jp_relay", "direct", "hk_relay"),
            IptvRouteHealthStore.rankedTransportIds(
                routeUrl = routeUrl,
                orderedTransportIds = listOf("hk_relay", "jp_relay", "direct"),
                health = health,
                quality = ChannelQuality.FULL_HD,
                supports4k = true,
                now = now,
            ),
        )
    }

    @Test
    fun `unknown transports retain server order`() {
        assertEquals(
            listOf("hk_relay", "jp_relay", "direct"),
            IptvRouteHealthStore.rankedTransportIds(
                routeUrl = "https://example.test/live.m3u8",
                orderedTransportIds = listOf("hk_relay", "jp_relay", "direct"),
                health = emptyMap(),
                quality = ChannelQuality.FULL_HD,
                supports4k = true,
                now = now,
            ),
        )
    }

    @Test
    fun `route ranking uses its best available transport`() {
        val fastViaJapan = "https://example.test/a.m3u8"
        val failedEverywhere = "https://example.test/b.m3u8"
        val routes = listOf(
            route(failedEverywhere, ChannelQuality.FULL_HD, 0),
            route(fastViaJapan, ChannelQuality.FULL_HD, 1),
        )
        val health = mapOf(
            IptvRouteHealthStore.candidateKey(failedEverywhere, "hk_relay") to
                IptvRouteHealth(consecutiveFailures = 1, lastFailureAt = now - 1_000L),
            IptvRouteHealthStore.candidateKey(failedEverywhere, "jp_relay") to
                IptvRouteHealth(consecutiveFailures = 1, lastFailureAt = now - 1_000L),
            IptvRouteHealthStore.candidateKey(fastViaJapan, "jp_relay") to
                successfulHealth(successCount = 5, startupMs = 900L),
        )

        assertEquals(
            listOf(1, 0),
            IptvRouteHealthStore.rankedIndices(
                routes = routes,
                health = health,
                now = now,
                transportIds = listOf("hk_relay", "jp_relay"),
            ),
        )
    }

    @Test
    fun `long stable viewing raises route score within the same quality`() {
        val routes = listOf(
            route("brief", ChannelQuality.FULL_HD, 0),
            route("long", ChannelQuality.FULL_HD, 1),
        )
        val health = mapOf(
            "brief" to successfulHealth(successCount = 2, startupMs = 900),
            "long" to successfulHealth(successCount = 2, startupMs = 1_200).copy(
                stableWatchMs = 35 * 60 * 1000L,
            ),
        )

        assertEquals(listOf(1, 0), IptvRouteHealthStore.rankedIndices(routes, health, now))
    }

    @Test
    fun `repeated quick exits lower route score without forcing cooldown`() {
        val stable = successfulHealth(successCount = 2, startupMs = 1_200)
        val abandoned = stable.copy(quickExitCount = 3)

        assertEquals(
            true,
            IptvRouteHealthStore.performanceScore(stable, now) >
                IptvRouteHealthStore.performanceScore(abandoned, now),
        )
    }

    @Test
    fun `failure cooldown starts at two minutes and caps at thirty`() {
        assertEquals(2 * 60 * 1000L, IptvRouteHealthStore.cooldownDurationMs(1))
        assertEquals(4 * 60 * 1000L, IptvRouteHealthStore.cooldownDurationMs(2))
        assertEquals(30 * 60 * 1000L, IptvRouteHealthStore.cooldownDurationMs(8))
    }

    @Test
    fun `seven day decay moves learned evidence toward neutral`() {
        val health = successfulHealth(successCount = 12, startupMs = 600).copy(
            successEwma = 0.95,
            stableWatchMs = 60 * 60 * 1000L,
            lastUpdatedAt = now,
        )
        val fresh = IptvRouteHealthStore.performanceScore(health, now)
        val old = IptvRouteHealthStore.performanceScore(health, now + 28L * 24 * 60 * 60 * 1000)

        assertTrue(fresh > old)
        assertTrue(kotlin.math.abs(old - 50.0) < kotlin.math.abs(fresh - 50.0))
    }

    @Test
    fun `automatic switch requires twenty point advantage unless current is unavailable`() {
        assertEquals(false, IptvRouteHealthStore.shouldAutoSwitch(50.0, 69.9))
        assertEquals(true, IptvRouteHealthStore.shouldAutoSwitch(50.0, 70.0))
        assertEquals(true, IptvRouteHealthStore.shouldAutoSwitch(90.0, 10.0, true))
    }

    @Test
    fun coldOrVerySlowUhdStartsBehindHdUntilPlaybackProvesItself() {
        val routes = listOf(
            route("4k", ChannelQuality.UHD_4K, 0),
            route("720", ChannelQuality.HD, 1),
            route("1080", ChannelQuality.FULL_HD, 2),
        )
        fun order(records: Map<String, IptvRouteHealth>) =
            IptvRouteHealthStore.rankedIndices(routes, records, now, supports4k = true)
        val slow = successfulHealth(8, 12_000)
        assertEquals(listOf(2, 1, 0), order(emptyMap()))
        assertEquals(listOf(2, 1, 0), order(mapOf("4k" to slow)))
        assertEquals(0, order(mapOf("4k" to slow.copy(lastStableAt = now - 1000))).first())
        assertEquals(0, order(mapOf("4k" to successfulHealth(1, 3000))).first())
        val failed = IptvRouteHealth(lastFailureAt = now - 1000, consecutiveFailures = 1, failureCount = 1)
        assertEquals(0, order(mapOf("720" to failed, "1080" to failed)).first())
    }

    @Test
    fun stableDirectCanSkipTheRelayWaitOnlyOnTheMatchingNetwork() {
        val route = route("https://example.test/news", ChannelQuality.FULL_HD, 0)
        val wifi = IptvNetworkScope.WIFI
        val ids = listOf("direct", "hk_relay")
        fun wins(records: Map<String, IptvRouteHealth>, network: IptvNetworkScope = wifi) =
            IptvRouteHealthStore.prefersStableDirect(route, ids, records, network, true, now)
        val direct = IptvRouteHealthStore.scopedCandidateKey(route.url, "direct", wifi)
        val hk = IptvRouteHealthStore.scopedCandidateKey(route.url, "hk_relay", wifi)
        val brief = successfulHealth(2, 1200)
        val stable = brief.copy(lastStableAt = now - 1000)
        assertFalse(wins(emptyMap()))
        assertFalse(wins(mapOf(direct to brief)))
        assertTrue(wins(mapOf(direct to stable, hk to brief)))
        assertFalse(wins(mapOf(direct to stable), IptvNetworkScope.VPN))
        assertFalse(wins(mapOf(direct to stable, hk to stable.copy(successCount = 50, averageStartupMs = 100))))
        assertFalse(wins(mapOf(direct to stable.copy(lastBufferIssueAt = now - 500))))
    }

    @Test
    fun cachedDecoderAndVersionThreeKeysStayCompatible() {
        val url = "https://example.test/news.m3u8"
        val expected = java.security.MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
        assertEquals("v3|wifi|direct|$expected",
            IptvRouteHealthStore.scopedCandidateKey(url, "direct", IptvNetworkScope.WIFI))
        assertEquals(IptvPlaybackMode.IJK, IptvRouteHealthStore.learnedMode(IptvRouteHealth(preferredPlaybackMode = "IJK")))
        assertNull(IptvRouteHealthStore.learnedMode(IptvRouteHealth(preferredPlaybackMode = "old")))
        assertNull(IptvRouteHealthStore.learnedMode(null))
    }

    @Test
    fun freshStallsOverrideOldSuccessUntilRecovery() {
        val routes = listOf(route("fast", ChannelQuality.FULL_HD, 0), route("light", ChannelQuality.HD, 1))
        val issue = successfulHealth(60, 600).copy(
            lastStableAt = now - 3_000L, lastBufferIssueAt = now - 500L,
        )
        fun pick(h: IptvRouteHealth) = IptvRouteHealthStore.rankedIndices(routes, mapOf("fast" to h), now).first()
        assertEquals(1, pick(issue))
        assertEquals(0, pick(issue.copy(stableWatchSinceBufferIssueMs = 60_000L)))
        assertEquals(0, pick(issue.copy(lastBufferIssueAt = now - BUFFER_ISSUE_PROFILE_EXPIRY_MS - 1)))
    }

    @Test
    fun adaptiveStartPreservesTheLearnedDecoderAndUserPreferences() {
        val store = IptvRouteHealthStore
        assertEquals(IptvPlaybackMode.MEDIA3, store.initialLiveMode(null, true, false, 34))
        assertEquals(IptvPlaybackMode.MEDIA3, store.initialLiveMode(null, true, false, 34, previousAttempt = IptvPlaybackMode.IJK))
        assertEquals(IptvPlaybackMode.IJK, store.initialLiveMode(null, true, false, 34, previousAttempt = IptvPlaybackMode.MEDIA3))
        assertNull(store.initialLiveMode(null, true, true, 34, previousAttempt = IptvPlaybackMode.MEDIA3))
        assertNull(store.initialLiveMode(null, false, false, 34, previousAttempt = IptvPlaybackMode.MEDIA3))
        assertNull(store.initialLiveMode(null, true, true, 34))
        assertNull(store.initialLiveMode(null, false, false, 34))
        assertNull(store.initialLiveMode(null, true, false, 23))
        for (mode in IptvPlaybackMode.values()) {
            val learned = IptvRouteHealth(preferredPlaybackMode = mode.name)
            assertEquals(mode, store.initialLiveMode(learned, true, false, 34))
            assertNull(store.initialLiveMode(learned, true, true, 34))
            assertEquals(IptvPlaybackMode.IJK, store.initialLiveMode(learned, true, false, 34, previousAttempt = IptvPlaybackMode.MEDIA3))
            assertEquals(IptvPlaybackMode.MEDIA3, store.initialLiveMode(learned, true, false, 34, previousAttempt = IptvPlaybackMode.IJK))
        }
    }

    @Test fun sameChannelLearnsDifferentWinnersOnTwoNetworksAndRecoversAfterFailure() {
        val routes = listOf(route("https://example.org/a", ChannelQuality.FULL_HD, 0),
            route("https://example.org/b", ChannelQuality.HD, 1))
        val wifi = IptvNetworkScope.WIFI
        val wired = IptvNetworkScope.ETHERNET
        fun key(i: Int, scope: IptvNetworkScope) =
            IptvRouteHealthStore.scopedCandidateKey(routes[i].url, "direct", scope)
        val stable = successfulHealth(3, 1800).copy(lastStableAt = now - 3_000)
        val history = mutableMapOf(key(1, wifi) to stable, key(0, wired) to stable)
        fun pick(scope: IptvNetworkScope) = IptvRouteHealthStore.rankedIndices(
            routes, history, now, networkScope = scope,
        ).first()
        assertEquals(1, pick(wifi))
        assertEquals(0, pick(wired))
        history[key(1, wifi)] = stable.copy(lastBufferIssueAt = now - 100)
        assertEquals(0, pick(wifi))
        history[key(1, wifi)] = stable.copy(lastBufferIssueAt = now - 70_000, stableWatchSinceBufferIssueMs = 60_000)
        assertEquals(1, pick(wifi))
    }

    @Test fun badBufferHistoryCanRecoverButBriefStartsDoNotEraseIt() {
        val store = IptvRouteHealthStore
        assertNull(store.recoveredBufferRatio(null, 60_000L, 60_000L))
        assertEquals(.20, store.recoveredBufferRatio(.20, 60_000L, 1_500L)!!, .0001)
        assertEquals(.20, store.recoveredBufferRatio(.20, 45_000L, 90_000L)!!, .0001)
        assertEquals(.144, store.recoveredBufferRatio(.20, 60_000L, 60_000L)!!, .0001)
    }

    private fun route(url: String, quality: ChannelQuality, sourceOrder: Int) = ChannelRoute(
        url = url,
        quality = quality,
        sourceOrder = sourceOrder,
    )

    private fun successfulHealth(successCount: Int, startupMs: Long) = IptvRouteHealth(
        successCount = successCount,
        averageStartupMs = startupMs,
        lastSuccessAt = now - 1_000,
    )
}
