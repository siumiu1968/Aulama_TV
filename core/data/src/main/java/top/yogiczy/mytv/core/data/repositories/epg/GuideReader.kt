package top.yogiczy.mytv.core.data.repositories.epg

import java.io.InputStream
import java.io.Reader

/**
 * The two bundled XMLTV feeds have one programme opening tag per line. Skip
 * unrelated blocks before the Android XML parser builds their attributes/text.
 * Keep all channel declarations, escaped IDs and unfamiliar formats for XML parsing.
 */
internal class GuideReader(input: InputStream, private val requested: Set<String>) : Reader() {
    private val lines = input.reader(Charsets.UTF_8).buffered(64 * 1024)
    private val include = mutableMapOf<String, Boolean>()
    private var line = ""
    private var pos = 0

    override fun read(dst: CharArray, off: Int, len: Int): Int {
        var written = 0
        while (written < len) {
            if (pos == line.length) {
                val next = nextLine() ?: break
                line = next + '\n'
                pos = 0
            }
            val count = minOf(len - written, line.length - pos)
            line.toCharArray(dst, off + written, pos, pos + count)
            pos += count
            written += count
        }
        return if (written == 0 && len > 0) -1 else written
    }

    private fun nextLine(): String? {
        while (true) {
            val text = lines.readLine() ?: return null
            if (!text.startsWith("  <programme ") || !text.endsWith("\">")) return text
            val attr = text.lastIndexOf(" channel=\"")
            if (attr < 0) return text
            val id = text.substring(attr + " channel=\"".length, text.length - 2)
            if ('&' in id || '"' in id || '<' in id || include.getOrPut(id) {
                    EpgChannelMatcher.normalize(id) in requested
                }) return text
            while (true) {
                val skipped = lines.readLine() ?: error("Incomplete XMLTV programme")
                val end = skipped.indexOf("</programme>")
                if (end >= 0) {
                    val rest = skipped.substring(end + "</programme>".length)
                    if (rest.isNotBlank()) return rest
                    break
                }
            }
        }
    }

    override fun close() = lines.close()
}
