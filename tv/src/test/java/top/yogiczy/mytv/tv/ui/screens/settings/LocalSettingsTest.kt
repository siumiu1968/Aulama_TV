package top.yogiczy.mytv.tv.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalSettingsTest {
    @Test
    fun adaptiveCardsAndDpContentShrinkTogetherAtDifferentScreenWidths() {
        val settings = LocalSettingsCurrent()
        for (widthDp in listOf(640, 960, 1280, 1920)) {
            val previousScale = widthDp / 960f
            assertEquals(0.92f, settings.densityScale(widthDp) / previousScale, 0.0001f)
            assertEquals(settings.adaptiveScale, settings.densityScale(widthDp) / previousScale, 0.0001f)
        }
    }

    @Test
    fun manualSizesKeepTheirExactRatioAndOriginalCardWidth() {
        for (ratio in listOf(0.5f, 0.9f, 1f, 1.2f, 2f)) {
            val settings = LocalSettingsCurrent(uiDensityScaleRatio = ratio)
            assertEquals(ratio, settings.densityScale(1280), 0f)
            assertEquals(1f, settings.adaptiveScale, 0f)
        }
    }
}
