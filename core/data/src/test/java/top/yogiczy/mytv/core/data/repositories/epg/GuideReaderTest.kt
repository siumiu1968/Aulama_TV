package top.yogiczy.mytv.core.data.repositories.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import top.yogiczy.mytv.core.data.entities.epg.Epg
import top.yogiczy.mytv.core.data.entities.epg.Epg.Companion.recentProgramme
import top.yogiczy.mytv.core.data.entities.epg.EpgProgramme

class GuideReaderTest {
    private fun read(input: String): String {
        val requested = setOf(EpgChannelMatcher.normalize("無綫新聞台 (免費)"))
        return GuideReader(input.byteInputStream(), requested).use { reader ->
            val buffer = CharArray(3)
            buildString {
                while (reader.read(buffer, 1, 1) != -1) append(buffer[1])
            }
        }
    }

    @Test
    fun `keeps declarations and the requested channel with normalized spelling`() {
        val header = """<tv>
  <channel id="其他"><display-name>其他</display-name></channel>
"""
        val other = """  <programme start="20260101100000 +0800" channel="其他">
    <title>略過</title>
  </programme>
"""
        val news = """  <programme start="20260101100000 +0800" channel="无线新闻台 (免费)">
    <title>新聞報道</title>
  </programme>
</tv>
"""
        assertEquals(header + news, read(header + other + news))
    }

    @Test
    fun `leaves escaped ids and different layouts to the XML parser`() {
        val input = """<tv>
  <programme start="20260101" channel="A&amp;B">
    <title>甲</title>
  </programme>
  <programme channel="其他" start="20260102">
    <title>乙</title>
  </programme>
  <programme channel="其他"><title>丙</title></programme>
</tv>
"""
        assertEquals(input, read(input))
    }

    @Test
    fun `keeps just the next known show in a schedule gap`() {
        val now = System.currentTimeMillis()
        val past = EpgProgramme(now - 120000, now - 60000, "之前")
        val live = EpgProgramme(now - 60000, now + 60000, "而家")
        val next = EpgProgramme(now + 60000, now + 120000, "之後")
        val gap = Epg(programmeList = listOf(next, past)).recentProgramme()
        assertNull(gap.now)
        assertEquals(next, gap.next)
        assertNull(Epg(programmeList = listOf(past)).recentProgramme().next)
        val normal = Epg(programmeList = listOf(next, live)).recentProgramme()
        assertEquals(live, normal.now)
        assertEquals(next, normal.next)
    }
}
