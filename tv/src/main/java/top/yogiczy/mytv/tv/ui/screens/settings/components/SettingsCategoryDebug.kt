package top.yogiczy.mytv.tv.ui.screens.settings.components

import androidx.compose.foundation.lazy.LazyListScope
import top.yogiczy.mytv.tv.ui.screens.settings.SettingsViewModel

internal fun LazyListScope.playbackDiagnostics(
    settingsViewModel: SettingsViewModel,
) {
    item {
        SettingsListItem(
            headlineContent = "顯示介面幀率",
            supportingContent = "在左上角顯示介面更新速度",
            trailingContent = {
                SettingsSwitch(settingsViewModel.debugShowFps)
            },
            onSelected = {
                settingsViewModel.debugShowFps = !settingsViewModel.debugShowFps
            },
        )
    }

    item {
        SettingsListItem(
            headlineContent = "顯示播放資訊",
            supportingContent = "顯示編碼、解碼器及取樣率",
            trailingContent = {
                SettingsSwitch(settingsViewModel.debugShowVideoPlayerMetadata)
            },
            onSelected = {
                settingsViewModel.debugShowVideoPlayerMetadata =
                    !settingsViewModel.debugShowVideoPlayerMetadata
            },
        )
    }

    if (settingsViewModel.debugShowLayoutGrids) item {
        SettingsListItem(
            headlineContent = "顯示佈局網格",
            trailingContent = {
                SettingsSwitch(settingsViewModel.debugShowLayoutGrids)
            },
            onSelected = {
                settingsViewModel.debugShowLayoutGrids = !settingsViewModel.debugShowLayoutGrids
            },
        )
    }
}
