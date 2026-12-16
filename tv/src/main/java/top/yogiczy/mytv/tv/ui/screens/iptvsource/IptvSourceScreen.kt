package top.yogiczy.mytv.tv.ui.screens.iptvsource

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import top.yogiczy.mytv.core.data.entities.iptvsource.IptvSource
import top.yogiczy.mytv.core.data.entities.iptvsource.IptvSourceList
import top.yogiczy.mytv.core.data.utils.Constants
import top.yogiczy.mytv.tv.ui.screens.iptvsource.components.IptvSourceItem
import top.yogiczy.mytv.tv.ui.screens.settings.components.SourcePicker
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.tooling.PreviewWithLayoutGrids

@Composable
fun IptvSourceScreen(
    modifier: Modifier = Modifier,
    iptvSourceListProvider: () -> IptvSourceList = { IptvSourceList() },
    currentIptvSourceProvider: () -> IptvSource = { IptvSource() },
    onIptvSourceSelected: (IptvSource) -> Unit = {},
    onIptvSourceDeleted: (IptvSource) -> Unit = {},
    onClose: () -> Unit = {},
) {
    SourcePicker(
        modifier = modifier,
        title = "直播來源",
        addLabel = "新增直播來源",
        sources = Constants.IPTV_SOURCE_LIST + iptvSourceListProvider(),
        current = currentIptvSourceProvider(),
        onDelete = onIptvSourceDeleted,
        onClose = onClose,
    ) { itemModifier, source, selected, delete ->
        IptvSourceItem(
            modifier = itemModifier,
            iptvSourceProvider = { source },
            isSelectedProvider = { selected },
            onSelected = { onIptvSourceSelected(source) },
            onDeleted = delete,
        )
    }
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun IptvSourceScreenPreview() {
    MyTVTheme {
        PreviewWithLayoutGrids {
            IptvSourceScreen(
                iptvSourceListProvider = {
                    IptvSourceList(
                        listOf(
                            IptvSource(name = "直播源1", url = "http://1.2.3.4/iptv.m3u"),
                            IptvSource(name = "直播源2", url = "http://1.2.3.4/iptv.m3u"),
                        )
                    )
                },
                currentIptvSourceProvider = {
                    IptvSource(name = "直播源1", url = "http://1.2.3.4/iptv.m3u")
                },
            )
        }
    }
}
