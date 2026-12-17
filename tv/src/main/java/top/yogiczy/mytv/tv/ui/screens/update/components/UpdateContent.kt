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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.scrollBy
import kotlinx.coroutines.launch
import top.yogiczy.mytv.tv.ui.material.AulamaBrandLogo
import top.yogiczy.mytv.tv.ui.screens.update.tvUpdateNotes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
    currentVersion: String = "",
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
        else -> "立即更新"
    }
    val available = isUpdateAvailableProvider()
    val notes = remember(release) { tvUpdateNotes(release.description, release.version) }
    val scroll = rememberScrollState()
    val step = with(LocalDensity.current) { 64.dp.toPx() }
    val scope = rememberCoroutineScope()
    val status = when {
        !canInstall -> "預覽版只供查看更新"
        isUpdating -> if (downloadProgressProvider() >= 100) "正在驗證安裝檔" else "正在下載更新"
        updateDownloaded -> "下載完成，可重新開啟 Android 安裝器"
        downloadFailedProvider() -> "下載失敗，請重試"
        scroll.maxValue > 0 && scroll.maxValue != Int.MAX_VALUE -> "按上下鍵瀏覽更新內容"
        else -> null
    }

    Box(modifier.fillMaxSize().background(Color.Black.copy(alpha = .42f)).padding(24.dp)) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .width(564.dp)
                .heightIn(max = 422.dp)
                .background(Color(0xCC081728), RoundedCornerShape(28.dp))
                .tvPanel(RoundedCornerShape(28.dp), settings = true)
                .onPreviewKeyEvent { event ->
                    val delta = when (event.key) {
                        Key.DirectionUp -> -step
                        Key.DirectionDown -> step
                        else -> return@onPreviewKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) scope.launch { scroll.scrollBy(delta) }
                    true
                }
                .padding(horizontal = 28.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (available) "發現新版本" else "已是最新版本",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                    )
                    val previous = if (available && currentVersion.isNotBlank()) "$currentVersion  →  " else ""
                    Text(
                        "Aulama TV  $previous${release.version}",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFF98DDFF),
                    )
                }
                AulamaBrandLogo(Modifier.width(95.dp))
            }
            if (notes.isNotEmpty()) {
                Column(
                    Modifier.weight(1f, fill = false).fillMaxWidth()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val top = if (scroll.canScrollBackward) Color.Transparent else Color.Black
                            val bottom = if (scroll.canScrollForward) Color.Transparent else Color.Black
                            drawRect(
                                Brush.verticalGradient(0f to top, .08f to Color.Black, .92f to Color.Black, 1f to bottom),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                        .verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    notes.forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodyLarge, color = Color(0xFFE6F2FF))
                    }
                }
            }
            if (status != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(status, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFBAD1EB))
                    if (isUpdating) {
                        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(.14f))) {
                            Box(Modifier.fillMaxWidth(downloadProgressProvider().coerceIn(0, 100) / 100f)
                                .height(5.dp).background(Brush.horizontalGradient(listOf(Color(0xFF42E2DA), Color(0xFF74ABFF)))))
                        }
                    }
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
                            .weight(1.15f)
                            .focusOnLaunched()
                            .handleKeyEvents(onSelect = primaryAction),
                        onClick = primaryAction,
                        text = primaryActionLabel,
                        stationary = true,
                    )

                    TvAction(
                        modifier = Modifier
                            .weight(1f)
                            .handleKeyEvents(onSelect = onDismissRequest),
                        onClick = onDismissRequest,
                        text = if (isUpdating) "背景下載" else "稍後",
                        stationary = true,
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
