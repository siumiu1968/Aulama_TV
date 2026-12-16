package top.yogiczy.mytv.tv.ui.screens.settings.components

import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.SubcomposeAsyncImage
import top.yogiczy.mytv.tv.account.AulamaAccountProfile
import top.yogiczy.mytv.tv.account.AvatarTier

@Composable
internal fun AccountAvatar(profile: AulamaAccountProfile, modifier: Modifier = Modifier) {
    val photo = remember(profile.photoUrl) {
        val url = profile.photoUrl
        if (url?.startsWith("data:image/", ignoreCase = true) == true) {
            runCatching { Base64.decode(url.substringAfter(','), Base64.DEFAULT) }.getOrNull()
        } else url
    }
    val initial = remember(profile.primaryLabel) {
        val label = profile.primaryLabel.trim().ifEmpty { "A" }
        label.substring(0, label.offsetByCodePoints(0, 1)).uppercase()
    }
    Box(
        modifier = modifier.avatarRing(profile.avatarTier).clip(CircleShape)
            .background(Color(0xFF173E56)),
        contentAlignment = Alignment.Center,
    ) {
        val placeholder: @Composable () -> Unit = {
            Box(
                Modifier.fillMaxSize().background(Brush.linearGradient(
                    0f to Color(0xFF22D3EE), .48f to Color(0xFF4F8DFF), 1f to Color(0xFFEC4899),
                )),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    initial, color = Color.White, maxLines = 1, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 36.sp,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                    ),
                )
            }
        }
        if (photo == null) placeholder()
        else key(profile.id, profile.photoUrl) {
            SubcomposeAsyncImage(
                model = photo,
                contentDescription = "用戶頭像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                loading = { placeholder() },
                error = { placeholder() },
            )
        }
    }
}

private fun Modifier.avatarRing(tier: AvatarTier?): Modifier {
    if (tier == null) return this
    return drawWithCache {
        val stroke = Stroke(3.dp.toPx())
        val radius = (size.minDimension - stroke.width) / 2f
        val brush = when (tier) {
            AvatarTier.PRO -> Brush.linearGradient(
                0f to Color(0xFF16D8CD), .65f to Color(0xFF0899ED), 1f to Color(0xFF3986FF))
            AvatarTier.PRO_X2 -> Brush.linearGradient(
                0f to Color(0xFF43ACFF), .52f to Color(0xFF566BFF), 1f to Color(0xFFA061F6))
            AvatarTier.PRO_X5 -> Brush.linearGradient(
                0f to Color(0xFF824BFF), .52f to Color(0xFFC55BEA), 1f to Color(0xFFFF669E))
            AvatarTier.MAX -> Brush.linearGradient(
                0f to Color(0xFFFFDF74), .53f to Color(0xFFED9F1B), 1f to Color(0xFFFF692D))
            AvatarTier.SUPER_ADMIN -> Brush.sweepGradient(listOf(
                Color(0xFF16D7DC), Color(0xFF5495FF), Color(0xFFAA62FF), Color(0xFFFC4698),
                Color(0xFFFF8C4F), Color(0xFFFFC94E), Color(0xFF16D7DC)))
        }
        onDrawBehind {
            rotate(if (tier == AvatarTier.SUPER_ADMIN) -125f else 0f) {
                drawCircle(brush, radius = radius, style = stroke)
            }
        }
    }.padding(5.dp)
}
