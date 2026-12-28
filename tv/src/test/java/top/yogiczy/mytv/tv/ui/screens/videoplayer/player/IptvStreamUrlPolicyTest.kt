package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yogiczy.mytv.core.data.entities.channel.ChannelQuality
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute

class IptvStreamUrlPolicyTest {
    @Test
    fun `standard and known extensionless live playlist urls start as HLS`() {
        assertTrue(isLikelyHlsStreamUrl("https://example.com/live/channel.m3u8?token=hidden"))
        assertTrue(isLikelyHlsStreamUrl("https://cdn3.indevs.in/stream/tvb/channel/"))
        assertTrue(isLikelyHlsStreamUrl("https://10.fast.hidns.vip/stream/tvb/channel/"))
        assertTrue(isLikelyHlsStreamUrl("https://cdn.qd.je/live.php?id=news"))
        assertTrue(isLikelyHlsStreamUrl("https://cdn.qd.je/live/news"))
        assertTrue(isLikelyHlsStreamUrl("https://prd-vcache.edge-global.akamai.tvb.com/live"))
    }

    @Test
    fun `Aulama relay starts as HLS without a failed progressive decoding attempt`() {
        assertTrue(isLikelyHlsStreamUrl("https://aulama.org/hermes-api/iptv/hls?relay=jp"))
        assertFalse(isLikelyHlsStreamUrl("https://example.com/hermes-api/iptv/hls?relay=jp"))
        assertFalse(isLikelyHlsStreamUrl("https://aulama.org/hermes-api/iptv/proxy"))
    }

    @Test
    fun `ordinary extensionless pages and transport urls keep inferred handling`() {
        assertFalse(isLikelyHlsStreamUrl("https://example.com/"))
        assertFalse(isLikelyHlsStreamUrl("https://example.com/stream/tvb/channel/"))
        assertFalse(isLikelyHlsStreamUrl("https://example.com/video/live"))
        assertFalse(isLikelyHlsStreamUrl("rtsp://example.com/stream/tvb/channel/"))
    }

    @Test
    fun `HTTP live FLV prefers the progressive player without claiming it is HLS`() {
        val hd = ChannelRoute("http://example.org/live.flv", ChannelQuality.FULL_HD)
        assertTrue(hd.prefersMedia3ForLive(isLive = true))
        assertFalse(isLikelyHlsStreamUrl(hd.url))
        val secure = hd.copy(url = "https://example.org:8443/live/news.FLV?expires=123#preview")
        assertTrue(secure.prefersMedia3ForLive(isLive = true))
        assertFalse(isLikelyHlsStreamUrl(secure.url))
        assertFalse(hd.prefersMedia3ForLive(isLive = false))
        assertFalse(hd.copy(quality = ChannelQuality.UHD_4K).prefersMedia3ForLive(isLive = true))
    }

    @Test
    fun `non HTTP inputs and misleading FLV suffixes keep the normal player`() {
        listOf(
            "rtmp://example.org/live.flv", "file:///news.flv", "http:/news.flv",
            "https://example.org/watch?next=news.flv", "https://example.org/news.flv.bak",
            "https://example.org/path#news.flv", "not a URL.flv",
        ).forEach { url ->
            assertFalse(url, ChannelRoute(url, ChannelQuality.FULL_HD).prefersMedia3ForLive(isLive = true))
        }
    }

    @Test
    fun `initial live HLS mode follows the feed including a manually selected backup`() {
        val hd = ChannelRoute("https://example.org/live.m3u8", ChannelQuality.FULL_HD)
        assertTrue(hd.prefersMedia3ForLive(isLive = true))
        assertTrue(hd.copy(sourceOrder = 4, label = "備用").prefersMedia3ForLive(isLive = true))
        assertFalse(hd.prefersMedia3ForLive(isLive = false))
        assertFalse(hd.copy(quality = ChannelQuality.UHD_4K).prefersMedia3ForLive(isLive = true))
        assertFalse(hd.copy(url = "https://example.org/live.ts").prefersMedia3ForLive(isLive = true))
    }
}
