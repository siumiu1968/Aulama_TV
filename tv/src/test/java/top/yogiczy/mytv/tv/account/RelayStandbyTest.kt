package top.yogiczy.mytv.tv.account

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RelayStandbyTest {
    private fun playlist(start: Long, count: Int) = "#EXTM3U\r\n#EXT-X-MEDIA-SEQUENCE:$start\r\n" +
        (1..count).joinToString("") { "#EXTINF:2.0,\r\nsegment-$it.ts\r\n" }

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
