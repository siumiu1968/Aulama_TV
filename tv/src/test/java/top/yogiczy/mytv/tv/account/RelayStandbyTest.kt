package top.yogiczy.mytv.tv.account

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import okhttp3.Request
import okhttp3.Response
import okhttp3.Protocol
import okhttp3.ResponseBody.Companion.toResponseBody

class RelayStandbyTest {
    private fun playlist(start: Long, count: Int) = "#EXTM3U\r\n#EXT-X-MEDIA-SEQUENCE:$start\r\n" +
        (1..count).joinToString("") { "#EXTINF:2.0,\r\nsegment-$it.ts\r\n" }

    @Test fun missingPrimaryPlaylistGivesALongBackupSegmentOneMoreChance() = runBlocking {
        val request = Request.Builder().url("https://example.test/live").build()
        suspend fun probe(sequences: List<Long>, recoverDuringWait: Boolean = false): RelayOpening? {
            var reads = 0
            var elapsed = 0L
            val result = RelayStandby.advancingOpening(
                valid = { !recoverDuringWait || elapsed < 8_000L },
                remainingMs = { 0L },
                retryUnchanged = true,
                wait = { elapsed += it },
            ) {
                val seq = sequences[reads++]
                RelayOpening(Response.Builder().request(request)
                    .protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(playlist(seq, 4).toResponseBody()).build(),
                    RelayStandby.Window(seq, 4)) { 0L }
            }
            assertEquals(sequences.size, reads)
            assertEquals(if (reads == 3 || recoverDuringWait) 8_100L else 2_100L, elapsed)
            return result
        }
        val ready = checkNotNull(probe(listOf(40L, 40L, 41L)))
        ready.take(request)!!.use { assertEquals(playlist(41, 4), it.body!!.string()) }
        assertNotNull(probe(listOf(40L, 41L)))
        assertNull(probe(listOf(40L, 40L, 40L)))
        assertNull(probe(listOf(40L, 40L, 3L)))
        assertNull(probe(listOf(40L, 3L)))
        assertNull(probe(listOf(40L, 40L), recoverDuringWait = true))
    }

    @Test fun recoveryOpeningRequiresFreshProgressAndTheSameSession() = runBlocking {
        val request = Request.Builder().url("https://example.test/manifest").build()
        suspend fun check(next: Long, invalidate: Boolean = false, remaining: Long = 2_000L): RelayOpening? {
            var calls = 0
            var valid = true
            val result = RelayStandby.advancingOpening({ valid }, { remaining }, wait = {
                assertEquals(if (remaining == 7_100L) 6_300L else 2_100L, it)
                if (invalidate) valid = false
            }) {
                val start = if (++calls == 1) 40L else next
                RelayOpening(Response.Builder().request(request)
                    .protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(playlist(start, 4).toResponseBody()).build(),
                    RelayStandby.Window(start, 4)) { 0L }
            }
            assertEquals(if (invalidate) 1 else 2, calls)
            return result
        }
        assertNull(check(40))
        assertNull(check(1))
        assertNull(check(41, invalidate = true))
        val ready = checkNotNull(check(41, remaining = 7_100L))
        ready.take(request)!!.use { assertEquals(playlist(41, 4), it.body!!.string()) }
        assertNull(ready.take(request))
    }

    @Test fun onlyRelayManifestEndpointsAreEligible() {
        assertTrue(RelayStandby.isPlaylistPath("/hermes-auth/iptv/hls"))
        assertTrue(RelayStandby.isPlaylistPath("/hermes-api/iptv/hls"))
        assertFalse(RelayStandby.isPlaylistPath("/hermes-auth/iptv/hls-segment"))
        assertFalse(RelayStandby.isPlaylistPath("/hermes-auth/iptv/proxy"))
    }

    @Test fun playlistIsSingleUseAndNeverCrossesUrlsHeadersOrSessions() {
        var time = 0L
        val original = Request.Builder().url("https://example.test/manifest")
            .header("Authorization", "test-session").header("User-Agent", "test-agent").build()
        fun opening() = RelayOpening(Response.Builder().request(original)
            .protocol(Protocol.HTTP_1_1).code(200).message("OK").body(playlist(1, 5).toResponseBody()).build()
        ) { time }
        val one = opening()
        assertTrue(one.isFresh())
        one.take(original)!!.use { assertEquals(playlist(1, 5), it.body!!.string()) }
        assertFalse(one.isFresh())
        assertNull(one.take(original))
        assertNull(opening().take(original.newBuilder().url("https://example.test/other").build()))
        assertNull(opening().take(original.newBuilder().header("Authorization", "other").build()))
        assertNull(opening().take(original.newBuilder().removeHeader("Authorization").build()))
        assertNull(opening().take(original.newBuilder().header("Range", "bytes=0-10").build()))
        assertNull(opening().take(original.newBuilder().header("User-Agent", "other").build()))
        val late = opening()
        time += 2_001
        assertFalse(late.isFresh())
        assertNull(late.take(original))
    }

