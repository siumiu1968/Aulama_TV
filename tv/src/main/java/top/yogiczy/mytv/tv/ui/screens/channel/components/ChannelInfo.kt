package top.yogiczy.mytv.tv.ui.screens.channel.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.sp
import top.yogiczy.mytv.tv.ui.theme.tvReveal
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme.Companion.progress
import top.yogiczy.mytv.tv.ui.theme.TvQuiet
import top.yogiczy.mytv.tv.ui.theme.TvLive
import android.net.TrafficStats
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme.Companion.remainingMinutes
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeRecent
import top.yogiczy.mytv.core.data.utils.ChannelUtil
import top.yogiczy.mytv.core.util.utils.isIPv6
import top.yogiczy.mytv.tv.ui.screens.settings.LocalSettings
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.VideoPlayer
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
internal fun Modifier.channelInfoWidth(fraction: Float) =
    fillMaxWidth(fraction * LocalSettings.current.adaptiveScale)

@Composable
fun ChannelInfo(
    modifier: Modifier = Modifier,
    channelProvider: () -> Channel = { Channel() },
    channelUrlIdxProvider: () -> Int = { 0 },
    recentEpgProgrammeProvider: () -> EpgProgrammeRecent? = { null },
    isInTimeShiftProvider: () -> Boolean = { false },
    currentPlaybackEpgProgrammeProvider: () -> EpgProgramme? = { null },
    videoPlayerMetadataProvider: () -> VideoPlayer.Metadata = { VideoPlayer.Metadata() },
    showChannelLogoProvider: () -> Boolean = { false },
    dense: Boolean = false,
    guideLoading: Boolean = false,
    maxProgrammeLines: Int = 1,
) {
    val channel = channelProvider()
    val index = channelUrlIdxProvider()
    val route = channel.routes.getOrNull(index)
    val meta = videoPlayerMetadataProvider()
    val replay = currentPlaybackEpgProgrammeProvider()
    val recent = if (replay == null) recentEpgProgrammeProvider() else null
    val now = replay ?: recent?.now?.takeUnless { it == EpgProgramme.EMPTY }
    val next = recent?.next?.takeUnless { it == EpgProgramme.EMPTY }
    val clock = remember {
        SimpleDateFormat("HH:mm", Locale.TRADITIONAL_CHINESE).apply {
            timeZone = TimeZone.getTimeZone("Asia/Hong_Kong")
        }
    }
    val detail = buildList {
        if (isInTimeShiftProvider()) add("時移")
        if (replay != null) add("回放")
        if (channel.routes.size > 1 && route != null) add("線路 ${index + 1}/${channel.routes.size}")
        if (meta.videoHeight > 0) {
            add(if (meta.videoHeight == 2160) "4K UHD" else "${meta.videoHeight}p")
        } else if (route != null && route.quality.rank > 0) add(route.quality.label)
        if (meta.videoFrameRate > 0) add("${meta.videoFrameRate.toInt()} fps")
        if (meta.audioChannels > 0) add(when (meta.audioChannels) {
            1 -> "單聲道"
            2 -> "立體聲"
            6 -> "5.1 聲道"
            8 -> "7.1 聲道"
            else -> "${meta.audioChannels} 聲道"
        })
        route?.url?.let {
            if (ChannelUtil.isHybridWebViewUrl(it)) add(ChannelUtil.getHybridWebViewUrlProvider(it))
            else if (it.isIPv6()) add("IPv6")
        }
    }.joinToString("   ") { it.replace(' ', '\u00a0') }

    Row(modifier = modifier.fillMaxWidth().tvReveal(channel.id), horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top) {
        if (showChannelLogoProvider()) {
            ChannelItemLogo(Modifier.height(60.dp).aspectRatio(1.68f), { channel.logo }, { channel.name })
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    channel.name, modifier = Modifier.weight(1f),
                    style = if (dense) {
                        MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, lineHeight = 27.sp)
                    } else {
                        MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp, lineHeight = 38.sp)
                    },
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                key(channel.id, channel.name, index) {
                    ChannelInfoNetSpeed()
                }
            }
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 25.sp),
                    color = TvQuiet,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (guideLoading && now == null && next == null) {
                Text("正在載入節目表…", color = TvQuiet, style = MaterialTheme.typography.bodyMedium)
            }
            if (now != null) {
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(clock.format(now.startAt), color = TvLive, style = MaterialTheme.typography.titleSmall)
                    Text(now.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = maxProgrammeLines, overflow = TextOverflow.Ellipsis)
                    if (replay == null) {
                        Text("餘下 ${now.remainingMinutes()} 分鐘", color = TvQuiet,
                            style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                }
                if (replay == null && now.endAt > now.startAt) {
                    Box(Modifier.fillMaxWidth().height(3.dp).background(TvQuiet.copy(alpha = 0.32f))) {
                        Box(Modifier.fillMaxWidth(now.progress()).height(3.dp).background(TvLive))
                    }
                }
            }
            if (next != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("下一節  " + clock.format(next.startAt), style = MaterialTheme.typography.titleSmall, color = TvLive)
                    Text(next.title, style = MaterialTheme.typography.bodyLarge, color = TvQuiet,
                        maxLines = maxProgrammeLines, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val slowSpeed = Color(0xFFFF7979)
private val moderateSpeed = Color(0xFFFFB65F)
private val normalSpeed = Color(0xFFFFE278)
private val fastSpeed = Color(0xFF9DE978)
private val peakSpeed = Color(0xFF54F59A)

// This represents observed app download speed, independent of the route health score.
internal fun channelSpeedColor(bytesPerSecond: Long): Color {
    if (bytesPerSecond < 0) return TvQuiet
    val kb = bytesPerSecond / 1024f
    return when {
        kb < 128 -> slowSpeed
        kb < 384 -> lerp(slowSpeed, moderateSpeed, (kb - 128) / 256)
        kb < 640 -> lerp(moderateSpeed, normalSpeed, (kb - 384) / 256)
        kb < 1024 -> lerp(normalSpeed, fastSpeed, (kb - 640) / 384)
        kb < 2048 -> lerp(fastSpeed, peakSpeed, (kb - 1024) / 1024)
        else -> peakSpeed
    }
}

@Composable
fun ChannelInfoNetSpeed(
    modifier: Modifier = Modifier,
    netSpeed: Long = rememberNetSpeed(),
) {
    val tint by animateColorAsState(
        targetValue = channelSpeedColor(netSpeed),
        animationSpec = tween(280),
        label = "Channel throughput",
    )
    val mbFormat = remember { DecimalFormat("#.#") }
    Text(
        text = when {
            netSpeed < 0 -> "— KB/s"
            netSpeed < 1024 * 1024 -> "${netSpeed / 1024} KB/s"
            else -> "${mbFormat.format(netSpeed / (1024 * 1024f))} MB/s"
        },
        modifier = modifier.sizeIn(minWidth = 112.dp),
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
        color = tint,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        textAlign = TextAlign.End,
    )
}

@Composable
private fun rememberNetSpeed(): Long {
    var netSpeed by remember { mutableLongStateOf(-1L) }

    LaunchedEffect(Unit) {
        val uid = android.os.Process.myUid()
        var lastTotalRxBytes = TrafficStats.getUidRxBytes(uid)
        if (lastTotalRxBytes < 0) return@LaunchedEffect
        var lastTimeStamp = android.os.SystemClock.elapsedRealtime()

        while (true) {
            delay(1000)
            val nowTotalRxBytes = TrafficStats.getUidRxBytes(uid)
            val nowTimeStamp = android.os.SystemClock.elapsedRealtime()
            val speed = if (lastTotalRxBytes < 0 || nowTotalRxBytes < lastTotalRxBytes) -1L
            else (nowTotalRxBytes - lastTotalRxBytes) * 1000 / (nowTimeStamp - lastTimeStamp).coerceAtLeast(1L)
            lastTimeStamp = nowTimeStamp
            lastTotalRxBytes = nowTotalRxBytes

            netSpeed = speed
        }
    }

    return netSpeed
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun ChannelInfoPreview() {
    MyTVTheme {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ChannelInfo(
                channelProvider = { Channel.EXAMPLE },
                channelUrlIdxProvider = { 1 },
                recentEpgProgrammeProvider = { EpgProgrammeRecent.EXAMPLE },
                isInTimeShiftProvider = { true },
                showChannelLogoProvider = { true },
            )

            ChannelInfo(channelProvider = { Channel.EXAMPLE },
                channelUrlIdxProvider = { 0 },
                recentEpgProgrammeProvider = { EpgProgrammeRecent.EXAMPLE },
                currentPlaybackEpgProgrammeProvider = { EpgProgramme(title = "回放電視節目") })

            ChannelInfo(
                channelProvider = {
                    Channel.EXAMPLE.copy(
                        routes = (ChannelUtil.getHybridWebViewUrl("cctv1") ?: emptyList())
                            .map(::ChannelRoute)
                    )
                },
                channelUrlIdxProvider = { 0 },
                recentEpgProgrammeProvider = { EpgProgrammeRecent.EXAMPLE },
            )
        }
    }
}
