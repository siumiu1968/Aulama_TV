package top.yogiczy.mytv.tv.ui.screens.channelurl.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import top.yogiczy.mytv.tv.ui.material.TvLazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yogiczy.mytv.core.data.entities.channel.Channel
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import kotlin.math.max

@Composable
fun ChannelUrlItemList(
    modifier: Modifier = Modifier,
    urlListProvider: () -> ImmutableList<String> = { persistentListOf() },
    currentUrlProvider: () -> String = { "" },
    qualityLabelProvider: (Int) -> String = { "" },
    priorityUrlsProvider: () -> List<String> = { emptyList() },
    entryFocusRequester: FocusRequester? = null,
    focusSelectedOnLaunch: Boolean = true,
    onSelected: (String) -> Unit = {},
    onPriorityToggle: (String) -> Unit = {},
    onUserAction: () -> Unit = {},
) {
    val urlList = urlListProvider()
    val priorityUrls = priorityUrlsProvider()
    val currentUrlIndex = urlList.indexOf(currentUrlProvider()).takeIf { it >= 0 } ?: 0

    val listState = rememberLazyListState(max(0, currentUrlIndex - 2))

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { _ -> onUserAction() }
    }

    TvLazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(vertical = 10.dp, horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(urlList) { index, url ->
            ChannelUrlItem(
                urlProvider = { url },
                urlIdxProvider = { index },
                qualityLabel = qualityLabelProvider(index),
                isSelectedProvider = { url == currentUrlProvider() },
                priorityRankProvider = {
                    priorityUrls.indexOf(url).takeIf { it >= 0 }?.plus(1)
                },
                externalRowFocusRequester = entryFocusRequester.takeIf {
                    index == currentUrlIndex
                },
                focusSelectedOnLaunch = focusSelectedOnLaunch,
                onSelected = { onSelected(url) },
                onPriorityToggle = {
                    onUserAction()
                    onPriorityToggle(url)
                },
            )
        }
    }
}

@Preview
@Composable
private fun ChannelUrlItemListPreview() {
    MyTVTheme {
        ChannelUrlItemList(
            urlListProvider = {
                Channel.EXAMPLE.urlList.toPersistentList()
            },
            currentUrlProvider = { Channel.EXAMPLE.urlList.first() },
        )
    }
}