    @Test fun startupNeedsRealProgressAndRetainsLongSegmentFallback() = runBlocking {
        suspend fun verify(sequences: List<Long>, elapsed: Long) {
            val pending = sequences.iterator()
            var time = 0L
            assertTrue(RelayStandby.confirm(true, { true }, wait = { time += it }) {
                RelayStandby.Window(pending.next(), 4)
            })
            assertEquals(elapsed, time)
            assertFalse(pending.hasNext())
        }
        verify(listOf(10L, 11L), 2_900L)
        verify(listOf(10L, 10L, 11L), 6_400L)
        var reads = 0
        assertFalse(RelayStandby.confirm(true, { reads < 2 }, wait = {}) {
            reads++
            RelayStandby.Window(10L, 4)
        })
        assertEquals(2, reads)
    }

    @Test fun alternateSourceCanWinWithoutWaitingForADeadRegion() = runBlocking {
        var cancelled = false
        var calls = 0
        val winner = RelayStandby.firstVerified(listOf(
            suspend { calls++; try { kotlinx.coroutines.awaitCancellation() } finally { cancelled = true } },
            suspend { calls++; "fresh" },
            suspend { calls++; "outside budget" },
        ))
        assertEquals("fresh", winner)
        assertTrue(cancelled)
        assertEquals(2, calls)
        assertEquals("valid", RelayStandby.firstVerified(listOf(
            suspend { throw java.io.IOException() }, suspend { "valid" },
        )))
        assertNull(RelayStandby.firstVerified<String>(listOf(suspend { null }, suspend { null })))
    }

    @Test fun aSlowOrDeadBackupDoesNotBlockTheSecondRelay() = runBlocking {
        val relays = listOf("hk", "sg", "jp").map {
            AulamaPlaybackCandidate(it, AulamaPlaybackTransport.RELAY, "https://example.test/$it", it)
        }
        val checked = mutableListOf<String>()
        val winner = RelayStandby.firstReady(relays) {
            checked += it.id
            it.id != "hk"
        }
        assertEquals(listOf("hk", "sg"), checked)
        assertEquals(relays[1], winner)
        var cancelled = false
        val faster = RelayStandby.firstReady(relays) {
            if (it.id == "hk") {
                try { kotlinx.coroutines.awaitCancellation() } finally { cancelled = true }
            }
            true
        }
        assertEquals(relays[1], faster)
        assertTrue(cancelled)
    }

    @Test fun standbyHonoursDirectOrderAndNeverPromotesAFailedProbe() = runBlocking {
        val first = AulamaPlaybackCandidate("hk", AulamaPlaybackTransport.RELAY, "https://example.test/hk", "HK")
        val direct = first.copy(id = "direct", transport = AulamaPlaybackTransport.DIRECT)
        var calls = 0
        assertNull(RelayStandby.firstReady(listOf(direct, first)) { calls++; true })
        assertNull(RelayStandby.firstReady(listOf(first, first, direct)) { calls++; false })
        assertEquals(1, calls)
    }

    @Test fun recognisesGrowingAndSlidingLiveWindows() {
        val window = RelayStandby.window(playlist(6, 3))!!
        assertTrue(RelayStandby.window(playlist(6, 4))!!.advancedFrom(window))
        assertTrue(RelayStandby.window(playlist(7, 3))!!.advancedFrom(window))
        assertFalse(RelayStandby.window(playlist(7, 2))!!.advancedFrom(window))
        assertFalse(RelayStandby.window(playlist(6, 3).replace(".ts", ".ts?changed"))!!.advancedFrom(window))
        assertFalse(RelayStandby.window(playlist(2, 9))!!.advancedFrom(window))
    }

    @Test fun rejectsNonMediaAndBrokenManifests() {
        assertNull(RelayStandby.window("<html>ok</html>"))
        assertNull(RelayStandby.window("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=100\nchild.m3u8"))
        assertNull(RelayStandby.window(playlist(3, 8) + "#EXT-X-ENDLIST"))
        assertNull(RelayStandby.window(playlist(3, 8) + "#EXTINF:3,\n"))
        assertNull(RelayStandby.window(playlist(Long.MAX_VALUE, 2)))
    }

    @Test fun rebufferCanUseABatchedRelayOnlyAfterTheWindowAdvances() = runBlocking {
        suspend fun check(values: List<Long>, expected: Boolean, expectedDelay: Long) {
            val samples = values.iterator()
            var elapsed = 0L
            assertEquals(expected, RelayStandby.confirm(false, { true }, wait = { elapsed += it }) {
                RelayStandby.Window(samples.next(), 4)
            })
            assertEquals(expectedDelay, elapsed)
            assertFalse(samples.hasNext())
        }
        check(listOf(45L, 45L, 47L), true, 8_500L)
        check(listOf(45L, 45L, 45L), false, 8_500L)
        check(listOf(45L, 44L), false, 5_000L)
    }

    @Test fun cancellationAndStaleSamplesDoNotPromoteAStandby() = runBlocking {
        for (cancelAt in 1..4) {
            var checks = 0
            var calls = 0
            val result = RelayStandby.confirm(false, { ++checks < cancelAt }, wait = {}) {
                RelayStandby.Window(40L + calls++, 4)
            }
            assertEquals(cancelAt == 4, result)
            assertEquals((cancelAt - 1).coerceAtMost(2), calls)
        }
        assertFalse(RelayStandby.confirm(true, { true }, wait = {}) { RelayStandby.Window(40L, 6) })
    }
}
