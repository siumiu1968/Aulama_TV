package top.yogiczy.mytv.tv.ui.screens.settings.components

import androidx.compose.foundation.lazy.LazyListScope
import top.yogiczy.mytv.tv.ui.screens.settings.SettingsViewModel

internal fun LazyListScope.favoriteSettings(
    settingsViewModel: SettingsViewModel,
) {
    item {
        SettingsListItem(
            headlineContent = "啟用收藏",
            trailingContent = {
                SettingsSwitch(settingsViewModel.iptvChannelFavoriteEnable)
            },
            onSelected = {
                settingsViewModel.iptvChannelFavoriteEnable =
                    !settingsViewModel.iptvChannelFavoriteEnable
                if (!settingsViewModel.iptvChannelFavoriteEnable) {
                    settingsViewModel.iptvChannelFavoriteListVisible = false
                }
            },
        )
    }

    if (!settingsViewModel.iptvChannelFavoriteEnable) return

    item {
        SettingsListItem(
            headlineContent = "收藏換台範圍",
            supportingContent = if (settingsViewModel.iptvChannelFavoriteChangeBoundaryJumpOut)
                "到達列表盡頭後繼續切換其他頻道"
            else
                "只在收藏列表內循環換台",
            trailingContent = {
                SettingsSwitch(settingsViewModel.iptvChannelFavoriteChangeBoundaryJumpOut)
            },
            onSelected = {
                settingsViewModel.iptvChannelFavoriteChangeBoundaryJumpOut =
                    !settingsViewModel.iptvChannelFavoriteChangeBoundaryJumpOut
            },
        )
    }

    if (settingsViewModel.iptvChannelFavoriteList.isNotEmpty()) item {
        SettingsListItem(
            headlineContent = "清除全部收藏",
            supportingContent = "長按確定清除",
            trailingContent = "${settingsViewModel.iptvChannelFavoriteList.size} 個頻道",
            onLongSelected = {
                settingsViewModel.iptvChannelFavoriteList = emptySet()
                settingsViewModel.iptvChannelFavoriteListVisible = false
            },
        )
    }
}
