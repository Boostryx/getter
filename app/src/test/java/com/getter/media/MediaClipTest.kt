package com.getter.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaClipTest {
    @Test
    fun typingDigitsMakesATime() {
        val typed = listOf("" to "", "0" to "", "5" to "0:05", "83" to "0:83", "123" to "1:23", "1:234" to "12:34", "10203" to "1:02:03", "1:2" to "0:12", "a" to "")
        typed.forEach { (text, time) -> assertEquals(text, time, MediaClip.typed(text)) }
    }

    @Test
    fun timesAreReadAndWritten() {
        assertEquals(3723, MediaClip.seconds("1:02:03"))
        assertEquals(83, MediaClip.seconds("0:83"))
        assertNull(MediaClip.seconds(""))
        listOf(0 to "0:00", 83 to "1:23", 754 to "12:34", 3723 to "1:02:03").forEach { (sec, text) -> assertEquals(text, MediaClip.clock(sec)) }
    }

    @Test
    fun theWholeVideoIsNoPart() {
        assertNull(MediaClip.of(0, null, 100))
        assertNull(MediaClip.of(0, 100, 100))
        assertNull(MediaClip.of(0, 120, 100))
        assertEquals(MediaClip(10, null, 100), MediaClip.of(10, 100, 100))
        assertEquals(MediaClip(0, 50, 0), MediaClip.of(0, 50, 0))
    }

    @Test
    fun impossiblePartsAreRefused() {
        assertTrue(MediaClip.isPossible(10, 20, 100))
        assertTrue(MediaClip.isPossible(10, null, 0))
        assertFalse(MediaClip.isPossible(20, 20, 100))
        assertFalse(MediaClip.isPossible(100, null, 100))
    }

    @Test
    fun aPartKnowsItsShareAndName() {
        assertEquals(0.25, MediaClip(50, 75, 100).share!!, 0.001)
        assertEquals(0.5, MediaClip(50, null, 100).share!!, 0.001)
        assertNull(MediaClip(50, 75).share)
        assertEquals(" (1.05-1.02.03)", MediaClip(65, 3723).nameSuffix)
        assertEquals(" (1.05-end)", MediaClip(65, null).nameSuffix)
    }

    @Test
    fun aPartSurvivesSaving() {
        listOf(MediaClip(65, 90, 200), MediaClip(65, null)).forEach { clip ->
            val source = MediaSourceRef("https://site.example/v", null, 720, false, clip = clip)
            assertEquals(source, MediaSourceRef.decode(source.encode()))
        }
        assertNull(MediaSourceRef.decode(MediaSourceRef("https://site.example/v", null, 720, false).encode())!!.clip)
    }

    private fun playlist(vararg lengths: Double) = HlsMediaPlaylist(
        lengths.mapIndexed { i, sec -> HlsSegment(i, "s$i", sec, null, null, i.toLong(), null, 0) }, 6.0, true, "VOD"
    )

    @Test
    fun aStreamGivesOnlyThePiecesOfThePart() {
        val stream = playlist(6.0, 6.0, 6.0, 6.0)
        fun picked(from: Double, to: Double?) = stream.piecesBetween(from, to)?.let { p -> p.startSec to p.playlist.segments.map { it.index } }
        assertEquals(6.0 to listOf(1, 2), picked(8.0, 13.0))
        assertEquals(6.0 to listOf(1), picked(6.0, 12.0))
        assertEquals(12.0 to listOf(2, 3), picked(13.0, null))
        assertEquals(0.0 to listOf(0), picked(0.0, 3.0))
        assertNull(picked(24.0, null))
    }

    @Test
    fun subtitlesMoveWithThePart() {
        val srt = "1\r\n00:00:01,000 --> 00:00:02,000\r\nbefore\r\n\r\n2\n00:01:04,500 --> 00:01:06,000\n<i>one</i>\ntwo\n\n3\n00:01:19,000 --> 00:01:25,000\nlast\n\n4\n00:02:00,000 --> 00:02:01,000\nafter\n"
        assertEquals(
            "1\n00:00:00,000 --> 00:00:01,000\n<i>one</i>\ntwo\n\n2\n00:00:14,000 --> 00:00:15,000\nlast\n\n",
            cutSrt(srt, 65.0, 80.0)
        )
        assertEquals("", cutSrt(srt, 30.0, 40.0))
    }

    @Test
    fun aPartKeepsTheKindOfFileIfItCan() {
        assertTrue(MediaClip.canCut("film.MP4"))
        assertTrue(MediaClip.canCut("song.mp3"))
        listOf("app.apk", "film.ts", "film", "list.m3u8").forEach { assertFalse(it, MediaClip.canCut(it)) }
        assertEquals("mkv", MediaClip.containerFor("film.avi"))
        assertEquals("webm", MediaClip.containerFor("film.webm"))
    }

    @Test
    fun soundIsSavedAsWhatItIs() {
        assertEquals("opus", MediaClip.soundExtension("opus", "opus"))
        assertEquals("m4a", MediaClip.soundExtension("opus", "mp4a.40.2"))
        assertEquals("m4a", MediaClip.soundExtension("m4a", "mp4a.40.2"))
        assertEquals("mp3", MediaClip.soundExtension("mp3", "opus"))
        assertNull(MediaClip.soundExtension("m4a", "opus"))
        assertNull(MediaClip.soundExtension("opus", null))
    }

    private fun picked(json: String, isSound: Boolean = false) = MediaExtractor.pickedFormat(org.json.JSONObject(json), "https://site.example/v", isSound)

    @Test
    fun aPartIsLoadedFromTheVideosOwnAddresses() {
        val video = """{"format_id":"1","url":"https://cdn.example/v","protocol":"https","vcodec":"avc1","acodec":"none","ext":"mp4","height":720}"""
        val sound = """{"format_id":"2","url":"https://cdn.example/a","protocol":"https","vcodec":"none","acodec":"mp4a.40.2","ext":"m4a"}"""
        val both = picked("""{"title":"T","requested_formats":[$video,$sound]}""")!!
        assertEquals("https://cdn.example/v" to "https://cdn.example/a", both.url to both.audioUrl)
        assertEquals(MediaDownloadMode.HTTP, both.mode)

        val one = picked("""{"title":"T","format_id":"3","url":"https://cdn.example/f.m3u8","protocol":"m3u8_native","vcodec":"avc1","acodec":"mp4a","ext":"mp4"}""")!!
        assertEquals(MediaDownloadMode.HLS, one.mode)

        val onlySound = picked("""{"title":"T","format_id":"2","url":"https://cdn.example/a","protocol":"https","vcodec":"none","acodec":"opus","ext":"webm"}""", isSound = true)!!
        assertEquals("https://cdn.example/a", onlySound.url)
    }

    @Test
    fun aDownloadWaitsUntilTheSiteReleasesIt() {
        val video = """{"format_id":"1","url":"https://cdn.example/v","protocol":"https","vcodec":"avc1","acodec":"none","ext":"mp4","available_at":1000}"""
        val sound = """{"format_id":"2","url":"https://cdn.example/a","protocol":"https","vcodec":"none","acodec":"mp4a.40.2","ext":"m4a","available_at":1003}"""
        assertEquals(1003L, picked("""{"title":"T","requested_formats":[$video,$sound]}""")!!.availableAt)
        assertEquals(3_500L, MediaDownloader.releaseWaitMs(1003, 1_000_000))
        assertEquals(0L, MediaDownloader.releaseWaitMs(1003, 1_010_000))
        assertEquals(30_000L, MediaDownloader.releaseWaitMs(999_999, 1_000_000))
        assertEquals(0L, MediaDownloader.releaseWaitMs(0, 1_000_000))
        val source = MediaSourceRef("https://site.example/v", null, 720, false, availableAt = 1003)
        assertEquals(source, MediaSourceRef.decode(source.encode()))
    }

    @Test
    fun whatOnlyTheVideoToolsCanLoadStaysWithThem() {
        assertNull(picked("""{"title":"T","format_id":"3","url":"https://cdn.example/m.mpd","protocol":"http_dash_segments","vcodec":"avc1","acodec":"mp4a","ext":"mp4"}"""))
        assertNull(picked("""{"title":"T","is_live":true,"format_id":"3","url":"https://cdn.example/f","protocol":"https","vcodec":"avc1","acodec":"mp4a","ext":"mp4"}"""))
        assertNull(picked("""{"title":"T","entries":[]}"""))
    }

    @Test
    fun theTimesInAPartAreRead() {
        val times = MediaCutter.timesIn("Input #0, matroska,webm, from 'part0.mkv':\n  Duration: 01:03:00.02, start: 3774.997000, bitrate: 0 kb/s")!!
        assertEquals(3774.997, times.start, 0.0001)
        assertEquals(3780.02, times.endInclusive, 0.0001)
        assertNull(MediaCutter.timesIn("  Duration: N/A, start: 0.000000, bitrate: N/A"))
        assertNull(MediaCutter.timesIn(""))
    }

    @Test
    fun anotherPartOfTheVideoStartsTheDownloadAgain() {
        fun decide(saved: MediaClip?, picked: MediaClip?) = MediaRefreshPolicy.decide(
            taskMode = MediaDownloadMode.HLS,
            taskContainer = "mp4",
            source = MediaSourceRef("https://site.example/v", null, 720, false, clip = saved),
            taskRefererUrl = null,
            pickedPageUrl = "https://site.example/v",
            format = MediaFormat("f", "https://site.example/s.m3u8", mode = MediaDownloadMode.HLS, height = 720),
            pickedContainer = "mp4",
            pickedClip = picked
        )
        assertEquals(MediaRefreshPolicy.Action.RESUME, decide(MediaClip(5, 9, 100), MediaClip(5, 9)))
        assertEquals(MediaRefreshPolicy.Action.RESUME, decide(null, null))
        assertEquals(MediaRefreshPolicy.Action.RESTART, decide(null, MediaClip(5, 9)))
        assertEquals(MediaRefreshPolicy.Action.RESTART, decide(MediaClip(5, 9), null))
    }
}
