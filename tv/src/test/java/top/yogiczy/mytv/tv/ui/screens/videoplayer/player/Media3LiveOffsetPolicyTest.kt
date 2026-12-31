package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class Media3LiveOffsetPolicyTest {
    @Test
    fun expiredDefaultWatchesForFreshMediaWithoutASecondSeek() {
        for (status in listOf(404, 410)) {
            val recovery = ExpiredLiveRecovery()
            assertEquals(ExpiredLiveRecovery.Action.NORMAL, recovery.onError(true, status, true))
            recovery.reset(37L)
            assertEquals(ExpiredLiveRecovery.Action.ADVANCE, recovery.onError(true, status, true))
            assertNull(recovery.sequence)
            assertEquals(ExpiredLiveRecovery.Action.WATCH, recovery.onError(true, status, true))
            assertEquals(ExpiredLiveRecovery.Action.NORMAL, recovery.onError(true, status, false))
            recovery.reset(37L)
            assertEquals(ExpiredLiveRecovery.Action.WATCH, recovery.onError(true, status, false))
        }
    }

    @Test
    fun readyPausedOrUnrelatedFailuresNeverArmTheLiveWatcher() {
        val recovery = ExpiredLiveRecovery()
        for ((active, code) in listOf(false to 404, true to 403, true to 502, true to null)) {
            recovery.reset(37L)
            assertEquals(ExpiredLiveRecovery.Action.ADVANCE, recovery.onError(true, 410, true))
            assertEquals(ExpiredLiveRecovery.Action.NORMAL, recovery.onError(active, code, false))
            assertEquals(ExpiredLiveRecovery.Action.NORMAL, recovery.onError(true, 404, false))
        }
        recovery.reset(37L)
        recovery.onError(true, 404, true)
        recovery.reset()
        assertEquals(ExpiredLiveRecovery.Action.NORMAL, recovery.onError(true, 404, false))
    }

    @Test
    fun onlyExpiredMediaBeforePlaybackCanDropTheReserve() {
        assertTrue(retryAtNormalOffset(true, false, 404))
        assertTrue(retryAtNormalOffset(true, false, 410))
        assertFalse(retryAtNormalOffset(false, false, 404))
        assertFalse(retryAtNormalOffset(true, true, 404))
        assertFalse(retryAtNormalOffset(true, false, 401))
        assertFalse(retryAtNormalOffset(true, false, 502))
        assertFalse(retryAtNormalOffset(true, false, null))
    }

    @Test
    fun selectPublishedSegmentWithoutUsingTheExpiringTail() {
        fun select(duration: Int, default: Int, step: Int = 2) =
            reserveStartUs(duration * 1_000_000L, default * 1_000_000L,
                (0 until duration step step).map { it * 1_000_000L })
        assertEquals(30_000_000L, select(60, 46))
        assertEquals(40_000_000L, reserveStartUs(
            60_000_000L, 46_000_000L, (0..58 step 2).map { it * 1_000_000L }, lowRam = true,
        ))
        assertEquals(8_000_000L, select(32, 18))
        assertEquals(32_000_000L, select(56, 40, 8))
        assertNull(select(18, 4))
        assertNull(select(16, 0))
        assertNull(select(40, 8, 8))
        assertNull(reserveStartUs(-1, -1, emptyList()))
    }

    @Test
    fun batchedRelayUsesOnlyAlreadyPublishedSegmentsAndLeavesShortWindowsUntouched() {
        fun start(count: Int, lowRam: Boolean = false, default: Long = count * 2L - 14L) =
            reserveStartUs(count * 2_000_000L, default * 1_000_000L,
                (0 until count).map { it * 2_000_000L }, lowRam, batchOnly = true)
        assertNull(start(3))
        assertNull(start(16))
        assertEquals(10_000_000L, start(17))
        assertEquals(36_000_000L, start(30))
        assertEquals(40_000_000L, start(30, lowRam = true))
        assertNull(start(30, default = 36))
        assertNull(start(30, default = 30))
    }

    @Test
    fun expiredPositionUsesNewlyPublishedBatchesWithoutSeekingBackIntoPlayedMedia() {
        fun select(
            position: Long = -4_136L, queued: Long = 0, resume: LiveEdge? = null,
            programme: Long? = null, count: Int = 30, normal: Long = 54_000_000L, lowRam: Boolean = false,
        ) = expiredWindowStartUs(
            position, queued, count * 2_000_000L, normal, (0 until count).map { it * 2_000_000L },
            lowRam, resume, 22, programme,
        )
        assertEquals(36_000_000L, select())
        assertEquals(40_000_000L, select(lowRam = true))
        assertNull(select(normal = 36_000_000L))
        assertNull(select(queued = 1_000))
        assertNull(select(position = 42_000))
        assertNull(select(position = -30))
        assertNull(select(position = Long.MIN_VALUE + 1))
        assertNull(select(count = 15, normal = 26_000_000L))
        assertEquals(36_000_000L, select(resume = LiveEdge(40, null)))
        assertNull(select(resume = LiveEdge(41, null)))
        assertEquals(36_000_000L, select(resume = LiveEdge(0, 136_000_000L), programme = 100_000_000L))
        assertNull(select(resume = LiveEdge(0, 137_000_000L), programme = 100_000_000L))
        assertNull(select(resume = LiveEdge(0, 136_000_000L)))
    }

    @Test
    fun expiredShortRelayRestoresNormalReserveAfterASingleSegmentColdStart() {
        fun recover(
            position: Long = -8_426, queued: Long = 0, duration: Long = 32_000_000L,
            normal: Long = 30_000_000L, resume: LiveEdge? = null,
            starts: List<Long> = List(16) { it * 2_000_000L }, lowRam: Boolean = false,
        ) = expiredWindowStartUs(position, queued, duration, normal, starts, lowRam, resume, 67, null)

        // The initial playlist had only one segment. A later refresh has sixteen,
        // but the inherited default still points at the final segment.
        assertEquals(18_000_000L, recover())
        assertEquals(18_000_000L, recover(lowRam = true, normal = 28_000_000L))
        val uneven = List(16) { (it / 2) * 4_000_000L + (it % 2) * 2_160_000L }
        assertEquals(16_000_000L, recover(duration = 32_040_000L, normal = 29_880_000L, starts = uneven))
        assertNull(recover(normal = 18_000_000L))
        assertNull(recover(normal = 16_000_000L))
        assertNull(recover(position = 0))
        assertNull(recover(queued = 501))
        assertNull(recover(duration = 16_000_000L, normal = 15_000_000L, starts = List(16) { it * 1_000_000L }))
        assertNull(recover(normal = Long.MIN_VALUE))
        assertNull(recover(normal = 33_000_000L))
        assertEquals(18_000_000L, recover(resume = LiveEdge(76, null)))
        assertNull(recover(resume = LiveEdge(77, null)))
        assertNull(recover(resume = LiveEdge(0, null)))
    }

    @Test
    fun shortenOnlyTheMissingMediaRetryDuringExpiredWindowRecovery() {
        fun delay(
            sequence: Long? = 37, type: Int = C.DATA_TYPE_MEDIA, status: Int? = 404, count: Int = 1,
        ) = expiredReserveRetryMs(sequence, type, status, count)

        assertEquals(250L, delay())
        assertEquals(C.TIME_UNSET, delay(count = 2))
        assertEquals(C.TIME_UNSET, delay(status = 410))
        assertNull(delay(sequence = null))
        assertNull(delay(sequence = -1))
        assertNull(delay(type = C.DATA_TYPE_MANIFEST))
        assertNull(delay(status = 403))
        assertNull(delay(status = 502))
        assertNull(delay(status = null))
    }

    @Test
    fun missingReserveCanOnlyAdvanceWithinTheSameOrANewerPlaylist() {
        fun retry(
            status: Int? = 404, sequence: Long? = 37, position: Long = 18_000,
            normal: Long = 30_000, duration: Long = 32_000,
        ) = canAdvancePastMissingReserve(37, status, sequence, position, normal, duration)

        assertTrue(retry())
        assertTrue(retry(410, sequence = 38))
        assertFalse(retry(403))
        assertFalse(retry(502))
        assertFalse(retry(null))
        assertFalse(retry(sequence = null))
        assertFalse(retry(sequence = 36))
        assertFalse(retry(position = -1))
        assertFalse(retry(position = 30_000))
        assertFalse(retry(position = 31_000))
        assertFalse(retry(normal = 32_000))
        assertFalse(retry(normal = Long.MIN_VALUE))
        assertFalse(retry(duration = Long.MIN_VALUE))
    }

    @Test
    fun nowProxyUsesThreePublishedSegmentsWithoutOverridingCaptionsOrDirectPlayback() {
        assertEquals(30_000L, liveTargetForPlayback(true, null, nowNewsProxy = true))
        assertEquals(8_000L, liveTargetForPlayback(true, 8_000L, nowNewsProxy = true))
        assertNull(liveTargetForPlayback(false, null, nowNewsProxy = true))
    }

    @Test
    fun relayCoversBatchedPublicationAndHonoursExplicitOffsets() {
        assertEquals(14_000L, liveTargetForPlayback(true, null))
        assertNull(liveTargetForPlayback(false, null))
        assertEquals(8_000L, liveTargetForPlayback(true, 8_000L))
        assertEquals(8_000L, liveTargetForPlayback(false, 8_000L))
    }

    @Test
    fun `seek backwards when target delay is larger`() {
        assertEquals(
            14_000L,
            liveOffsetSeekPositionMs(
                currentPositionMs = 20_000L,
                currentOffsetMs = 4_000L,
                targetOffsetMs = 10_000L,
            ),
        )
    }

    @Test
    fun `seek forwards when playback is too far behind live`() {
        assertEquals(
            24_000L,
            liveOffsetSeekPositionMs(
                currentPositionMs = 20_000L,
                currentOffsetMs = 14_000L,
                targetOffsetMs = 10_000L,
            ),
        )
    }

    @Test
    fun `skip tiny correction and clamp at window start`() {
        assertNull(liveOffsetSeekPositionMs(20_000L, 10_200L, 10_000L))
        assertEquals(0L, liveOffsetSeekPositionMs(2_000L, 1_000L, 10_000L))
    }

    @Test
    fun `successful offset verification resets consecutive failures`() {
        assertEquals(
            4,
            updatedLiveOffsetAdjustmentAttempts(
                currentAttempts = 3,
                synchronized = false,
            ),
        )
        assertEquals(
            0,
            updatedLiveOffsetAdjustmentAttempts(
                currentAttempts = 3,
                synchronized = true,
            ),
        )
        assertEquals(
            1,
            updatedLiveOffsetAdjustmentAttempts(
                currentAttempts = 0,
                synchronized = false,
            ),
        )
    }
}
