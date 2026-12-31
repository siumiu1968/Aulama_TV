package top.yogiczy.mytv.tv.ui.screens.classicchannel

import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.animateContentSize
import top.yogiczy.mytv.tv.ui.theme.tvReveal
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.layout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Icon
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroup
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList.Companion.channelGroupIdx
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList.Companion.channelIdx
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList.Companion.channelList
import top.yogiczy.mytv.core.data.entities.channel.ChannelList
import top.yogiczy.mytv.core.data.entities.epg.EpgList
import top.yogiczy.mytv.core.data.entities.epg.EpgList.Companion.match
import top.yogiczy.mytv.core.data.entities.epg.EpgList.Companion.recentProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgrammeReserveList
import top.yogiczy.mytv.tv.ui.material.Visible
import top.yogiczy.mytv.tv.ui.screens.channel.ChannelScreenTopRight
import top.yogiczy.mytv.tv.ui.screens.channel.components.ChannelInfo
import top.yogiczy.mytv.tv.ui.screens.channel.components.channelInfoWidth
import top.yogiczy.mytv.tv.ui.screens.classicchannel.components.ClassicChannelGroupItemList
import top.yogiczy.mytv.tv.ui.screens.classicchannel.components.ClassicChannelItemList
import top.yogiczy.mytv.tv.ui.screens.classicchannel.components.ClassicEpgItemList
import top.yogiczy.mytv.tv.ui.screens.components.rememberScreenAutoCloseState
import top.yogiczy.mytv.tv.ui.screens.videoplayer.player.VideoPlayer
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.theme.tvPanel
import top.yogiczy.mytv.tv.ui.tooling.PreviewWithLayoutGrids
import kotlin.math.max

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ClassicChannelScreen(
    modifier: Modifier = Modifier,
    channelGroupListProvider: () -> ChannelGroupList = { ChannelGroupList() },
    favoriteChannelListProvider: () -> ChannelList = { ChannelList() },
    currentChannelProvider: () -> Channel = { Channel() },
    currentChannelUrlIdxProvider: () -> Int = { 0 },
    showChannelLogoProvider: () -> Boolean = { false },
    onChannelSelected: (Channel) -> Unit = {},
    onChannelFavoriteToggle: (Channel) -> Unit = {},
    epgListProvider: () -> EpgList = { EpgList() },
    epgProgrammeReserveListProvider: () -> EpgProgrammeReserveList = { EpgProgrammeReserveList() },
    showEpgProgrammeProgressProvider: () -> Boolean = { false },
    onEpgProgrammePlayback: (Channel, EpgProgramme) -> Unit = { _, _ -> },
    onEpgProgrammeReserve: (Channel, EpgProgramme) -> Unit = { _, _ -> },
    isInTimeShiftProvider: () -> Boolean = { false },
    supportPlaybackProvider: (Channel) -> Boolean = { false },
    currentPlaybackEpgProgrammeProvider: () -> EpgProgramme? = { null },
    videoPlayerMetadataProvider: () -> VideoPlayer.Metadata = { VideoPlayer.Metadata() },
    channelFavoriteEnabledProvider: () -> Boolean = { false },
    channelFavoriteListVisibleProvider: () -> Boolean = { false },
    onChannelFavoriteListVisibleChange: (Boolean) -> Unit = {},
    onClose: () -> Unit = {},
) {
    val screenAutoCloseState = rememberScreenAutoCloseState(onTimeout = onClose)
    val channelGroupList = channelGroupListProvider()
    val channelFavoriteListVisible = remember { channelFavoriteListVisibleProvider() }
    val channelFavoriteEnabled = channelFavoriteEnabledProvider()

    val displayedChannelGroupList = remember(channelGroupList, channelFavoriteEnabled) {
        if (channelFavoriteEnabled)
            ChannelGroupList(listOf(ClassicPanelScreenFavoriteChannelGroup) + channelGroupList)
        else
            channelGroupList
    }

    var focusedChannelGroup by remember {
        mutableStateOf(
            if (channelFavoriteListVisible)
                ClassicPanelScreenFavoriteChannelGroup
            else
                channelGroupList[max(0, channelGroupList.channelGroupIdx(currentChannelProvider()))]
        )
    }
    var focusedChannel by remember { mutableStateOf(currentChannelProvider()) }
    var epgListVisible by remember { mutableStateOf(false) }

    var groupWidth by remember { mutableIntStateOf(0) }
    var channelListWidth by remember { mutableIntStateOf(0) }
    var epgListIsFocused by remember { mutableStateOf(false) }
    val targetOffset = when {
        !epgListVisible -> 0
        epgListIsFocused -> -groupWidth - channelListWidth
        else -> -groupWidth
    }
    val offsetXPx by animateIntAsState(
        targetValue = targetOffset,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 260f),
        label = "channel-guide",
    )

    ClassicChannelScreenWrapper(
        modifier = modifier,
        offset = { offsetXPx },
        targetOffset = targetOffset,
        onClose = onClose,
    ) {
        Row {
            ClassicChannelGroupItemList(
                modifier = Modifier.onSizeChanged { groupWidth = it.width },
                channelGroupListProvider = { displayedChannelGroupList },
                initialChannelGroupProvider = {
                    if (channelFavoriteListVisible)
                        ClassicPanelScreenFavoriteChannelGroup
                    else
                        channelGroupList.find { it.channelList.contains(currentChannelProvider()) }
                            ?: ChannelGroup()
                },
                onChannelGroupFocused = {
                    focusedChannelGroup = it
                    onChannelFavoriteListVisibleChange(it == ClassicPanelScreenFavoriteChannelGroup)
                },
                onUserAction = { screenAutoCloseState.active() },
            )

            ClassicChannelItemList(
                modifier = Modifier
                    .tvReveal(focusedChannelGroup.name, horizontal = true)
                    .onSizeChanged { channelListWidth = it.width }
                    .focusProperties {
                        exit = {
                            if (epgListVisible && it == FocusDirection.Left) {
                                epgListVisible = false
                                FocusRequester.Cancel
                            } else if (!epgListVisible && it == FocusDirection.Right) {
                                epgListVisible = true
                                FocusRequester.Cancel
                            } else {
                                FocusRequester.Default
                            }
                        }
                    },
                channelGroupProvider = { focusedChannelGroup },
                channelListProvider = {
                    if (focusedChannelGroup == ClassicPanelScreenFavoriteChannelGroup)
                        favoriteChannelListProvider()
                    else
                        focusedChannelGroup.channelList
                },
                epgListProvider = epgListProvider,
                initialChannelProvider = currentChannelProvider,
                onChannelSelected = onChannelSelected,
                onChannelFavoriteToggle = onChannelFavoriteToggle,
                onChannelFocused = { channel -> focusedChannel = channel },
                showEpgProgrammeProgressProvider = showEpgProgrammeProgressProvider,
                onUserAction = { screenAutoCloseState.active() },
                inFavoriteModeProvider = { focusedChannelGroup == ClassicPanelScreenFavoriteChannelGroup },
                showChannelLogoProvider = showChannelLogoProvider,
            )

            Visible({ epgListVisible }) {
                val currentEpgList = epgListProvider()
                val matchedEpgList = remember(currentEpgList, focusedChannel) {
                    currentEpgList.match(focusedChannel)
                }

                val currentReserveList = epgProgrammeReserveListProvider()
                val matchedReserveList = remember(currentReserveList, focusedChannel) {
                    EpgProgrammeReserveList(
                        currentReserveList.filter { it.channel == focusedChannel.name }
                    )
                }

                ClassicEpgItemList(
                    modifier = Modifier
                        .onFocusChanged { epgListIsFocused = it.hasFocus },
                    programmeListModifier = Modifier
                        .width(346.dp),
                    epgProvider = { matchedEpgList },
                    epgProgrammeReserveListProvider = { matchedReserveList },
                    supportPlaybackProvider = { supportPlaybackProvider(focusedChannel) },
                    currentPlaybackEpgProgrammeProvider = currentPlaybackEpgProgrammeProvider,
                    onEpgProgrammePlayback = { onEpgProgrammePlayback(focusedChannel, it) },
                    onEpgProgrammeReserve = { onEpgProgrammeReserve(focusedChannel, it) },
                    onUserAction = { screenAutoCloseState.active() },
                )
            }
            Visible({ !epgListVisible }) {
                ClassicPanelScreenShowEpgTip(
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .focusable(),
                    onTap = { epgListVisible = true },
                )
            }
        }
    }

    if (!epgListVisible) ChannelScreenTopRight(
        channelNumberProvider = {
            (channelGroupListProvider().channelIdx(currentChannelProvider()) + 1)
                .toString()
                .padStart(2, '0')
        },
    )

    AnimatedVisibility(!epgListVisible, enter = fadeIn(tween(180)), exit = fadeOut(tween(100))) {
        Box(Modifier.fillMaxSize()) {
            ChannelInfo(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .channelInfoWidth(if (showChannelLogoProvider()) 0.41f else 0.47f)
                    .padding(end = 24.dp, bottom = 20.dp)
                    .tvPanel()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                channelProvider = currentChannelProvider,
                channelUrlIdxProvider = currentChannelUrlIdxProvider,
                recentEpgProgrammeProvider = {
                    epgListProvider().recentProgramme(currentChannelProvider())
                },
                isInTimeShiftProvider = isInTimeShiftProvider,
                currentPlaybackEpgProgrammeProvider = currentPlaybackEpgProgrammeProvider,
                videoPlayerMetadataProvider = videoPlayerMetadataProvider,
                dense = true,
            )
        }
    }
}

