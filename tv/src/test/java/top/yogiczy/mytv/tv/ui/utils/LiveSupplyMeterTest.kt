package top.yogiczy.mytv.tv.ui.utils

import org.junit.Assert.*
import org.junit.Test
import top.yogiczy.mytv.core.data.entities.channel.ChannelQuality

class LiveSupplyMeterTest {
    private val meter = LiveSupplyMeter()
    private val store = IptvRouteHealthStore
    private val now = 10_000_000L

    @Test fun repeatedShortagesMeasureReceivedSecondsRatherThanPeakSpeed() {
        for (t in 0..11) assertNull(meter.sample(t * 1000L, 0L, t % 2 == 0))
        assertEquals(0.5, meter.sample(12000, 0, false)!!, 0.001)
    }

    @Test fun severeSupplyLossNeedsASecondSustainedStallAndExpires() {
        for (t in 0..12) meter.sample(t * 1000L, 0L, t in 2..7)
        assertFalse(meter.starvedAgain(12_000L, 2))
        meter.buffering(13_000L, true)
        assertFalse(meter.starvedAgain(14_499L, 2))
        assertFalse(meter.starvedAgain(15_000L, 1))
        assertTrue(meter.starvedAgain(15_000L, 2))
        assertFalse(meter.starvedAgain(24_001L, 2))
        meter.reset()
        meter.buffering(13_000L, true)
        assertFalse(meter.starvedAgain(15_000L, 2))
    }

    @Test fun bufferCanHideASustainedShortage() {
        for (t in 0..23) assertNull(meter.sample(t * 1000L, 13_000L - t * 500, false))
        assertEquals(0.5, meter.sample(24000, 1000, false)!!, 0.001)
    }

    @Test fun unevenBatchesAndLargeReservesDoNotCauseDemotion() {
        for (t in 0..23) assertNull(meter.sample(t * 1000L, (12 - t % 12) * 1000L, false))
        assertEquals(1.0, meter.sample(24000, 12000, false)!!, 0.001)
        for (t in 25..48) assertNull(meter.sample(t * 1000L, 12000 - (t - 24) * 300L, false))
    }

    @Test fun discontinuitiesAndMissingSamplesDiscardEvidence() {
        repeat(12) { meter.sample(it * 1000L, 1000, true) }
        meter.reset()
        assertNull(meter.sample(12000, 0, true))
        assertNull(meter.sample(25000, 0, true))
        assertNull(meter.sample(26000, -1, true))
    }

    @Test fun shortStallBetweenSamplesDoesNotPenalizeRefill() {
        meter.sample(0, 1000, false)
        meter.buffering(100, true)
        meter.buffering(400, false)
        for (t in 1..23) assertNull(meter.sample(t * 1000L, 1000, false))
        assertEquals(0.9875, meter.sample(24000, 1000, false)!!, 0.001)
    }

    @Test fun poorSupplyLosesToUnknownOnlyOnThatNetworkAndTransport() {
        val old = IptvRouteHealth(successCount = 99, lastStableAt = now - 1, stableWatchMs = 9_000_000)
        val slow = store.withSupply(old, 0.56, now)
        assertFalse(store.hasRecentStableSuccess(slow, now))
        assertTrue(store.performanceScore(slow, now) < store.performanceScore(null, now))
        val ids = listOf("hk_relay", "jp_relay")
        val records = mapOf(store.scopedCandidateKey("url", ids.first(), IptvNetworkScope.WIFI) to slow)
        fun rank(scope: IptvNetworkScope) =
            store.rankedTransportIds("url", ids, records, ChannelQuality.FULL_HD, true, scope, now)
        assertEquals(ids.reversed(), rank(IptvNetworkScope.WIFI))
        assertEquals(ids, rank(IptvNetworkScope.ETHERNET))
        assertFalse(store.supplyLimited(slow, now + BUFFER_ISSUE_PROFILE_EXPIRY_MS + 1))
    }

    @Test fun healthyWindowsCanRestoreAnImpairedRoute() {
        val low = store.withSupply(IptvRouteHealth(), 0.5, now)
        val better = store.withSupply(low, 1.0, now + 24000)
        assertTrue(store.supplyLimited(better, now + 24000))
        assertFalse(store.supplyLimited(store.withSupply(better, 1.0, now + 48000), now + 48000))
        assertEquals(low, store.withSupply(low, Double.NaN, now))
        assertEquals(0, low.failureCount)
    }
}
