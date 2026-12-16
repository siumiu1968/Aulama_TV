package top.yogiczy.mytv.tv.ui.screens.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import top.yogiczy.mytv.tv.ui.material.Drawer
import top.yogiczy.mytv.tv.ui.material.DrawerPosition
import top.yogiczy.mytv.tv.ui.material.TvAction
import top.yogiczy.mytv.tv.ui.material.TvLazyColumn
import top.yogiczy.mytv.tv.ui.utils.focusOnLaunchedSaveable
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents

/** Keep the add action and the QR window independent of recycled source rows. */
@Composable
internal fun <T> SourcePicker(
    modifier: Modifier,
    title: String,
    addLabel: String,
    sources: List<T>,
    current: T,
    onDelete: (T) -> Unit,
    onClose: () -> Unit,
    row: @Composable (Modifier, T, Boolean, () -> Unit) -> Unit,
) {
    val currentIndex = sources.indexOf(current)
    val list = rememberLazyListState((currentIndex - 2).coerceAtLeast(0))
    val focus = LocalFocusManager.current
    val add = remember { FocusRequester() }
    var scanning by remember { mutableStateOf(false) }
    var restoreAdd by remember { mutableStateOf(false) }
    val open = { scanning = true }
    Drawer(
        position = DrawerPosition.Bottom,
        settingsPanel = true,
        onDismissRequest = onClose,
        header = { Text(title) },
    ) {
        TvLazyColumn(
            modifier = modifier.height(240.dp),
            state = list,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            lightweightEdges = true,
        ) {
            itemsIndexed(sources) { index, source ->
                val initial = if (index == currentIndex.coerceAtLeast(0)) {
                    Modifier.focusOnLaunchedSaveable()
                } else Modifier
                row(initial, source, index == currentIndex) {
                    if (index == sources.lastIndex) focus.moveFocus(FocusDirection.Up)
                    onDelete(source)
                }
            }
            item(key = "add-source") {
                TvAction(
                    text = addLabel,
                    modifier = Modifier.fillMaxWidth().focusRequester(add).handleKeyEvents(onSelect = open),
                    stationary = true,
                    onClick = open,
                )
            }
        }
    }

    // A separate Android window consumes Back without popping the settings
    // drawer's focus stack. The phone may have added rows while it was open.
    if (scanning) {
        Dialog(onDismissRequest = { scanning = false; restoreAdd = true }) {
            SettingsCategoryPush()
        }
    }
    if (restoreAdd) {
        LaunchedEffect(sources.size) {
            if (list.layoutInfo.visibleItemsInfo.none { it.key == "add-source" }) {
                list.scrollToItem(sources.size)
            }
            withFrameNanos { }
            add.requestFocus()
            restoreAdd = false
        }
    }
}
