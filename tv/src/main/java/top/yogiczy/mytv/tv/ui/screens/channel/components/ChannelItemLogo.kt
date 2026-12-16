package top.yogiczy.mytv.tv.ui.screens.channel.components

import android.graphics.Bitmap
import coil.size.Size
import coil.transform.Transformation
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest

@Composable
fun ChannelItemLogo(
    modifier: Modifier = Modifier,
    logoProvider: () -> String?,
    textFallbackProvider: () -> String? = { null },
) {
    val logo = logoProvider()
    val textFallback = textFallbackProvider()
    var isError by remember(logo) { mutableStateOf(false) }

    if (logo.isNullOrBlank() || isError) {
        if (!textFallback.isNullOrBlank()) {
            ChannelItemLogoFallback(
                modifier = modifier,
                text = textFallback,
            )
        }
    } else {
        AsyncImage(
            modifier = modifier,
            model = ImageRequest.Builder(LocalContext.current)
                .data(logo)
                .size(384, 240)
                .transformations(TrimLogoPadding)
                .crossfade(165)
                .build(),
            contentScale = ContentScale.Fit,
            contentDescription = null,
            onError = { isError = true }
        )
    }
}

@Composable
private fun ChannelItemLogoFallback(
    modifier: Modifier = Modifier,
    text: String,
) {
    val cleanText = remember(text) {
        // 移除所有非字母和非漢字字符（包括數字、標點符號、特殊符號如【】等）
        text.replace(Regex("[^\\p{L}]"), "")
            .ifBlank { text } // 如果全部被移除（例如純數字），則回退到原始文本
            .take(1)
            .uppercase()
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(text = cleanText, style = MaterialTheme.typography.titleLarge)
    }
}


// Run once on Coil's decode dispatcher. Only transparent margins are dispensable.
// The channel grid, classic list and info banner can reuse the same cached artwork.
private object TrimLogoPadding : Transformation {
    override val cacheKey = "tv-logo-trim-v1"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        if (!input.hasAlpha()) return input
        val w = input.width
        val h = input.height
        val pixels = IntArray(w)
        var left = w
        var right = -1
        var top = h
        var bottom = -1
        for (y in 0 until h) {
            input.getPixels(pixels, 0, w, 0, y, w, 1)
            val first = pixels.indexOfFirst { it ushr 24 >= 8 }
            if (first < 0) continue
            left = minOf(left, first)
            right = maxOf(right, pixels.indexOfLast { it ushr 24 >= 8 })
            top = minOf(top, y)
            bottom = y
        }
        if (right < left || bottom < top) return input
        val x = maxOf(left - 2, 0)
        val y = maxOf(top - 2, 0)
        return Bitmap.createBitmap(input, x, y, minOf(right + 3, w) - x, minOf(bottom + 3, h) - y)
    }
}
