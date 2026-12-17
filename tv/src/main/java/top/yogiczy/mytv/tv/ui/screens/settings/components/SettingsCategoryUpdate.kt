package top.yogiczy.mytv.tv.ui.screens.settings.components

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import top.yogiczy.mytv.tv.ui.material.Snackbar
import top.yogiczy.mytv.tv.ui.material.SnackbarType
import top.yogiczy.mytv.tv.ui.screens.settings.SettingsViewModel
import top.yogiczy.mytv.tv.ui.screens.update.UpdatePolicy
import top.yogiczy.mytv.tv.ui.screens.update.UpdateViewModel

@Composable
fun SettingsCategoryUpdate(
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel = viewModel(),
    updateViewModel: UpdateViewModel = viewModel(),
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentVersion = remember {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    }
    val policy = UpdatePolicy(context.packageName, currentVersion)
    var canInstallUpdates by remember { mutableStateOf(false) }
    if (policy.canInstall && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            canInstallUpdates = context.packageManager.canRequestPackageInstalls()
        }
    }

    SettingsContentList(modifier) {
        item {
            val channels = linkedMapOf(
                "stable" to "GitHub 正式版",
                "beta" to "GitHub 搶先版",
            )

            SettingsListItem(
                modifier = Modifier.focusRequester(it),
                headlineContent = "更新通道",
                supportingContent = if (policy.canInstall) "從 GitHub 檢查 Android TV 更新"
                else "預覽版只供查看更新，無法安裝其他版本。",
                trailingContent = channels[settingsViewModel.updateChannel] ?: "GitHub 正式版",
                onSelected = {
                    if (updateViewModel.isChecking || updateViewModel.isUpdating) {
                        Snackbar.show("請等待更新檢查或下載完成")
                        return@SettingsListItem
                    }
                    val keys = channels.keys.toList()
                    val currentIndex = keys.indexOf(settingsViewModel.updateChannel).coerceAtLeast(0)
                    settingsViewModel.updateChannel = keys[(currentIndex + 1) % keys.size]
                },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "檢查更新",
                supportingContent = "目前版本 v$currentVersion",
                trailingContent = when {
                    updateViewModel.isUpdating -> "下載中"
                    updateViewModel.isChecking -> "檢查中"
                    else -> "立即檢查"
                },
                onSelected = {
                    if (!updateViewModel.isChecking && !updateViewModel.isUpdating) {
                        coroutineScope.launch {
                            val available = updateViewModel.checkUpdate(
                                currentVersion = policy.comparisonVersion,
                                channel = settingsViewModel.updateChannel,
                                force = true,
                            )
                            when {
                                available -> updateViewModel.visible = true
                                updateViewModel.checkError != null -> Snackbar.show(
                                    updateViewModel.checkError ?: "檢查更新失敗",
                                    type = SnackbarType.ERROR,
                                )
                                else -> Snackbar.show(
                                    if (policy.canInstall) "目前已是最新版本" else "此通道暫無較新版本",
                                    type = SnackbarType.PRIMARY,
                                )
                            }
                        }
                    }
                },
            )
        }

        if (policy.canInstall && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) item {
            SettingsListItem(
                headlineContent = "安裝更新權限",
                supportingContent = "Android TV 會在安裝前再次顯示系統確認",
                trailingContent = if (canInstallUpdates) "已允許" else "需要設定",
                onSelected = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}"),
                        )
                        try {
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            try {
                                context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                            } catch (_: Exception) {
                                Snackbar.show("無法開啟安裝權限設定", type = SnackbarType.ERROR)
                            }
                        }
                    }
                },
            )
        }

        item {
            SettingsListItem(
                headlineContent = "開啟時顯示更新卡片",
                supportingContent = if (settingsViewModel.updateForceRemind) "有新版本時，可選擇立即更新或稍後處理"
                else "有新版本時只顯示簡短通知",
                trailingContent = {
                    SettingsSwitch(settingsViewModel.updateForceRemind)
                },
                onSelected = {
                    settingsViewModel.updateForceRemind = !settingsViewModel.updateForceRemind
                },
            )
        }
    }
}
