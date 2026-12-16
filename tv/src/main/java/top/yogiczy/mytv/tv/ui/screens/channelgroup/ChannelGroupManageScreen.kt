package top.yogiczy.mytv.tv.ui.screens.channelgroup

import androidx.tv.material3.Border
import androidx.compose.foundation.layout.Box
import top.yogiczy.mytv.tv.ui.theme.TvRowShape
import top.yogiczy.mytv.tv.ui.theme.tvFocusLift
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import top.yogiczy.mytv.tv.ui.material.TvLazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import top.yogiczy.mytv.core.data.entities.channel.ChannelGroupList
import top.yogiczy.mytv.tv.ui.material.Drawer
import top.yogiczy.mytv.tv.ui.material.DrawerPosition
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.theme.colors
import top.yogiczy.mytv.tv.ui.tooling.PreviewWithLayoutGrids
import top.yogiczy.mytv.tv.ui.utils.focusOnLaunchedSaveable
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents
import top.yogiczy.mytv.tv.ui.utils.ifElse

@Composable
fun ChannelGroupManageScreen(
    modifier: Modifier = Modifier,
    channelGroupListProvider: () -> ImmutableList<String> = { persistentListOf() },
    channelGroupHiddenListProvider: () -> ImmutableList<String> = { persistentListOf() },
    onChannelGroupHiddenListChange: (List<String>) -> Unit = {},
    onClose: () -> Unit = {},
) {
    val channelGroupList = channelGroupListProvider()

    Drawer(
        position = DrawerPosition.Bottom,
        onDismissRequest = onClose,
        header = { Text("頻道分組管理") },
    ) {
        TvLazyVerticalGrid(
            modifier = modifier,
            columns = GridCells.Fixed(6),
            contentPadding = PaddingValues(4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(channelGroupList) { index, group ->
                ChannelGroupManageItem(
                    modifier = Modifier.ifElse(
                        index == 0,
                        Modifier.focusOnLaunchedSaveable(),
                    ),
                    groupProvider = { group },
                    isHiddenProvider = { channelGroupHiddenListProvider().contains(group) },
                    onToggleHidden = {
                        val channelGroupHiddenList = channelGroupHiddenListProvider()

                        onChannelGroupHiddenListChange(
                            if (channelGroupHiddenList.contains(group)) {
                                channelGroupHiddenList - group
                            } else {
                                channelGroupHiddenList + group
                            }
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ChannelGroupManageItem(
    modifier: Modifier = Modifier,
    groupProvider: () -> String = { "" },
    isHiddenProvider: () -> Boolean = { false },
    onToggleHidden: () -> Unit = {},
) {
    val group = groupProvider()
    val isHidden = isHiddenProvider()

    var isFocused by remember { mutableStateOf(false) }

    Card(
        onClick = onToggleHidden,
        modifier = modifier.tvFocusLift()
            .onFocusChanged {
                isFocused = it.isFocused || it.hasFocus
            }
            .handleKeyEvents(onSelect = onToggleHidden),
        shape = CardDefaults.shape(shape = TvRowShape),
        border = CardDefaults.border(focusedBorder = Border.None, pressedBorder = Border.None),
        colors = CardDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .18f),
            focusedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = group,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .ifElse(isFocused, Modifier.basicMarquee()),
            )

            if (isHidden) {
                Icon(
                    Icons.Default.VisibilityOff,
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.CenterEnd).size(16.dp),
                )
            }
        }
    }
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun ChannelGroupManageScreenPreview() {
    MyTVTheme {
        PreviewWithLayoutGrids {
            ChannelGroupManageScreen(
                channelGroupListProvider = {
                    ChannelGroupList.EXAMPLE.map { it.name }.let {
                        it + "•央視「IPV6」"
                    }.toPersistentList()
                },
                channelGroupHiddenListProvider = {
                    persistentListOf(
                        "頻道分組1",
                        "頻道分組3",
                        "頻道分組5",
                        "頻道分組6",
                        "•央視「IPV6」",
                    )
                },
            )
        }
    }
}
