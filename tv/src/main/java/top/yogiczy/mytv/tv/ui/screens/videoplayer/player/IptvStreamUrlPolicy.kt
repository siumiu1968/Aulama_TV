package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import java.net.URI
import top.yogiczy.mytv.core.data.entities.channel.ChannelQuality
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute

private const val TVB_AKAMAI_HOST = "prd-vcache.edge-global.akamai.tvb.com"
private val EXTENSIONLESS_HLS_HOSTS = setOf(
    TVB_AKAMAI_HOST,
    "10.fast.hidns.vip",
    "cdn3.indevs.in",
    "cdn.qd.je",
)

internal fun isLikelyHlsStreamUrl(url: String): Boolean {
    val cleanUrl = url.substringBefore('#').substringBefore('?')
    if (cleanUrl.endsWith(".m3u8", ignoreCase = true)) return true

    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return false
    if (uri.host.equals("aulama.org", ignoreCase = true) &&
        uri.path == "/hermes-api/iptv/hls"
    ) return true
    return uri.host?.lowercase() in EXTENSIONLESS_HLS_HOSTS
}

// Picking the feed with the remote does not choose a decoder.
internal fun ChannelRoute.prefersMedia3ForLive(isLive: Boolean): Boolean {
    if (!isLive || quality == ChannelQuality.UHD_4K) return false
    if (isLikelyHlsStreamUrl(url)) return true

    // HTTP FLV uses Media3's progressive extractor, never the HLS playlist path.
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    return (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) &&
        !uri.host.isNullOrEmpty() && uri.rawPath?.endsWith(".flv", ignoreCase = true) == true
}

internal fun isTvbHlsSessionUrl(url: String): Boolean =
    runCatching { URI(url).host }
        .getOrNull()
        .equals(TVB_AKAMAI_HOST, ignoreCase = true)
