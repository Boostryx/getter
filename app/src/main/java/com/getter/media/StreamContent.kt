package com.getter.media

/** What is inside the pieces of a stream. */
internal class StreamContent(val hasPicture: Boolean, val soundCodec: String?) {
    companion object {
        private val pictureTypes = setOf(0x01, 0x02, 0x10, 0x1B, 0x20, 0x24, 0x33, 0xDB, 0xEA)
        private val soundTypes = mapOf(0x03 to "mp3", 0x04 to "mp3", 0x0F to "mp4a", 0x11 to "mp4a", 0x81 to "ac-3", 0x87 to "ec-3", 0xCF to "mp4a")

        /** [head] is the beginning of a piece, or of the start block that its stream has. Null when it says nothing. */
        fun of(head: ByteArray): StreamContent? = ofMp4(head) ?: ofTs(head) ?: when (MediaMuxer.soundTypeOf(withoutTag(head))) {
            "mp3" -> StreamContent(false, "mp3")
            "aac" -> StreamContent(false, "mp4a")
            else -> null
        }

        /** Pieces with only sound begin with a tag that tells the time, whatever kind of sound follows it. */
        private fun withoutTag(head: ByteArray): ByteArray {
            if (head.size < 10 || String(head, 0, 3, Charsets.ISO_8859_1) != "ID3") return head
            val size = (6..9).fold(0) { sum, i -> (sum shl 7) or (head[i].toInt() and 0x7F) }
            return if (10 + size < head.size) head.copyOfRange(10 + size, head.size) else ByteArray(0)
        }

        private fun ofMp4(head: ByteArray): StreamContent? {
            val text = String(head, Charsets.ISO_8859_1)
            if (text.length < 12 || text.substring(4, 8) !in setOf("ftyp", "styp", "moov")) return null
            val kinds = Regex("hdlr.{8}(....)", RegexOption.DOT_MATCHES_ALL).findAll(text).map { it.groupValues[1] }.toSet()
            if ("vide" !in kinds && "soun" !in kinds) return null
            val codec = listOf("mp4a", "Opus", "fLaC", "ec-3", "ac-3").firstOrNull { it in text }?.lowercase()
            return StreamContent("vide" in kinds, codec.takeIf { "soun" in kinds })
        }

        private fun ofTs(head: ByteArray): StreamContent? {
            fun at(i: Int) = head[i].toInt() and 0xFF
            val packets = head.size / 188
            if (packets == 0 || (0 until packets).any { at(it * 188) != 0x47 }) return null
            var listId = -1
            for (packet in 0 until packets) {
                val start = packet * 188
                if (at(start + 1) and 0x40 == 0) continue
                val id = (at(start + 1) and 0x1F shl 8) or at(start + 2)
                val payload = start + 4 + if (at(start + 3) and 0x20 != 0) at(start + 4) + 1 else 0
                val end = start + 188
                if (payload >= end || (id != 0 && id != listId)) continue
                val table = payload + 1 + at(payload)
                if (table + 12 > end) continue
                val last = minOf(end, table + 3 + ((at(table + 1) and 0x0F shl 8) or at(table + 2)) - 4)
                if (id == 0) {
                    listId = (at(table + 10) and 0x1F shl 8) or at(table + 11)
                } else {
                    var i = table + 12 + ((at(table + 10) and 0x0F shl 8) or at(table + 11))
                    val types = ArrayList<Int>()
                    while (i + 5 <= last) {
                        types += at(i)
                        i += 5 + ((at(i + 3) and 0x0F shl 8) or at(i + 4))
                    }
                    if (types.none { it in pictureTypes || it in soundTypes }) return null
                    return StreamContent(types.any { it in pictureTypes }, types.firstNotNullOfOrNull { soundTypes[it] })
                }
            }
            return null
        }
    }
}
