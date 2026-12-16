package top.yogiczy.mytv.tv.ui.screens.videoplayerdiaplaymode.components

import top.yogiczy.mytv.tv.ui.material.TvAction
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import top.yogiczy.mytv.tv.ui.material.TvLazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yogiczy.mytv.tv.ui.screens.videoplayer.VideoPlayerDisplayMode
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents
import kotlin.math.max

@Composable
fun VideoPlayerDisplayModeItemList(
    modifier: Modifier = Modifier,
    displayModeListProvider: () -> ImmutableList<VideoPlayerDisplayMode> = { persistentListOf() },
    currentDisplayModeProvider: () -> VideoPlayerDisplayMode = { VideoPlayerDisplayMode.ORIGINAL },
    onSelected: (VideoPlayerDisplayMode) -> Unit = {},
    onApplyToGlobal: (() -> Unit)? = null,
    onUserAction: () -> Unit = {},
) {
    val displayModeList = displayModeListProvider()

    val listState =
        rememberLazyListState(max(0, displayModeList.indexOf(currentDisplayModeProvider()) - 2))

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { _ -> onUserAction() }
    }

    TvLazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(displayModeList) { displayMode ->
            VideoPlayerDisplayModeItem(
                displayModeProvider = { displayMode },
                isSelectedProvider = { displayMode == currentDisplayModeProvider() },
                onSelected = { onSelected(displayMode) },
            )
        }

        if (onApplyToGlobal != null) {
            item {
                TvAction(
                    text = "套用至所有頻道",
                    modifier = Modifier.fillMaxWidth().handleKeyEvents(onSelect = onApplyToGlobal),
                    onClick = onApplyToGlobal,
                )
            }
        }
    }
}

@Preview
@Composable
private fun VideoPlayerDisplayModeItemListPreview() {
    MyTVTheme {
        VideoPlayerDisplayModeItemList(
            displayModeListProvider = {
                VideoPlayerDisplayMode.entries.toPersistentList()
            },
            currentDisplayModeProvider = { VideoPlayerDisplayMode.ORIGINAL },
        )
    }
}
