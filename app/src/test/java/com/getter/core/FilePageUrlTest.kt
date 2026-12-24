package com.getter.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Web pages about a file must open in the browser; links to the file itself must download. */
class FilePageUrlTest {

    @Test
    fun pagesAboutAFileAreNotDownloads() {
        listOf(
            "https://commons.wikimedia.org/wiki/File:Big_Buck_Bunny_4K.webm",
            "https://commons.m.wikimedia.org/wiki/File:Big_Buck_Bunny_4K.webm",
            "https://en.wikipedia.org/wiki/File%3AExample.ogg",
            "https://de.wikipedia.org/wiki/Datei:Beispiel.mp3",
            "https://ru.wikipedia.org/wiki/%D0%A4%D0%B0%D0%B9%D0%BB:Example.pdf",
            "https://commons.wikimedia.org/wiki/File:AC/DC_live.webm",
            "https://commons.wikimedia.org/wiki/File:Film.webm?uselang=de#file",
            "https://github.com/user/repo/blob/main/app/app.apk",
            "https://gitlab.com/group/project/-/blob/main/manual.pdf"
        ).forEach { assertFalse(it, MdmFileUtils.isDirectDownloadableUrl(it)) }
    }

    @Test
    fun linksToFilesStillDownload() {
        listOf(
            "https://upload.wikimedia.org/wikipedia/commons/c/c0/Big_Buck_Bunny_4K.webm",
            "https://github.com/user/repo/releases/download/v1.0.0/App-v1.0.0.apk",
            "https://github.com/user/repo/raw/main/app.apk",
            "https://raw.githubusercontent.com/user/repo/main/app.apk",
            "https://example.com/files/12:30-recording.mp3",
            "https://example.com:8443/film.mp4",
            "https://example.com/blob/film.mkv?token=a/b",
            "https://example.com/wiki/manual.pdf"
        ).forEach { assertTrue(it, MdmFileUtils.isDirectDownloadableUrl(it)) }
    }
}
