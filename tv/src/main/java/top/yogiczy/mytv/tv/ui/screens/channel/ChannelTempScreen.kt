package top.yogiczy.mytv.tv.ui.screens.channel

import top.yogiczy.mytv.tv.ui.theme.tvPanel
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeRecent
import top.yogiczy.mytv.tv.ui.rememberChildPadding
import top.yogiczy.mytv.tv.ui.screens.channel.components.ChannelInfo
import top.yogiczy.mytv.tv.ui.screens.channel.components.ChannelNumber
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.VideoPlayer
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.tooling.PreviewWithLayoutGrids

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

        ChannelInfo(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = childPadding.start, bottom = childPadding.bottom)
                .fillMaxWidth(0.60f)
                .tvPanel()
                .padding(horizontal = 20.dp, vertical = 14.dp),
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
