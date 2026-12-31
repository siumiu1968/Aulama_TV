package top.yogiczy.mytv.tv.ui.screens.channel

import top.yogiczy.mytv.tv.ui.theme.tvPanel
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeRecent
import top.yogiczy.mytv.tv.ui.rememberChildPadding
import top.yogiczy.mytv.tv.ui.screens.channel.components.ChannelInfo
import top.yogiczy.mytv.tv.ui.screens.channel.components.channelInfoWidth
import top.yogiczy.mytv.tv.ui.screens.channel.components.ChannelNumber
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.VideoPlayer
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.tooling.PreviewWithLayoutGrids

private const val CHANNEL_CARD_SCALE = 0.90f

@Composable
fun ChannelTempScreen(
    modifier: Modifier = Modifier,
    channelProvider: () -> Channel = { Channel() },
    channelUrlIdxProvider: () -> Int = { 0 },
    channelNumberProvider: () -> Int = { 0 },
    showChannelLogoProvider: () -> Boolean = { false },
    guideLoading: Boolean = false,
    recentEpgProgrammeProvider: () -> EpgProgrammeRecent? = { null },
    isInTimeShiftProvider: () -> Boolean = { false },
    currentPlaybackEpgProgrammeProvider: () -> EpgProgramme? = { null },
    videoPlayerMetadataProvider: () -> VideoPlayer.Metadata = { VideoPlayer.Metadata() },
) {
    val childPadding = rememberChildPadding()

    Box(modifier = modifier.fillMaxSize().background(
        Brush.verticalGradient(0f to Color(0xA7031224), 0.28f to Color.Transparent,
            1f to Color.Transparent),
    )) {
        ChannelNumber(
            modifier = Modifier.align(Alignment.TopEnd)
                .padding(top = childPadding.top, end = childPadding.end)
                .padding(vertical = 4.dp),
            channelNumberProvider = { channelNumberProvider().toString().padStart(2, '0') },
        )

        // Keep the TV safe area unchanged. Measure the card at its new size
        // so the text and logo render at native resolution.
        val density = LocalDensity.current
        val cardDensity = remember(density) {
            Density(density.density * CHANNEL_CARD_SCALE, density.fontScale)
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = childPadding.start, bottom = childPadding.bottom)
                .channelInfoWidth(0.60f * CHANNEL_CARD_SCALE),
        ) {
            CompositionLocalProvider(LocalDensity provides cardDensity) {
                ChannelInfo(
                    modifier = Modifier.tvPanel().padding(horizontal = 20.dp, vertical = 14.dp),
                    channelProvider = channelProvider,
                    channelUrlIdxProvider = channelUrlIdxProvider,
                    recentEpgProgrammeProvider = recentEpgProgrammeProvider,
                    guideLoading = guideLoading,
                    maxProgrammeLines = 2,
                    isInTimeShiftProvider = isInTimeShiftProvider,
                    currentPlaybackEpgProgrammeProvider = currentPlaybackEpgProgrammeProvider,
                    videoPlayerMetadataProvider = videoPlayerMetadataProvider,
                    showChannelLogoProvider = showChannelLogoProvider,
                )
            }
        }
    }
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun ChannelTempScreenPreview() {
    MyTVTheme {
        PreviewWithLayoutGrids {
            ChannelTempScreen(
                channelProvider = { Channel.EXAMPLE.copy(name = "長標題".repeat(4)) },
                channelUrlIdxProvider = { 0 },
                channelNumberProvider = { 8 },
                recentEpgProgrammeProvider = { EpgProgrammeRecent.EXAMPLE },
            )
        }
    }
}
