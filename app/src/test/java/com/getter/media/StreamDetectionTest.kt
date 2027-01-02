package com.getter.media

import com.getter.core.typeByContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamDetectionTest {
    private val site = "https://a.example"

    private fun stream(path: String, at: Long, song: SongTags? = null) =
        SniffedMedia("$site/$path", StreamKind.HLS, "$site/", "A page", emptyMap(), null, detectedAt = at, song = song)

    private fun bytes(text: String) = text.toByteArray(Charsets.ISO_8859_1)

    private fun packet(id: Int, table: IntArray) = ByteArray(188) { -1 }.also { all ->
        val start = intArrayOf(0x47, 0x40 or (id shr 8), id and 0xFF, 0x10, 0)
        (start + table).forEachIndexed { i, value -> all[i] = value.toByte() }
    }

    private fun ts(vararg types: Int): ByteArray {
        val list = intArrayOf(0x00, 0xB0, 13, 0, 1, 0xC1, 0, 0, 0, 1, 0xE1, 0x00, 0, 0, 0, 0)
        val streams = types.flatMap { listOf(it, 0xE1, 0x01, 0xF0, 0) }.toIntArray()
        return packet(0, list) + packet(0x100, intArrayOf(0x02, 0xB0, 13 + streams.size, 0, 1, 0xC1, 0, 0, 0xE1, 0, 0xF0, 0) + streams + IntArray(4))
    }

    @Test
    fun piecesShowWhetherAStreamHasAPicture() {
        assertTrue(StreamContent.of(ts(0x1B, 0x0F))!!.hasPicture)
        val sound = StreamContent.of(ts(0x0F))!!
        assertFalse(sound.hasPicture)
        assertEquals("mp4a", sound.soundCodec)
        val mp4 = StreamContent.of(bytes("\u0000\u0000\u0000\u0018ftypiso5....moov....hdlr\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000soun....mp4a"))!!
        assertFalse(mp4.hasPicture)
        assertEquals("mp4a", mp4.soundCodec)
        assertTrue(StreamContent.of(bytes("\u0000\u0000\u0000\u0018ftypiso5....moov....hdlr\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000vide....avc1"))!!.hasPicture)
        assertNull(StreamContent.of(bytes("<html><body>Not found</body></html>")))
    }

    @Test
    fun theTagInFrontOfASoundPieceSaysNothing() {
        val tag = bytes("ID3\u0004\u0000\u0000\u0000\u0000\u0000\u0004....")
        assertEquals("mp4a", StreamContent.of(tag + bytes("\u00FF\u00F1\u0050\u0080"))!!.soundCodec)
        assertEquals("mp3", StreamContent.of(tag + bytes("\u00FF\u00FB\u0050\u0080"))!!.soundCodec)
        assertNull(StreamContent.of(tag))
    }

    @Test
    fun aSongIsGivenToTheStreamThatBeganWithIt() {
        val one = SongTags("One", "Someone")
        val two = SongTags("Two", "Someone")
        val first = MediaSniffer.withSong(MediaSniffer.TabMedia(items = listOf(stream("1/a.m3u8", 1_000))), one, "", 2_000)
        assertEquals(listOf(one), first.items.map { it.song })
        val second = MediaSniffer.withSong(first.copy(items = first.items + stream("2/a.m3u8", 90_000)), two, "", 91_000)
        assertEquals(listOf(one, two), second.items.map { it.song })
        assertEquals(2, second.count)
        assertNull("played again", MediaSniffer.withSong(second, one, "", 99_000).nextSong)
        assertEquals(one, MediaSniffer.withSong(MediaSniffer.TabMedia(), one, "", 1_000).nextSong?.tags)
    }

    @Test
    fun onlyTheQualitiesOfAStreamShareItsSong() {
        val one = SongTags("One", "Someone")
        val items = listOf(stream("1/all.m3u8?key=1", 1_000, one))
        assertEquals(one, MediaSniffer.songOfSameStream(items, "$site/1/high/a.m3u8", 2_000))
        assertNull("the next song", MediaSniffer.songOfSameStream(items, "$site/2/all.m3u8", 2_000))
        assertNull("much later", MediaSniffer.songOfSameStream(items, "$site/1/high/a.m3u8", 60_000))
    }

    @Test
    fun requestsOfPlayersAreRecognised() {
        val player = mapOf("Accept-Encoding" to "identity;q=1, *;q=0", "Range" to "bytes=0-")
        assertTrue(MediaSniffer.isForPlayer("$site/play/9", player))
        assertFalse("a later part", MediaSniffer.isForPlayer("$site/play/9", player + ("Range" to "bytes=500-")))
        assertFalse(MediaSniffer.isForPlayer("$site/play/9", mapOf("Accept-Encoding" to "gzip, deflate")))
        assertFalse(MediaSniffer.isForPlayer("blob:$site/1", player))
    }

    @Test
    fun theBeginningTellsTheTypeWhenTheServerDoesNot() {
        assertEquals("audio/mpeg", typeByContent("application/octet-stream", bytes("ID3\u0004")))
        assertEquals("audio/mpeg", typeByContent(null, bytes("\u00FF\u00FB\u0090\u0064")))
        assertEquals("audio/mp4", typeByContent("binary/octet-stream", bytes("\u0000\u0000\u0000\u0020ftypM4A \u0000")))
        assertEquals("video/mp4", typeByContent("application/octet-stream", bytes("\u0000\u0000\u0000\u0020ftypisom\u0000")))
        assertEquals("application/octet-stream", typeByContent("application/octet-stream", bytes("PK\u0003\u0004............")))
        assertEquals("video/mp4", typeByContent("video/mp4", bytes("ID3\u0004")))
    }

    @Test
    fun goingBackToAPageBringsBackWhatItHad() {
        val tab = "going-back"
        fun report(json: String, page: String) = MediaSniffer.onScriptReport(tab, json, page, "")
        fun found() = MediaSniffer.forTab(tab).items.map { it.url }
        MediaSniffer.onPageStarted(tab, "$site/one")
        report("""{"kind":"file","url":"$site/one.mp4"}""", "$site/one")
        MediaSniffer.onPageStarted(tab, "$site/two")
        report("""{"kind":"file","url":"$site/two.mp4"}""", "$site/two")
        assertEquals(listOf("$site/two.mp4"), found())
        // The page is shown as it was left and says so.
        MediaSniffer.onPageStarted(tab, "$site/one")
        assertEquals(emptyList<String>(), found())
        report("""{"kind":"back","url":"$site/one"}""", "$site/one")
        assertEquals(listOf("$site/one.mp4"), found())
        // It doesn't matter whether Getter or the page is first.
        report("""{"kind":"back","url":"$site/two"}""", "$site/one")
        MediaSniffer.onPageStarted(tab, "$site/two")
        assertEquals(listOf("$site/two.mp4"), found())
        MediaSniffer.clearTab(tab)
    }
}
