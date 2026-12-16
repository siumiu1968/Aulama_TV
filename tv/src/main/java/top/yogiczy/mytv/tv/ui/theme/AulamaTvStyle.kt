package top.yogiczy.mytv.tv.ui.theme

import top.yogiczy.mytv.tv.ui.material.LocalTvSounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ListItemDefaults

val TvInk = Color(0xFF041120)
val TvPanel = Color(0xFF102B43)
val TvSelected = Color(0x66347889)
val TvFocus = Color(0xF51B70DF)
val TvQuiet = Color(0xFFD0E3F5)
val TvText = Color.White
val TvLive = Color(0xFF91D6FF)
val TvProgress = Color(0xFFFFBC55)

val TvRowShape = RoundedCornerShape(14.dp)
private val panelShape = RoundedCornerShape(24.dp)
private val panelTint = Brush.linearGradient(
    listOf(Color(0xA50B2842), Color(0x9E061931), Color(0xA1091832))
)
private val settingsTint = Brush.linearGradient(
    listOf(Color(0xCC0B2842), Color(0xD2061931), Color(0xCF091832))
)
private val focusTint = Brush.linearGradient(
    listOf(Color(0xD20D729D), Color(0xDE1167CE), Color(0xD54755C9))
)

fun Modifier.tvPanel(shape: Shape = panelShape, settings: Boolean = false) =
    clip(shape).drawWithCache {
        val reach = maxOf(size.width, size.height) * .76f
        val start = Brush.radialGradient(
            listOf(Color(0x304CE8CF), Color(0x171AABEB), Color(0x001AABEB)),
            center = Offset(size.width * .04f, -size.height * .12f), radius = reach,
        )
        val end = Brush.radialGradient(
            listOf(Color(0x2EBD83F7), Color(0x1C607AFF), Color(0x005871FF)),
            center = Offset(size.width * .98f, size.height * 1.10f), radius = reach,
        )
        val reflection = Brush.linearGradient(
            0f to Color(0x13E4FAFF), .36f to Color(0x00E4FAFF),
            .63f to Color(0x00ACA8FF), 1f to Color(0x0965D9FF),
        )
        // Composite just the diffuse backdrop once. Text, focus, corners and
        // icons stay at display resolution, independent of this texture.
        if (settings && !size.isEmpty()) {
            val ratio = minOf(1f, 384f / maxOf(size.width, size.height))
            val w = (size.width * ratio).toInt().coerceAtLeast(1)
            val h = (size.height * ratio).toInt().coerceAtLeast(1)
            val glass = ImageBitmap(w, h)
            CanvasDrawScope().draw(this, layoutDirection, Canvas(glass), size) {
                scale(w / size.width, h / size.height, Offset.Zero) {
                    drawRect(settingsTint)
                    drawRect(reflection)
                    drawRect(start)
                    drawRect(end)
                }
            }
            val bounds = IntSize(size.width.toInt(), size.height.toInt())
            onDrawBehind { drawImage(glass, dstSize = bounds) }
        } else {
            onDrawBehind {
                drawRect(panelTint)
                drawRect(reflection)
                drawRect(start)
                drawRect(end)
            }
        }
    }

@Composable
fun tvListColors(idle: Color = Color.Transparent) = ListItemDefaults.colors(
    containerColor = idle,
    contentColor = TvText,
    focusedContainerColor = TvFocus.copy(alpha = .18f),
    focusedContentColor = TvText,
    pressedContainerColor = TvFocus,
    pressedContentColor = TvText,
    selectedContainerColor = TvSelected,
    selectedContentColor = TvText,
    focusedSelectedContainerColor = TvFocus.copy(alpha = .18f),
    focusedSelectedContentColor = TvText,
)

// Animate only the layer so a moving focus never changes a neighbour's layout.
fun Modifier.tvFocusLift(amount: Float = 0.02f, shape: Shape = TvRowShape): Modifier = composed {
    val sounds = LocalTvSounds.current
    var focused by remember { mutableStateOf(false) }
    val strength by animateFloatAsState(
        if (focused) 1f else 0f,
        animationSpec = if (amount == 0f) tween(120, easing = LinearOutSlowInEasing)
            else spring(dampingRatio = 0.86f, stiffness = 410f),
        label = "tv-focus",
    )
    onFocusChanged {
        if (!focused && it.hasFocus) sounds?.moved()
        focused = it.hasFocus
    }
        .then(if (amount == 0f) Modifier else Modifier.graphicsLayer {
            scaleX = 1f + amount * strength
            scaleY = scaleX
        })
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            onDrawBehind {
                val alpha = strength.coerceIn(0f, 1f)
                if (alpha > 0f) drawOutline(outline, brush = focusTint, alpha = alpha)
            }
        }
}

// Move only the new content, keeping one focus tree even on rapid consecutive presses.
fun Modifier.tvReveal(key: Any?, horizontal: Boolean = false, stationary: Boolean = false): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(key) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(255, easing = LinearOutSlowInEasing))
    }
    graphicsLayer {
        alpha = .50f + progress.value * .50f
        val offset = if (stationary) 0f else 1f - progress.value
        translationX = if (horizontal) offset * 10.dp.toPx() else 0f
        translationY = if (horizontal) 0f else offset * 6.dp.toPx()
        scaleX = 1f - offset * 0.009f
        scaleY = scaleX
    }
}
