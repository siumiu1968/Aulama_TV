package top.yogiczy.mytv.tv.ui.screens.settings

import androidx.compose.runtime.compositionLocalOf

data class LocalSettingsCurrent(
    val uiFocusOptimize: Boolean = true,
    val uiDensityScaleRatio: Float = 0f,
) {
    // Fractional card widths bypass dp measurement. Keep them in step with the UI.
    val adaptiveScale: Float get() = if (uiDensityScaleRatio == 0f) 0.92f else 1f

    fun densityScale(screenWidthDp: Int): Float =
        if (uiDensityScaleRatio == 0f) screenWidthDp / 960f * adaptiveScale else uiDensityScaleRatio
}

val LocalSettings = compositionLocalOf { LocalSettingsCurrent() }