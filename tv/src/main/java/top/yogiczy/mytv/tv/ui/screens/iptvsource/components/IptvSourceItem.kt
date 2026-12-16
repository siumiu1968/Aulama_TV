package top.yogiczy.mytv.tv.ui.screens.iptvsource.components

import top.yogiczy.mytv.tv.ui.theme.tvFocusLift
import top.yogiczy.mytv.tv.ui.theme.TvRowShape
import top.yogiczy.mytv.tv.ui.theme.tvListColors
import androidx.tv.material3.ListItemDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.tv.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItem
import androidx.tv.material3.Text
import top.yogiczy.mytv.core.data.entities.iptvsource.IptvSource
import top.yogiczy.mytv.tv.ui.material.Tag
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents

@Composable
fun IptvSourceItem(
    modifier: Modifier = Modifier,
    iptvSourceProvider: () -> IptvSource,
    isSelectedProvider: () -> Boolean = { false },
    onSelected: () -> Unit = {},
    onDeleted: () -> Unit = {},
) {
    val iptvSource = iptvSourceProvider()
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
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(iptvSource.name, maxLines = 1, overflow = TextOverflow.Ellipsis)

                Tag(if (iptvSource.isLocal) "本地" else "遠程")
            }
        },
        supportingContent = {
            Text(
                iptvSource.url.substringBefore("?"),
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
private fun IptvSourceItemPreview() {
    MyTVTheme {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IptvSourceItem(
                iptvSourceProvider = {
                    IptvSource(
                        name = "直播源1",
                        url = "https://gh.con.sh/https://raw.githubusercontent.com/yuanzl77/IPTV/main/live.m3u"
                    )
                },
                isSelectedProvider = { true },
            )

            IptvSourceItem(
                iptvSourceProvider = {
                    IptvSource(
                        name = "直播源1",
                        url = "https://gh.con.sh/https://raw.githubusercontent.com/yuanzl77/IPTV/main/live.m3u"
                    )
                },
            )
        }
    }
}
