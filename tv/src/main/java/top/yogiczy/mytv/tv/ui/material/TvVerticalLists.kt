package top.yogiczy.mytv.tv.ui.material

import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clipToBounds
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

@Composable
fun TvLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    lightweightEdges: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier = modifier.scrollEdges(state, lightweightEdges),
        state = state,
        contentPadding = contentPadding,
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

@Composable
fun TvLazyVerticalGrid(
    columns: GridCells,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    content: LazyGridScope.() -> Unit,
) {
    LazyVerticalGrid(
        columns = columns,
        modifier = modifier.scrollEdges(state),
        state = state,
        contentPadding = contentPadding,
        verticalArrangement = verticalArrangement,
        horizontalArrangement = horizontalArrangement,
        content = content,
    )
}

// Only the scrolling layer is sampled. The video, headings and stationary controls stay sharp.
@Composable
private fun Modifier.scrollEdges(state: ScrollableState, lightweight: Boolean = false): Modifier {
    val top by animateFloatAsState(if (state.canScrollBackward) 1f else 0f, tween(155), label = "edge-top")
    val bottom by animateFloatAsState(if (state.canScrollForward) 1f else 0f, tween(155), label = "edge-bottom")
    if (top == 0f && bottom == 0f) return this
    if (!lightweight && Build.VERSION.SDK_INT >= 33) {
        val shader = remember { runCatching { EdgeBlur() }.getOrNull() }
        // Some TV drivers clamp the first and last texels outside a shader layer.
        // Limit both the input sample area and the composed result to this list.
        if (shader != null) return clipToBounds().graphicsLayer {
            renderEffect = shader.effect(size.width, size.height, 32.dp.toPx(), top, bottom)
        }
    }
    // Older TVs have no RuntimeShader. Mask just the list instead of blurring the video.
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val band = minOf(32.dp.toPx(), size.height / 4f)
            val start = Brush.verticalGradient(
                0f to Color.Black, .16f to Color.Black.copy(alpha = .98f),
                .48f to Color.Black.copy(alpha = .52f), .82f to Color.Black.copy(alpha = .04f),
                1f to Color.Transparent, endY = band,
            )
            onDrawWithContent {
                drawContent()
                if (top > 0f) drawRect(start, alpha = top, blendMode = BlendMode.DstOut)
                if (bottom > 0f) scale(1f, -1f) {
                    drawRect(start, alpha = bottom, blendMode = BlendMode.DstOut)
                }
            }
        }
}

@RequiresApi(33)
private class EdgeBlur {
    private val shader = RuntimeShader("""
        uniform shader source;
        uniform float4 edge;
        uniform float viewportWidth;
        half4 main(float2 p) {
            if (p.x < 0.0 || p.x >= viewportWidth || p.y < 0.0 || p.y >= edge.x) return half4(0.0);
            float d = min(p.y, edge.x - p.y);
            float amount = p.y < edge.x * 0.5 ? edge.z : edge.w;
            if (d >= edge.y || amount <= 0.0) return source.eval(p);
            float t = d / edge.y;
            float opacity = mix(1.0, smoothstep(0.09, 0.92, t), amount);
            if (opacity <= 0.0) return half4(0.0);
            // Gradually soften glyphs before fading them out. The staggered rings
            // avoid the four distinct shadows produced by a sparse square kernel.
            float r = amount * (1.0 - smoothstep(0.05, 1.0, t)) * min(6.0, edge.y * .102);
            float2 x = float2(r, 0.0);
            float2 y = float2(0.0, r);
            float2 a = r * float2(1.52, .63);
            float2 b = r * float2(.63, 1.52);
            half4 inner = source.eval(p+x) + source.eval(p-x) + source.eval(p+y) + source.eval(p-y);
            half4 outer = source.eval(p+a) + source.eval(p-a) + source.eval(p+b) + source.eval(p-b);
            a.y = -a.y;
            b.y = -b.y;
            outer += source.eval(p+a) + source.eval(p-a) + source.eval(p+b) + source.eval(p-b);
            return (source.eval(p) * .16 + inner * .115 + outer * .0475) * opacity;
        }
    """.trimIndent())

    fun effect(viewportWidth: Float, height: Float, band: Float, top: Float, bottom: Float): androidx.compose.ui.graphics.RenderEffect {
        val width = minOf(band, height / 4f).coerceAtLeast(1f)
        shader.setFloatUniform("viewportWidth", viewportWidth)
        shader.setFloatUniform("edge", height, width, top, bottom)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "source").asComposeRenderEffect()
    }
}
