package com.getter.browser

import com.getter.media.MediaDownloadMode
import com.getter.media.MediaFormat
import com.getter.media.MediaItem
import com.getter.media.SniffedMedia
import com.getter.media.SongTags
import com.getter.media.StreamKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageStreamsTest {
    private val site = "https://a.example"

    private fun media(path: String, at: Long = 0, song: SongTags? = null) =
        SniffedMedia("$site/$path", StreamKind.HLS, "$site/", "A page", emptyMap(), null, detectedAt = at, song = song)

    private fun format(path: String, height: Int, source: String = "hls-media") =
        MediaFormat(id = path, url = "$site/$path", mode = MediaDownloadMode.HLS, height = height, ext = if (height > 0) "mp4" else "m4a", isAudioOnly = height == 0, source = source)

    private fun item(vararg formats: MediaFormat, duration: Double = 100.0) = MediaItem("A page", "$site/", null, duration, formats.toList(), "hls")

    @Test
    fun aVideoWithItsQualitiesIsOneEntry() {
        val entries = PageStreams.entries(
            listOf(
                PageStreams.Stream(media("v/all.m3u8"), item(format("v/720.m3u8", 720, "hls-master"), format("v/1080.m3u8", 1080, "hls-master"))),
                PageStreams.Stream(media("v/720.m3u8", 5), item(format("v/720.m3u8", 720)))
            )
        )
        assertEquals(listOf("$site/v/all.m3u8"), entries.map { it.url })
        assertEquals(GrabType.VIDEO, entries.single().type)
        assertEquals(2, entries.single().media!!.formats.size)
    }

    @Test
    fun qualitiesThatAreLoadedOneByOneAreOneEntry() {
        val entries = PageStreams.entries(
            listOf(
                PageStreams.Stream(media("v/720.m3u8"), item(format("v/720.m3u8", 720))),
                PageStreams.Stream(media("v/1080.m3u8", 5), item(format("v/1080.m3u8", 1080), duration = 101.0)),
                PageStreams.Stream(media("ad/720.m3u8", 6), item(format("ad/720.m3u8", 720), duration = 15.0))
            )
        )
        assertEquals(listOf(1, 2), entries.map { it.media!!.formats.size })
    }

    @Test
    fun songsPlayedOneAfterAnotherKeepTheirNames() {
        val entries = PageStreams.entries(
            listOf(
                PageStreams.Stream(media("1/a.m3u8", 1, SongTags("One", "Someone")), item(format("1/a.m3u8", 0))),
                PageStreams.Stream(media("2/a.m3u8", 9, SongTags("Two", "Someone")), item(format("2/a.m3u8", 0)))
            )
        )
        assertEquals(listOf("Someone - Two", "Someone - One"), entries.map { it.title })
        assertEquals(listOf(GrabType.MUSIC, GrabType.MUSIC), entries.map { it.type })
        assertEquals("Someone - Two", entries.first().media!!.title)
    }

    @Test
    fun aStreamIsShownBeforeItWasRead() {
        val entry = PageStreams.entries(listOf(PageStreams.Stream(media("v/all.m3u8")), PageStreams.Stream(media("v/720.m3u8")))).single()
        assertTrue(entry.isReading)
        assertEquals("A page", entry.title)
        assertTrue("only written on the page", PageStreams.entries(listOf(PageStreams.Stream(media("x.m3u8"), isGuess = true))).isEmpty())
    }

    @Test
    fun streamsOfThePlayerAreInTheListOfThePage() {
        val scanned = listOfNotNull(PageScan.itemOf("$site/about", "About", "link"), PageScan.itemOf("$site/v/all.m3u8", "", "text"))
        val streams = PageStreams.entries(listOf(PageStreams.Stream(media("v/all.m3u8"), item(format("v/720.m3u8", 720)))))
        assertEquals(listOf("A page", "About"), PageScan.merge(scanned, emptyList(), streams).map { it.title })
    }
}