@Composable
private fun ClassicChannelScreenWrapper(
    modifier: Modifier = Modifier,
    offset: () -> Int,
    targetOffset: Int,
    onClose: () -> Unit = {},
    content: @Composable () -> Unit = {},
) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color(0x69021223), 0.23f to Color.Transparent,
                1f to Color.Transparent
            )
        )
            .pointerInput(Unit) { detectTapGestures(onTap = { onClose() }) }
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Box(
            modifier = modifier
                .pointerInput(Unit) { detectTapGestures(onTap = { }) }
                .fillMaxHeight()
                .tvPanel()
                .animateContentSize(spring(dampingRatio = 1f, stiffness = 370f))
                .layout { measurable, constraints ->
                    val row = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth - targetOffset))
                    val width = (row.width + targetOffset).coerceIn(1, constraints.maxWidth)
                    layout(width, row.height) {
                        // Move the already measured row without remeasuring both TV lists per frame.
                        row.placeRelative(offset(), 0)
                    }
                },
        ) { content() }
    }
}

@Composable
private fun ClassicPanelScreenShowEpgTip(
    modifier: Modifier = Modifier,
    onTap: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTap() })
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = "查看節目指南",
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}

val ClassicPanelScreenFavoriteChannelGroup = ChannelGroup(name = "我的收藏")

@Preview(device = "id:Android TV (720p)")
@Composable
private fun ClassicChannelScreenPreview() {
    MyTVTheme {
        PreviewWithLayoutGrids {
            ClassicChannelScreen(
                channelGroupListProvider = { ChannelGroupList.EXAMPLE },
                currentChannelProvider = { ChannelGroupList.EXAMPLE.first().channelList.first() },
                epgListProvider = { EpgList.example(ChannelGroupList.EXAMPLE.channelList) },
                showEpgProgrammeProgressProvider = { true },
            )
        }
    }
}
