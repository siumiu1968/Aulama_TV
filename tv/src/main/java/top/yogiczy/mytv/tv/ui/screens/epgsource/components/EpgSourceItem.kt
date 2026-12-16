package top.yogiczy.mytv.tv.ui.screens.epgsource.components

import top.yogiczy.mytv.tv.ui.theme.tvFocusLift
import top.yogiczy.mytv.tv.ui.theme.TvRowShape
import top.yogiczy.mytv.tv.ui.theme.tvListColors
import androidx.tv.material3.ListItemDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.tv.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.Text
import top.yogiczy.mytv.core.data.entities.epgsource.EpgSource
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents

@Composable
fun EpgSourceItem(
    modifier: Modifier = Modifier,
    epgSourceProvider: () -> EpgSource,
    isSelectedProvider: () -> Boolean = { false },
    onSelected: () -> Unit = {},
    onDeleted: () -> Unit = {},
) {
    val epgSource = epgSourceProvider()
    val isSelected = isSelectedProvider()

    ListItem(
        modifier = modifier.tvFocusLift(amount = 0f)
            .handleKeyEvents(
                onSelect = onSelected,
                onLongSelect = onDeleted,
            ),
        selected = isSelected,
        shape = ListItemDefaults.shape(shape = TvRowShape),
        colors = tvListColors(),
        scale = ListItemDefaults.scale(focusedScale = 1f, pressedScale = 1f),
        onClick = onSelected,
        headlineContent = { Text(epgSource.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                epgSource.url.substringBefore("?"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            if (isSelected) Icon(Icons.Default.Check, "已選擇")
        },
    )
}

@Preview
@Composable
private fun EpgSourceItemPreview() {
    MyTVTheme {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EpgSourceItem(
                epgSourceProvider = {
                    EpgSource(
                        name = "EPG源1", url = "https://iptv-org.github.io/epg.xml"
                    )
                },
                isSelectedProvider = { true },
            )
            EpgSourceItem(
                epgSourceProvider = {
                    EpgSource(
                        name = "EPG源1", url = "https://iptv-org.github.io/epg.xml"
                    )
                },
            )
        }
    }
}
