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
    fun `live HLS buffer follows the feed including a manually selected backup`() {
        val hd = ChannelRoute("https://example.org/live.m3u8", ChannelQuality.FULL_HD)
        assertTrue(hd.supportsLiveHlsBuffer(isLive = true))
        assertTrue(hd.copy(sourceOrder = 4, label = "備用").supportsLiveHlsBuffer(isLive = true))
        assertFalse(hd.supportsLiveHlsBuffer(isLive = false))
        assertFalse(hd.copy(quality = ChannelQuality.UHD_4K).supportsLiveHlsBuffer(isLive = true))
        assertFalse(hd.copy(url = "https://example.org/live.ts").supportsLiveHlsBuffer(isLive = true))
    }
}
