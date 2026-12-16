package top.yogiczy.mytv.tv.ui.screens.epg.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import top.yogiczy.mytv.tv.ui.material.TvLazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yogiczy.mytv.tv.ui.screens.settings.LocalSettings
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.utils.ifElse
import top.yogiczy.mytv.tv.ui.utils.saveFocusRestorer
import kotlin.math.max

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun EpgDayItemList(
    modifier: Modifier = Modifier,
    dayListProvider: () -> ImmutableList<String> = { persistentListOf() },
    currentDayProvider: () -> String = { "" },
    onDaySelected: (String) -> Unit = {},
    onUserAction: () -> Unit = {},
) {
    val dayList = dayListProvider()
    val currentDay = currentDayProvider()

    val itemFocusRequesterList = androidx.compose.runtime.remember(dayList) {
        List(dayList.size) { FocusRequester() }
    }
    val listState = rememberLazyListState(max(0, dayList.indexOf(currentDay) - 2))
    val currentDayIndex = dayList.indexOf(currentDay).coerceAtLeast(0)

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { _ -> onUserAction() }
    }

    TvLazyColumn(
        modifier = modifier.ifElse(
            LocalSettings.current.uiFocusOptimize,
            Modifier.saveFocusRestorer {
                itemFocusRequesterList.getOrElse(currentDayIndex) { FocusRequester.Default }
            },
        ),
        state = listState,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(dayList) { index, day ->
            EpgDayItem(
                modifier = Modifier.focusRequester(itemFocusRequesterList[index]),
                dayProvider = { day },
                isSelectedProvider = { day == currentDay },
                onDaySelected = { onDaySelected(day) },
            )
        }
    }
}

@Preview
@Composable
private fun EpgDayItemListPreview() {
    MyTVTheme {
        EpgDayItemList(
            modifier = Modifier.padding(20.dp),
            dayListProvider = {
                persistentListOf(
                    "週一 01-01",
                    "週二 02-02",
                    "週三 03-03",
                    "週四 04-04",
                    "週五 05-05",
                )
            },
            currentDayProvider = { "週二 02-02" },
        )
    }
}
