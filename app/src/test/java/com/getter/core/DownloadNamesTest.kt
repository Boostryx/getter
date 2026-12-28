package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNamesTest {

    @Test
    fun `reserved and hidden characters are replaced or removed`() {
        assertEquals("a_b_c_d_e_.txt", sanitizeFileName("a/b\\c:d*e?.txt"))
        assertEquals("two_words.zip", sanitizeFileName("  two   words.zip "))
        assertEquals("invoice_gpj.exe", sanitizeFileName("invoice_\u202Egpj.exe"))
    }

    @Test
    fun `a name can't leave its folder`() {
        assertEquals("etc_passwd", sanitizeFileName("../../etc/passwd"))
        assertEquals("", sanitizeFileName(".."))
        assertEquals("_.._up.txt", cleanRenameTitle("../../up.txt"))
        assertNull(cleanRenameTitle(" .. "))
    }

    @Test
    fun `long names are cut but keep their extension`() {
        val name = sanitizeFileName("文".repeat(200) + ".mp4")
        assertTrue(name.toByteArray().size <= 210)
        assertTrue(name.endsWith("文.mp4"))
    }

    @Test
    fun `long names of emoji are cut between two of them`() {
        val name = sanitizeFileName("😀".repeat(100) + ".mp4")
        assertTrue(name.toByteArray().size <= 210)
        assertEquals("😀".repeat(name.codePointCount(0, name.length) - 4) + ".mp4", name)
    }

    @Test
    fun `only a renewed link goes on with an old download`() {
        val old = task("movie.mp4", "https://files.example.com/a/movie.mp4?key=1", DownloadStatus.PAUSED)
        fun renewed(task: DownloadTask, name: String, url: String, page: String? = null) = isRenewedLinkOf(task, name, url, page)

        assertTrue(renewed(old, "movie.mp4", "https://files.example.com/a/movie.mp4?key=2"))
        assertFalse("another kind of file", renewed(old, "movie.srt", "https://files.example.com/a/movie.srt"))
        assertFalse("another folder", renewed(old, "movie.mp4", "https://files.example.com/b/movie.mp4"))
        assertFalse("another site", renewed(old, "movie.mp4", "https://other.example.org/a/movie.mp4"))
        assertFalse("already finished", renewed(old.copy(status = DownloadStatus.COMPLETED), "movie.mp4", old.url))

        // An expired link often gets a new address, on the same site or from the same page.
        val expired = old.copy(status = DownloadStatus.NEEDS_REFRESH, refererUrl = "https://www.example.com/movie")
        assertTrue(renewed(expired, "Movie.mp4", "https://files.example.com/x9/movie.mp4"))
        assertTrue(renewed(expired, "movie.mp4", "https://cdn7.example.net/x9/movie.mp4", "https://example.com/movie?again"))
        assertFalse(renewed(expired, "movie.mp4", "https://cdn7.example.net/x9/movie.mp4", "https://elsewhere.example/"))
    }

    @Test
    fun `a typed name is recognized after a restart`() {
        val url = "https://example.com/get/file.zip?id=4"
        assertFalse(looksNamedByUser(task("file.zip", url)))
        assertFalse(looksNamedByUser(task("getter_download_17.bin", "https://example.com/")))
        assertTrue(looksNamedByUser(task("Holiday.zip", url)))
    }

    private fun task(title: String, url: String, status: DownloadStatus = DownloadStatus.PAUSED) = DownloadTask(
        id = "id", title = title, url = url, totalBytes = -1, downloadedBytes = 0, speedBytesPerSec = 0, activeThreads = 0,
        status = status, category = DownloadCategory.GENERAL, mimeType = "application/octet-stream", destinationPath = "/files/$title"
    )

    @Test
    fun `the name comes from the address when there is no title`() {
        assertEquals("My_file.zip", resolveCleanFileName("https://example.com/dir/My%20file.zip?key=1#top", null))
        assertEquals("résumé.pdf", resolveCleanFileName("https://example.com/r%C3%A9sum%C3%A9.pdf", " "))
        assertEquals("100%_real.txt", resolveCleanFileName("https://example.com/100%25_real.txt", null))
        assertEquals("chosen.pdf", resolveCleanFileName("https://example.com/other.zip", "chosen.pdf"))
    }

    @Test
    fun `a file from a web page keeps its ending`() {
        val octets = "application/octet-stream"
        assertEquals("film.srt", nameWithItsEnding("https://example.com/a/film.srt?x=1", null, octets))
        assertEquals("app.xapk", nameWithItsEnding("https://example.com/app.xapk", null, "application/zip"))
        assertEquals("notes.md", nameWithItsEnding("https://example.com/notes.md", null, "text/plain; charset=utf-8"))
        assertEquals("data.json", nameWithItsEnding("https://example.com/data.json", null, octets))
        assertEquals("part.7z.001", nameWithItsEnding("https://example.com/part.7z.001", null, octets))
        assertEquals("Mein Film.ass", nameWithItsEnding("https://example.com/get.php", "attachment; filename=\"Mein Film.ass\"", octets))
        assertEquals("a+b.pdf", nameWithItsEnding("https://example.com/x", "attachment; filename*=UTF-8''a+b.pdf", octets))
        // Nothing to go by, so the type decides.
        assertNull(nameWithItsEnding("https://example.com/get.php?file=film.srt", null, octets))
        assertNull(nameWithItsEnding("https://example.com/version-1.2", null, octets))
        assertNull(nameWithItsEnding("https://example.com/", null, octets))
        assertNull(nameWithItsEnding("https://example.com/jane.doe", null, "application/pdf"))
    }

    @Test
    fun `a link found on a page is sorted by its file`() {
        assertEquals("film.mp4", grabbedFileName("Watch now. Part 1", "https://example.com/a/film.mp4?rate=40"))
        assertEquals("song.mp3", grabbedFileName("song.mp3", "https://example.com/get.php?id=3"))
        assertEquals("film.mkv", grabbedFileName("film.mkv", "https://example.com/film.mkv.html"))
        assertEquals("https://example.com/get.php", grabbedFileName("", "https://example.com/get.php"))
    }

    @Test
    fun `renaming keeps spaces`() {
        assertEquals("My holiday video.mp4", cleanRenameTitle("  My holiday video.mp4 "))
        assertNull(cleanRenameTitle("a".repeat(241)))
    }

    @Test
    fun `video titles stay readable and are never cut inside an emoji`() {
        assertEquals("Part 1 2 The end", cleanMediaTitle(" Part 1/2: The end. "))
        assertEquals("Two lines", cleanMediaTitle("Two\nlines?"))
        val cut = cleanMediaTitle("😀".repeat(100))
        assertTrue(cut.toByteArray().size <= 180)
        assertEquals("", cut.replace("😀", ""))
    }
}
