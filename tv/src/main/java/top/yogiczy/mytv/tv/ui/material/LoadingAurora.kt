package top.yogiczy.mytv.tv.ui.material

import android.os.SystemClock
import android.widget.ImageView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private const val AURORA_PERIOD_MS = 13_800L
private val dotColours = listOf(Color(0xff83ecff), Color(0xffc2b0ff), Color(0xffffa7d1))

// The opening and player may briefly overlap. Share the same light and clock so
// a slow channel load never restarts the sweep at the end of the logo trace.
internal class AuroraScene {
    val start = SystemClock.uptimeMillis()
    val light by lazy(LazyThreadSafetyMode.NONE) { AuroraLight() }
}
internal val LocalAurora = staticCompositionLocalOf<AuroraScene?> { null }

@Composable
internal fun LoadingAurora(
    modifier: Modifier = Modifier,
    moving: Boolean = true,
    showDots: Boolean = true,
    status: String = "正在載入",
    onWritten: (() -> Unit)? = null,
) {
    val scene = LocalAurora.current ?: remember { AuroraScene() }
    val preview = LocalInspectionMode.current
    val resources = LocalContext.current.resources
    val sounds = LocalTvSounds.current
    val trace = if (onWritten != null) remember(resources) {
        // A missing vendor decoder or an exhausted bitmap budget must never block startup.
        try {
            TvLogoTrace(resources)
        } catch (_: Exception) {
            null
        } catch (_: LinkageError) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    } else null
    val finish by rememberUpdatedState(onWritten)
    var time by remember { mutableLongStateOf(SystemClock.uptimeMillis() - scene.start) }
    var writing by remember { mutableFloatStateOf(if (preview) TvLogoTrace.DURATION else 0f) }
    val holdUntil = TvLogoTrace.DURATION + TvLogoTrace.HOLD
    DisposableEffect(trace) { onDispose { trace?.stop() } }
    if (moving && !preview) LaunchedEffect(scene, trace) {
        val started = withFrameMillis { it }
        if (trace == null && finish != null) {
            finish?.invoke()
            return@LaunchedEffect
        }
        if (trace != null) {
            trace.start()
            sounds?.startOpening()
        }
        while (true) {
            val now = withFrameMillis { it }
            time = (now - scene.start).coerceAtLeast(0L)
            if (trace != null && writing < holdUntil + 280f) {
                val before = writing
                writing = (now - started).coerceAtLeast(0L).toFloat()
                if (before < holdUntil && writing >= holdUntil) finish?.invoke()
            }
        }
    }
    Box(modifier.fillMaxSize().semantics { contentDescription = status }) {
        fun logoAlpha() = if (trace == null) 0f else (1f - (writing - holdUntil) / 225f).coerceIn(0f, 1f)
        Canvas(Modifier.fillMaxSize()) {
            val canvas = drawContext.canvas.nativeCanvas
            val clock = time
            canvas.drawColor(0xff09090d.toInt())
            scene.light.draw(canvas, size.width, size.height, (clock % AURORA_PERIOD_MS).toFloat() / AURORA_PERIOD_MS)
            val logo = logoAlpha()
            if (showDots && logo < .5f) drawLoadingDots(clock, 1f - 2f * logo)
        }
        if (trace != null) {
            AndroidView(
                modifier = Modifier.align(Alignment.Center).fillMaxWidth(.306f).fillMaxHeight(.26f)
                    .graphicsLayer { alpha = logoAlpha() },
                factory = { context ->
                    ImageView(context).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO
                        setImageDrawable(trace.drawable)
                    }
                },
                update = { trace.seek(writing) },
            )
        }
    }
}

private fun DrawScope.drawLoadingDots(time: Long, opacity: Float) {
    val phase = time % 1540L / 1540f
    val colourPhase = time % 4620L / 1540f
    repeat(3) { i ->
        val t = (phase + 1f - i * .155f) % 1f
        val rise = sin(PI * (t / .54f).coerceAtMost(1f)).toFloat()
        val jump = rise * rise
        val at = Offset(center.x + (i - 1) * 19.dp.toPx(), center.y + (0.28f - jump) * 10.dp.toPx())
        val index = (i + colourPhase.toInt()) % 3
        val tint = lerp(dotColours[index], dotColours[(index + 1) % 3], colourPhase % 1f)
        val r = 15.dp.toPx()
        val halo = Brush.radialGradient(listOf(tint.copy(alpha = .28f), tint.copy(alpha = 0f)), at, r)
        drawCircle(halo, r, at, (.4f + .6f * jump) * opacity)
        drawCircle(tint, (3.3f + 1.25f * jump).dp.toPx(), at, (.72f + .28f * jump) * opacity)
    }
}
