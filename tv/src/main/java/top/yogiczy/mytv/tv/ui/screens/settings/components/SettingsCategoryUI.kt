package top.yogiczy.mytv.tv.ui.screens.settings.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.viewmodel.compose.viewModel
import top.yogiczy.mytv.core.data.utils.Constants
import top.yogiczy.mytv.core.util.utils.humanizeMs
import top.yogiczy.mytv.tv.ui.material.LocalPopupManager
import top.yogiczy.mytv.tv.ui.screens.components.SelectDialog
import top.yogiczy.mytv.tv.ui.screens.settings.SettingsViewModel
import top.yogiczy.mytv.tv.ui.utils.Configs
import java.text.DecimalFormat

@Composable
fun SettingsCategoryUI(
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel = viewModel(),
) {
    SettingsContentList(modifier) {
        item {
            SettingsListItem(
                modifier = Modifier.focusRequester(it),
                headlineContent = "節目進度",
                supportingContent = "在台名下方顯示節目進度",
                trailingContent = {
                    SettingsSwitch(settingsViewModel.uiShowEpgProgrammeProgress)
                },
                onSelected = {
                    settingsViewModel.uiShowEpgProgrammeProgress =
                        !settingsViewModel.uiShowEpgProgrammeProgress
                },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "顯示台徽",
                trailingContent = {
                    SettingsSwitch(settingsViewModel.uiShowChannelLogo)
                },
                onSelected = {
                    settingsViewModel.uiShowChannelLogo = !settingsViewModel.uiShowChannelLogo
                },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "經典選台選單",
                supportingContent = "並排顯示分類、頻道和節目表",
                trailingContent = {
                    SettingsSwitch(settingsViewModel.uiUseClassicPanelScreen)
                },
                onSelected = {
                    settingsViewModel.uiUseClassicPanelScreen =
                        !settingsViewModel.uiUseClassicPanelScreen
                },
            )
        }

        item {
            val timeShowRangeSeconds = Constants.UI_TIME_SCREEN_SHOW_DURATION / 1000

            SettingsListItem(
                headlineContent = "時間顯示",
                supportingContent = when (settingsViewModel.uiTimeShowMode) {
                    Configs.UiTimeShowMode.HIDDEN -> "不顯示時間"
                    Configs.UiTimeShowMode.ALWAYS -> "總是顯示時間"
                    Configs.UiTimeShowMode.EVERY_HOUR -> "整點前後 ${timeShowRangeSeconds} 秒顯示時間"
                    Configs.UiTimeShowMode.HALF_HOUR -> "每半小時前後 ${timeShowRangeSeconds} 秒顯示時間"
                },
                trailingContent = when (settingsViewModel.uiTimeShowMode) {
                    Configs.UiTimeShowMode.HIDDEN -> "隱藏"
                    Configs.UiTimeShowMode.ALWAYS -> "常顯"
                    Configs.UiTimeShowMode.EVERY_HOUR -> "整點"
                    Configs.UiTimeShowMode.HALF_HOUR -> "每半小時"
                },
                onSelected = {
                    settingsViewModel.uiTimeShowMode =
                        Configs.UiTimeShowMode.entries.let {
                            it[(it.indexOf(settingsViewModel.uiTimeShowMode) + 1) % it.size]
                        }
                },
            )
        }

        item {
            val popupManager = LocalPopupManager.current
            val focusRequester = remember { FocusRequester() }
            var visible by remember { mutableStateOf(false) }

            SettingsListItem(
                modifier = Modifier.focusRequester(focusRequester),
                headlineContent = "自動收起選單",
                supportingContent = "適用於選台和快捷操作選單",
                trailingContent = settingsViewModel.uiScreenAutoCloseDelay.humanizeMs(),
                onSelected = {
                    popupManager.push(focusRequester, true)
                    visible = true
                },
                remoteConfig = true,
            )

            SelectDialog(
                visibleProvider = { visible },
                onDismissRequest = { visible = false },
                title = "自動收起選單",
                currentDataProvider = { settingsViewModel.uiScreenAutoCloseDelay },
                dataListProvider = { listOf(5, 10, 15, 20, 25, 30).map { it.toLong() * 1000 } },
                dataText = { it.humanizeMs() },
                onDataSelected = {
                    settingsViewModel.uiScreenAutoCloseDelay = it
                    visible = false
                },
            )
        }

        item {
            val popupManager = LocalPopupManager.current
            val focusRequester = remember { FocusRequester() }
            var visible by remember { mutableStateOf(false) }

            SettingsListItem(
                modifier = Modifier.focusRequester(focusRequester),
                headlineContent = "介面大小",
                trailingContent = when (settingsViewModel.uiDensityScaleRatio) {
                    0f -> "自適應"
                    else -> "×${DecimalFormat("#.#").format(settingsViewModel.uiDensityScaleRatio)}"
                },
                onSelected = {
                    popupManager.push(focusRequester, true)
                    visible = true
                },
                remoteConfig = true,
            )

            SelectDialog(
                visibleProvider = { visible },
                onDismissRequest = { visible = false },
                title = "介面大小",
                currentDataProvider = { settingsViewModel.uiDensityScaleRatio },
                dataListProvider = { listOf(0f) + (5..20).map { it * 0.1f } },
                dataText = {
                    when (it) {
                        0f -> "自適應"
                        else -> "×${DecimalFormat("#.#").format(it)}"
                    }
                },
                onDataSelected = {
                    settingsViewModel.uiDensityScaleRatio = it
                    visible = false
                },
            )
        }

        item {
            val popupManager = LocalPopupManager.current
            val focusRequester = remember { FocusRequester() }
            var visible by remember { mutableStateOf(false) }

            SettingsListItem(
                modifier = Modifier.focusRequester(focusRequester),
                headlineContent = "字體大小",
                trailingContent = "×${DecimalFormat("#.#").format(settingsViewModel.uiFontScaleRatio)}",
                onSelected = {
                    popupManager.push(focusRequester, true)
                    visible = true
                },
                remoteConfig = true,
            )

            SelectDialog(
                visibleProvider = { visible },
                onDismissRequest = { visible = false },
                title = "字體大小",
                currentDataProvider = { settingsViewModel.uiFontScaleRatio },
                dataListProvider = { (5..20).map { it * 0.1f } },
                dataText = { "×${DecimalFormat("#.#").format(it)}" },
                onDataSelected = {
                    settingsViewModel.uiFontScaleRatio = it
                    visible = false
                },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "焦點優化",
                supportingContent = "觸控操作不穩定時可關閉",
                trailingContent = {
                    SettingsSwitch(settingsViewModel.uiFocusOptimize)
                },
                onSelected = {
                    settingsViewModel.uiFocusOptimize = !settingsViewModel.uiFocusOptimize
                },
            )
        }
    }
}
