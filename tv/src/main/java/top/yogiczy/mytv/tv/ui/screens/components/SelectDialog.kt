package top.yogiczy.mytv.tv.ui.screens.components

import androidx.tv.material3.Border
import top.yogiczy.mytv.tv.ui.theme.TvRowShape
import top.yogiczy.mytv.tv.ui.theme.tvFocusLift
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import top.yogiczy.mytv.tv.ui.material.TvLazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import top.yogiczy.mytv.core.util.utils.humanizeMs
import top.yogiczy.mytv.tv.ui.material.Drawer
import top.yogiczy.mytv.tv.ui.material.DrawerPosition
import top.yogiczy.mytv.tv.ui.material.PopupHandleableApplication
import top.yogiczy.mytv.tv.ui.material.SimplePopup
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.theme.colors
import top.yogiczy.mytv.tv.ui.tooling.PreviewWithLayoutGrids
import top.yogiczy.mytv.tv.ui.utils.focusOnLaunchedSaveable
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents
import top.yogiczy.mytv.tv.ui.utils.ifElse
import kotlin.math.max

@Composable
fun <T> SelectDialog(
    modifier: Modifier = Modifier,
    title: String,
    currentDataProvider: () -> T,
    dataListProvider: () -> List<T>,
    dataText: (T) -> String,
    onDataSelected: (T) -> Unit = {},
    visibleProvider: () -> Boolean = { true },
    onDismissRequest: (() -> Unit)? = null,
) {
    val currentData = currentDataProvider()
    val dataList = dataListProvider()

    SimplePopup(
        visibleProvider = visibleProvider,
        onDismissRequest = onDismissRequest,
    ) {
        Drawer(
            position = DrawerPosition.Bottom,
            onDismissRequest = onDismissRequest,
            header = { Text(title) },
        ) {
            TvLazyVerticalGrid(
                modifier = modifier,
                columns = GridCells.Fixed(10),
                contentPadding = PaddingValues(4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(dataList) { index, data ->
                    SelectDialogItem(
                        modifier = Modifier.ifElse(
                            index == max(0, dataList.indexOf(currentData)),
                            Modifier.focusOnLaunchedSaveable(),
                        ),
                        text = dataText(data),
                        onSelected = { onDataSelected(data) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectDialogItem(
    modifier: Modifier = Modifier,
    text: String,
    onSelected: () -> Unit = {},
) {
    Card(
        onClick = onSelected,
        modifier = modifier.tvFocusLift()
            .handleKeyEvents(onSelect = onSelected),
        shape = CardDefaults.shape(shape = TvRowShape),
        border = CardDefaults.border(focusedBorder = Border.None, pressedBorder = Border.None),
        colors = CardDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .18f),
            focusedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 12.dp),
        )
    }
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun SelectDialogPreview() {
    MyTVTheme {
        PreviewWithLayoutGrids {
            PopupHandleableApplication {
                SelectDialog(
                    title = "直播源緩存時間",
                    currentDataProvider = { 0L },
                    dataListProvider = {
                        (0..<24).map { it * 1000L * 60 * 60 }
                            .plus((1..15).map { it * 1000L * 60 * 60 * 24 })
                            .plus(listOf(Long.MAX_VALUE))
                    },
                    dataText = {
                        when (it) {
                            0L -> "不緩存"
                            Long.MAX_VALUE -> "永久"
                            else -> it.humanizeMs()
                        }
                    },
                )
            }
        }
    }
}
