package top.yogiczy.mytv.tv.ui.material

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.annotation.RequiresApi
import top.yogiczy.mytv.tv.R

/** Pre-rendered alpha frames leave the video decoder available for the live stream. */
internal class TvLogoTrace(resources: Resources) {
    companion object {
        const val DURATION = 1660f
        const val HOLD = 160f

        @RequiresApi(28)
        private fun animation(resources: Resources): Drawable {
            val source = ImageDecoder.createSource(resources, R.raw.tv_signature)
            return (ImageDecoder.decodeDrawable(source) as AnimatedImageDrawable).apply {
                repeatCount = 0
            }
        }
    }

    val drawable: Drawable = if (Build.VERSION.SDK_INT >= 28) {
        runCatching { animation(resources) }.getOrElse { Strip(resources) }
    } else Strip(resources)

    fun start() = (drawable as? Animatable)?.start()
    fun stop() = (drawable as? Animatable)?.stop()
    fun seek(ms: Float) {
        (drawable as? Strip)?.seek(ms)
    }

    // Android 5–8: a single sheet of 50 pre-rendered frames at 30 fps.
    private class Strip(resources: Resources) : Drawable() {
        private val sheet = requireNotNull(BitmapFactory.decodeResource(
            resources, R.raw.tv_signature_legacy, BitmapFactory.Options().apply {
                inScaled = false
                // The 50-frame strip takes 12 MiB at native size and 3 MiB at half size.
                if (Runtime.getRuntime().maxMemory() <= 128L * 1024 * 1024) inSampleSize = 2
            },
        ))
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val source = Rect()
        private var index = -1

        init { seek(0f) }

        override fun getIntrinsicWidth() = sheet.width / 5
        override fun getIntrinsicHeight() = sheet.height / 10
        fun seek(ms: Float) {
            val next = (ms * .03f).toInt().coerceIn(0, 49)
            if (next == index) return
            index = next
            val x = index % 5 * intrinsicWidth
            val y = index / 5 * intrinsicHeight
            source.set(x, y, x + intrinsicWidth, y + intrinsicHeight)
            invalidateSelf()
        }
        override fun draw(canvas: Canvas) = canvas.drawBitmap(sheet, source, bounds, paint)
        override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
        @Deprecated("Deprecated in Android")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
