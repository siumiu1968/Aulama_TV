package top.yogiczy.mytv.tv.ui.screens.channel.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yogiczy.mytv.tv.ui.theme.TvQuiet

class ChannelSpeedColorTest {
    @Test
    fun missingSampleIsNeutralAndMeasuredZeroIsRed() {
        assertEquals(TvQuiet, channelSpeedColor(-1L))
        val slow = channelSpeedColor(0L)
        assertTrue(slow.red > slow.green)
    }

    @Test
    fun speedRampsFromRedThroughAmberToGreenAcrossBothUnits() {
        val colors = listOf(128L, 256L, 384L, 512L, 640L, 896L, 1024L, 1536L, 2048L)
            .map { channelSpeedColor(it * 1024) }
        assertTrue(colors.zipWithNext().all { (a, b) -> b.green - b.red > a.green - a.red })
        assertTrue(colors[6].green > colors[6].red)
        assertEquals(colors.last(), channelSpeedColor(20L * 1024 * 1024))
    }
}
