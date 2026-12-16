package top.yogiczy.mytv.tv.ui.screens.settings.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.viewmodel.compose.viewModel
import top.yogiczy.mytv.tv.ui.screens.settings.SettingsViewModel

@Composable
fun SettingsCategoryApp(
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel = viewModel(),
) {
    SettingsContentList(modifier) {
        item {
            SettingsListItem(
                modifier = Modifier.focusRequester(it),
                headlineContent = "開機自動啟動",
                supportingContent = "視乎電視型號及系統權限",
                trailingContent = {
                    SettingsSwitch(settingsViewModel.appBootLaunch)
                },
                onSelected = {
                    settingsViewModel.appBootLaunch = !settingsViewModel.appBootLaunch
                },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "開場音效",
                trailingContent = { SettingsSwitch(settingsViewModel.appOpeningSound) },
                onSelected = { settingsViewModel.appOpeningSound = !settingsViewModel.appOpeningSound },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "操作音效",
                supportingContent = "移動焦點及確認選項",
                trailingContent = { SettingsSwitch(settingsViewModel.appControlSounds) },
                onSelected = { settingsViewModel.appControlSounds = !settingsViewModel.appControlSounds },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "遠端設定",
                supportingContent = "在同一網絡下用手機掃碼設定",
                remoteConfig = true,
            )
        }
    }
}
