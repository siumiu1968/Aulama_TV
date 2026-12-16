package top.yogiczy.mytv.tv.ui.screens.settings.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import top.yogiczy.mytv.tv.account.AvatarTier
import kotlin.random.Random

/** Illustrate the horizon once per size and tier, independently of the video and focus animation. */
internal fun Modifier.identitySky(tier: AvatarTier?, guest: Boolean) = drawWithCache {
    val (zenith, mist, horizon) = when (tier) {
        AvatarTier.PRO -> listOf(0xFF083778, 0xFF24CBBD, 0xFFCBFFDB)
        AvatarTier.PRO_X2 -> listOf(0xFF292678, 0xFF5894FC, 0xFF8DF6FF)
        AvatarTier.PRO_X5 -> listOf(0xFF49166F, 0xFFAF63E9, 0xFFFFACC8)
        AvatarTier.MAX -> listOf(0xFF3D2869, 0xFFED7664, 0xFFFFD36A)
        AvatarTier.SUPER_ADMIN -> listOf(0xFF281566, 0xFF3462DC, 0xFFFF82AC)
        null -> if (guest) listOf(0xFF072B64, 0xFF227CCA, 0xFF7CE8F4)
            else listOf(0xFF1B3563, 0xFF517BB2, 0xFFCBDFFD)
    }
    val w = size.width
    val h = size.height
    val sky = Brush.verticalGradient(0f to Color(zenith), .46f to Color(mist), .73f to Color(horizon), 1f to Color(mist))
    val sun = Offset(w * .821f, h * .416f)
    val glow = Brush.radialGradient(listOf(Color(horizon), Color(horizon).copy(alpha = 0f)), sun, h * .5f)
    val water = Brush.verticalGradient(listOf(Color(mist), Color(0xFF172D57)), h * .72f, h)
    val shade = Brush.horizontalGradient(
        0f to Color(0xFF163A61), .33f to Color(0xFF0B2347), .52f to Color(0xF00D2546),
        .68f to Color(0x980D2546), .81f to Color(0x00142743),
    )
    val random = Random(84)
    val stars = List(36) { Offset(w * (.56f + .44f * random.nextFloat()), h * (.04f + random.nextFloat() * .28f)) }
    val ripples = List(40) {
        val depth = random.nextFloat()
        val x = sun.x + (random.nextFloat() - .5f) * h * (.15f + .50f * depth)
        val y = (.73f + .27f * depth) * h
        Offset(x, y) to Offset(x + random.nextFloat() * .09f * h, y)
    }
    fun ridge(vararg nodes: Pair<Float, Float>) = Path().apply {
        moveTo(nodes[0].first * w, nodes[0].second * h)
        for (i in 1 until nodes.size) {
            val (x, y) = nodes[i - 1]
            val (x1, y1) = nodes[i]
            for (j in 1..12) {
                val f = j / 12f
                lineTo((x + (x1 - x) * f) * w, (y + (y1 - y) * f + random.nextFloat() * .016f) * h)
            }
        }
        lineTo(nodes.last().first * w, h)
        lineTo(nodes.first().first * w, h)
        close()
    }
    val far = ridge(.45f to .54f, .62f to .34f, .73f to .58f, .775f to .48f, .84f to .64f,
        .89f to .46f, .925f to .53f, 1f to .33f)
    val near = ridge(.52f to .36f, .64f to .53f, .681f to .47f, .77f to .67f,
        .82f to .72f, .89f to .607f, .935f to .56f, 1f to .40f)
    val shore = ridge(.51f to .40f, .62f to .56f, .72f to .75f, .78f to .84f, .81f to 1f,
        .84f to 1f, .89f to .85f, .93f to .81f, 1f to .596f)
    val curtain = Path().apply {
        moveTo(w * .46f, 0f)
        cubicTo(w * .77f, h * .69f, w * .74f, -h * .06f, w, h * .17f)
        lineTo(w, 0f)
        close()
    }
    val light = Brush.linearGradient(
        listOf(Color(0x009580FE), Color(0xB576FFE7), Color(0x00685AFF)),
        Offset(w * .72f, 0f), Offset(w * .79f, h * .31f),
    )
    onDrawBehind {
        drawRect(sky)
        drawCircle(glow, h * .5f, sun)
        if (tier == AvatarTier.SUPER_ADMIN || guest) drawPath(curtain, light)
        stars.forEachIndexed { i, pos -> drawCircle(Color(0xA6FFFFFF), h * (.003f + i % 4 * .001f), pos) }
        drawCircle(Color(0xFFFFF6DE), h * .126f, sun)
        drawPath(far, Color(zenith).copy(alpha = .43f))
        drawPath(near, Color(0xCC223966))
        drawRect(water, topLeft = Offset(0f, h * .72f))
        ripples.forEachIndexed { i, (a, b) ->
            drawLine(Color(horizon).copy(alpha = .42f), a, b, strokeWidth = h * (.003f + i % 3 * .002f))
        }
        drawPath(shore, Color(0xFF0C2143))
        drawRect(shade)
    }
}
