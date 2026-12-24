package com.getter.media

import com.getter.media.MediaRefreshPolicy.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaRefreshTest {
    private val page = "https://www.example.com/watch/123"
    private val source = MediaSourceRef(pageUrl = page, selector = null, height = 720, audioOnly = false)

    private fun hls(height: Int = 720, audioOnly: Boolean = false) =
        MediaFormat(id = "f$height", url = "https://cdn.example.net/$height.m3u8?token=new", mode = MediaDownloadMode.HLS, height = height, isAudioOnly = audioOnly)

    private fun decide(
        format: MediaFormat = hls(),
        pickedPage: String = page,
        taskMode: String? = MediaDownloadMode.HLS,
        container: String = "mp4",
        src: MediaSourceRef? = source
    ) = MediaRefreshPolicy.decide(taskMode, "mp4", src, null, pickedPage, format, container)

    @Test
    fun sameQualityOnSamePageResumes() {
        assertEquals(Action.RESUME, decide())
    }

    @Test
    fun mobilePageOfSameSiteStillResumes() {
        assertEquals(Action.RESUME, decide(pickedPage = "https://m.example.com/watch/123"))
    }

    @Test
    fun otherQualityRestartsTheSameDownload() {
        assertEquals(Action.RESTART, decide(format = hls(height = 1080)))
    }

    @Test
    fun otherContainerRestarts() {
        assertEquals(Action.RESTART, decide(container = "mkv"))
    }

    @Test
    fun otherSiteIsANewDownload() {
        assertEquals(Action.NEW_DOWNLOAD, decide(pickedPage = "https://another-site.org/video"))
    }

    @Test
    fun plainFileDownloadIsNeverTakenOver() {
        assertEquals(Action.NEW_DOWNLOAD, decide(taskMode = null))
    }

    @Test
    fun ytdlpNeedsTheSameFormatSelectorToResume() {
        val src = source.copy(selector = "137+140")
        val same = hls().copy(mode = MediaDownloadMode.YTDLP, ytdlpSelector = "137+140")
        val other = hls().copy(mode = MediaDownloadMode.YTDLP, ytdlpSelector = "22")
        assertEquals(Action.RESUME, decide(format = same, taskMode = MediaDownloadMode.YTDLP, src = src))
        assertEquals(Action.RESTART, decide(format = other, taskMode = MediaDownloadMode.YTDLP, src = src))
    }

    @Test
    fun sameSiteMatching() {
        assertTrue(MediaRefreshPolicy.sameSite("https://www.example.com/a", "https://example.com/b"))
        assertTrue(MediaRefreshPolicy.sameSite("https://video.example.com/a", "https://example.com/b"))
        assertFalse(MediaRefreshPolicy.sameSite("https://example.com/a", "https://notexample.com/b"))
        assertFalse(MediaRefreshPolicy.sameSite("not a url", "https://example.com/b"))
    }

    private fun playlist(durations: List<Double>, tokens: String) = HlsMediaPlaylist(
        segments = durations.mapIndexed { i, d ->
            HlsSegment(i, "https://cdn.example.net/seg$i.ts?$tokens", d, null, null, i.toLong(), null, 0)
        },
        targetDurationSec = 6.0,
        isEnded = true,
        playlistType = "VOD"
    )

    @Test
    fun refreshedLinksOfSameStreamKeepTheirPieces() {
        val a = HlsResumeCheck.fingerprint(listOf("v" to playlist(listOf(6.0, 6.0, 4.5), "token=old")))
        val b = HlsResumeCheck.fingerprint(listOf("v" to playlist(listOf(6.0, 6.0, 4.5), "token=new")))
        assertEquals(a, b)
    }

    @Test
    fun differentStreamDiscardsOldPieces() {
        val a = HlsResumeCheck.fingerprint(listOf("v" to playlist(listOf(6.0, 6.0, 4.5), "t")))
        val shorter = HlsResumeCheck.fingerprint(listOf("v" to playlist(listOf(6.0, 6.0), "t")))
        val retimed = HlsResumeCheck.fingerprint(listOf("v" to playlist(listOf(4.0, 4.0, 4.0), "t")))
        val withAudio = HlsResumeCheck.fingerprint(listOf("v" to playlist(listOf(6.0, 6.0, 4.5), "t"), "a" to playlist(listOf(6.0), "t")))
        assertNotEquals(a, shorter)
        assertNotEquals(a, retimed)
        assertNotEquals(a, withAudio)
    }
}
