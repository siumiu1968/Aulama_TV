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
import top.yogiczy.mytv.core.util.utils.humanizeMs
import top.yogiczy.mytv.tv.ui.material.LocalPopupManager
import top.yogiczy.mytv.tv.ui.material.SimplePopup
import top.yogiczy.mytv.tv.ui.screens.components.SelectDialog
import top.yogiczy.mytv.tv.ui.screens.settings.SettingsViewModel
import top.yogiczy.mytv.tv.ui.screens.videoplayerdiaplaymode.VideoPlayerDisplayModeScreen
import top.yogiczy.mytv.tv.ui.utils.Configs
import androidx.compose.ui.platform.LocalContext

@Composable
fun SettingsCategoryVideoPlayer(
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel = viewModel(),
) {
    val context = LocalContext.current
    fun restartPlayback() {
        context.sendBroadcast(
            android.content.Intent("top.yogiczy.mytv.tv.RESTART_PLAY").setPackage(context.packageName)
        )
    }
    SettingsContentList(modifier) {
        item {
            SettingsListItem(
                modifier = Modifier.focusRequester(it),
                headlineContent = "延遲直播，減少卡頓",
                supportingContent = "支援的頻道最多延遲約 30 秒，下次轉台生效",
                trailingContent = { SettingsSwitch(settingsViewModel.videoPlayerLiveReserve) },
                onSelected = {
                    settingsViewModel.videoPlayerLiveReserve = !settingsViewModel.videoPlayerLiveReserve
                },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "IJK 畫面輸出",
                supportingContent = "Media3 及 4K 固定使用 SurfaceView",
                trailingContent = settingsViewModel.videoPlayerRenderMode.label,
                onSelected = {
                    if (settingsViewModel.videoPlayerRenderMode == Configs.VideoPlayerRenderMode.SURFACE_VIEW)
                        settingsViewModel.videoPlayerRenderMode =
                            Configs.VideoPlayerRenderMode.TEXTURE_VIEW
                    else
                        settingsViewModel.videoPlayerRenderMode =
                            Configs.VideoPlayerRenderMode.SURFACE_VIEW
                },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "使用軟件解碼",
                supportingContent = "IJK 非 4K 畫面用軟解，Media3 優先用音訊軟解",
                trailingContent = {
                    SettingsSwitch(settingsViewModel.videoPlayerForceSoftDecode)
                },
                onSelected = {
                    settingsViewModel.videoPlayerForceSoftDecode =
                        !settingsViewModel.videoPlayerForceSoftDecode
                    restartPlayback()
                },
            )
        }

        item {
            val popupManager = LocalPopupManager.current
            val focusRequester = remember { FocusRequester() }
            var visible by remember { mutableStateOf(false) }

            SettingsListItem(
                modifier = Modifier.focusRequester(focusRequester),
                headlineContent = "預設畫面比例",
                trailingContent = settingsViewModel.videoPlayerDisplayMode.label,
                onSelected = {
                    popupManager.push(focusRequester, true)
                    visible = true
                },
                remoteConfig = true,
            )

            SimplePopup(
                visibleProvider = { visible },
                onDismissRequest = { visible = false },
            ) {
                VideoPlayerDisplayModeScreen(
                    currentDisplayModeProvider = { settingsViewModel.videoPlayerDisplayMode },
                    onDisplayModeChanged = {
                        settingsViewModel.videoPlayerDisplayMode = it
                        visible = false
                    },
                )
            }
        }

        item {
            val popupManager = LocalPopupManager.current
            val focusRequester = remember { FocusRequester() }
            var visible by remember { mutableStateOf(false) }

            SettingsListItem(
                modifier = Modifier.focusRequester(focusRequester),
                headlineContent = "載入時限",
                supportingContent = "下次連線時生效，適用於網絡讀取及重連",
                trailingContent = settingsViewModel.videoPlayerLoadTimeout.humanizeMs(),
                onSelected = {
                    popupManager.push(focusRequester, true)
                    visible = true
                },
            )

            SelectDialog(
                visibleProvider = { visible },
                onDismissRequest = { visible = false },
                title = "載入時限",
                currentDataProvider = { settingsViewModel.videoPlayerLoadTimeout },
                dataListProvider = { listOf(3, 5, 10, 15, 20, 25, 30).map { it.toLong() * 1000 } },
                dataText = { it.humanizeMs() },
                onDataSelected = {
                    settingsViewModel.videoPlayerLoadTimeout = it
                    visible = false
                },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "播放器",
                supportingContent = "自動模式會記住播放流暢的方式",
                trailingContent = settingsViewModel.playerChoice?.label ?: "自動",
                onSelected = {
                    val next = when (settingsViewModel.playerChoice) {
                        null -> Configs.VideoPlayerType.MEDIA3
                        Configs.VideoPlayerType.MEDIA3 -> Configs.VideoPlayerType.IJK
                        Configs.VideoPlayerType.IJK -> null
                    }
                    settingsViewModel.choosePlayer(next)
                    restartPlayback()
                },
            )
        }

        playbackDiagnostics(settingsViewModel)
    }
}
