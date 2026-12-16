package top.yogiczy.mytv.tv.ui.screens.epgsource

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import top.yogiczy.mytv.core.data.entities.epgsource.EpgSource
import top.yogiczy.mytv.core.data.entities.epgsource.EpgSourceList
import top.yogiczy.mytv.core.data.utils.Constants
import top.yogiczy.mytv.tv.ui.screens.epgsource.components.EpgSourceItem
import top.yogiczy.mytv.tv.ui.screens.settings.components.SourcePicker
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.tooling.PreviewWithLayoutGrids

@Composable
fun EpgSourceScreen(
    modifier: Modifier = Modifier,
    epgSourceListProvider: () -> EpgSourceList = { EpgSourceList() },
    currentEpgSourceProvider: () -> EpgSource = { EpgSource() },
    onEpgSourceSelected: (EpgSource) -> Unit = {},
    onEpgSourceDeleted: (EpgSource) -> Unit = {},
    onClose: () -> Unit = {},
) {
    SourcePicker(
        modifier = modifier,
        title = "節目表來源",
        addLabel = "新增節目表",
        sources = Constants.EPG_SOURCE_LIST + epgSourceListProvider(),
        current = currentEpgSourceProvider(),
        onDelete = onEpgSourceDeleted,
        onClose = onClose,
    ) { itemModifier, source, selected, delete ->
        EpgSourceItem(
            modifier = itemModifier,
            epgSourceProvider = { source },
            isSelectedProvider = { selected },
            onSelected = { onEpgSourceSelected(source) },
            onDeleted = delete,
        )
    }
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun EpgSourceScreenPreview() {
    MyTVTheme {
        PreviewWithLayoutGrids {
            EpgSourceScreen(
                epgSourceListProvider = {
                    EpgSourceList(
                        listOf(
                            EpgSource(name = "EPG源1", url = "https://iptv-org.github.io/epg.xml"),
                            EpgSource(name = "EPG源2", url = "https://iptv-org.github.io/epg.xml"),
                        )
                    )
                },
                currentEpgSourceProvider = {
                    EpgSource(name = "EPG源1", url = "https://iptv-org.github.io/epg.xml")
                },
            )
        }
    }
}
