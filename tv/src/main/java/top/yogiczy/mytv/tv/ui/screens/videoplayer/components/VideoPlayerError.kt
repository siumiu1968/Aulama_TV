package top.yogiczy.mytv.tv.ui.screens.videoplayer.components

import androidx.compose.animation.core.spring
import top.yogiczy.mytv.tv.ui.material.TvAction
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import top.yogiczy.mytv.tv.ui.theme.tvPanel
import top.yogiczy.mytv.tv.ui.theme.TvQuiet
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import top.yogiczy.mytv.tv.ui.theme.MyTVTheme
import top.yogiczy.mytv.tv.ui.utils.saveRequestFocus

@Composable
fun VideoPlayerError(
    modifier: Modifier = Modifier,
    errorProvider: () -> String? = { null },
    terminalRetryAvailableProvider: () -> Boolean = { false },
    focusRequestKeyProvider: () -> Any = { Unit },
    onRetry: () -> Unit = {},
    onChooseChannel: () -> Unit = {},
) {
    val error = errorProvider()
    val terminalRetryAvailable = terminalRetryAvailableProvider()
    val focusRequestKey = focusRequestKeyProvider()
    val retryFocusRequester = remember { FocusRequester() }

    LaunchedEffect(error, terminalRetryAvailable, focusRequestKey) {
        if (error != null && terminalRetryAvailable) {
            repeat(2) {
                withFrameNanos { }
                retryFocusRequester.saveRequestFocus()
            }
        }
    }
    if (error == null) return

    val reveal = remember(terminalRetryAvailable) { Animatable(0f) }
    LaunchedEffect(reveal) { reveal.animateTo(1f, spring(dampingRatio = 0.88f, stiffness = 335f)) }
    val animated = modifier.graphicsLayer {
        alpha = reveal.value
        scaleX = 0.96f + reveal.value * 0.04f
        scaleY = scaleX
    }
    Column(
        modifier = animated.width(348.dp).tvPanel().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("暫時無法播放", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = if (terminalRetryAvailable) "所有線路都未能連接。"
                else getErrorCodeDesc(error.orEmpty()) ?: "請稍後再試，或選擇其他頻道。",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = TvQuiet,
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (terminalRetryAvailable) {
                RetryAction("重試", Modifier.weight(1f).focusRequester(retryFocusRequester), onRetry)
            }
            RetryAction("選台", Modifier.weight(1f), onChooseChannel)
        }
    }
}

@Composable
private fun RetryAction(title: String, modifier: Modifier, onClick: () -> Unit) {
    TvAction(text = title, modifier = modifier, onClick = onClick)
}

private fun getErrorCodeDesc(error: String): String? = when {
    "TIMEOUT" in error -> "連線逾時，請檢查網絡或轉台。"
    "NETWORK" in error -> "未能連接頻道，請檢查網絡。"
    "DECOD" in error || "UNSUPPORTED" in error -> "呢部電視未能播放此格式，請試其他線路。"
    else -> null
}

@Preview(device = "id:Android TV (720p)")
@Composable
private fun VideoPlayerErrorPreview() {
    MyTVTheme {
        VideoPlayerError(
            errorProvider = { "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED(2001)" }
        )
    }
}
