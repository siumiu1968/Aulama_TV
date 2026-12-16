package top.yogiczy.mytv.tv.ui.screens.update.components

import top.yogiczy.mytv.tv.ui.theme.tvPanel
import top.yogiczy.mytv.tv.ui.material.TvAction
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import top.yogiczy.mytv.tv.ui.material.TvLazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import top.yogiczy.mytv.core.data.entities.git.GitRelease
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.tooling.PreviewWithLayoutGrids
import top.yogiczy.mytv.tv.ui.utils.focusOnLaunched
import top.yogiczy.mytv.tv.ui.utils.handleKeyEvents

@Composable
fun UpdateContent(
    modifier: Modifier = Modifier,
    onDismissRequest: () -> Unit = {},
    canInstall: Boolean = true,
    releaseProvider: () -> GitRelease = { GitRelease() },
    isUpdateAvailableProvider: () -> Boolean = { false },
    isUpdatingProvider: () -> Boolean = { false },
    downloadProgressProvider: () -> Int = { 0 },
    downloadFailedProvider: () -> Boolean = { false },
    updateDownloadedProvider: () -> Boolean = { false },
    installerLaunchedProvider: () -> Boolean = { false },
    onUpdateAndInstall: () -> Unit = {},
) {
    val release = releaseProvider()
    val isUpdating = isUpdatingProvider()
    val updateDownloaded = updateDownloadedProvider()
    val primaryActionLabel = when {
        isUpdating -> "下載中 ${downloadProgressProvider()}%"
        updateDownloaded && installerLaunchedProvider() -> "重新開啟安裝畫面"
        updateDownloaded -> "開啟安裝畫面"
        downloadFailedProvider() -> "重新下載"
        else -> "下載並安裝"
    }
    val updateStatus = when {
        !canInstall -> "預覽版只供查看更新，無法安裝其他版本。"
        isUpdating -> "正在下載並驗證安裝包，完成後會開啟系統安裝畫面"
        updateDownloaded -> "已驗證安裝檔，可以直接重試。"
        downloadFailedProvider() -> "下載失敗，請重試。"
        else -> "安裝完成後會自動刪除安裝檔。"
    }

    val dialogShape = RoundedCornerShape(26.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f)),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .width(752.dp)
                .heightIn(min = 360.dp, max = 472.dp)
                .tvPanel(dialogShape)
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (isUpdateAvailableProvider()) "有新版本"
                        else "已是最新版本",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        "Aulama TV  ${release.version}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (isUpdateAvailableProvider()) {
                        Text(
                            updateStatus,
                            color = MaterialTheme.colorScheme.tertiary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            TvLazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f))
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text(
                        "更新內容",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                item {
                    Text(
                        release.description.ifBlank { "暫時未有更新說明。" },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.End),
            ) {
                if (canInstall && isUpdateAvailableProvider()) {
                    val primaryAction = {
                        if (!isUpdating) onUpdateAndInstall()
                    }
                    TvAction(
                        modifier = Modifier
                            .width(260.dp)
                            .focusOnLaunched()
                            .handleKeyEvents(onSelect = primaryAction),
                        onClick = primaryAction,
                        text = primaryActionLabel,
                    )

                    TvAction(
                        modifier = Modifier
                            .width(170.dp)
                            .handleKeyEvents(onSelect = onDismissRequest),
                        onClick = onDismissRequest,
                        text = "稍後處理",
                    )
                } else {
                    TvAction(
                        modifier = Modifier
                            .width(190.dp)
                            .focusOnLaunched()
                            .handleKeyEvents(onSelect = onDismissRequest),
                        onClick = onDismissRequest,
                        text = "完成",
                    )
                }
            }
        }
    }
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun UpdateDialogPreview() {
    MyTVTheme {
        PreviewWithLayoutGrids {
            UpdateContent(
                releaseProvider = {
                    GitRelease(
                        version = "1.0.0",
                        downloadUrl = "",
                        description = "更新日誌".repeat(100),
                    )
                },
            )
        }
    }
}
