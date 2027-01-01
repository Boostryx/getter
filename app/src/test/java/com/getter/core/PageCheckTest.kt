package com.getter.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream

class PageCheckTest {
    private val page = "<!DOCTYPE html><html><head><title>Files</title></head>".toByteArray()
    private val apk = byteArrayOf(0x50, 0x4B, 3, 4, 0, 0, 8, 0) + ByteArray(100)

    private fun isPage(
        head: ByteArray,
        type: String? = "text/html; charset=utf-8",
        url: String = "https://example.com/app.apk",
        encoding: String? = null,
        name: String? = null
    ) = PageCheck.isPage(url, type, encoding, name, head)

    @Test
    fun filesWithTheWrongLabelAreFiles() {
        assertFalse(isPage(apk))
        assertFalse(isPage("%PDF-1.7\n%".toByteArray(), url = "https://example.com/get?id=1"))
        assertFalse(isPage("1\n00:00:01,000 --> 00:00:02,000\n<i>Hello</i>".toByteArray(), url = "https://example.com/film.srt?x=1"))
        assertFalse(isPage(page, name = "report.xls"))
    }

    @Test
    fun pagesArePages() {
        assertTrue(isPage(page))
        assertTrue(isPage("\n\n  <HTML lang=en>".toByteArray()))
        assertTrue(isPage("<!-- home --><div>Hi</div>".toByteArray()))
        assertTrue(isPage("<!-- gone --><html>".toByteArray(), url = "https://example.com/film.srt"))
        assertTrue(isPage(page, type = null))
        assertTrue(isPage(page, type = "application/octet-stream"))
        assertTrue(isPage("\uFEFF<html>".toByteArray(Charsets.UTF_16LE)))
    }

    @Test
    fun theLabelDecidesWhenTheContentCannot() {
        assertTrue(isPage(ByteArray(0)))
        assertFalse(isPage(ByteArray(0), type = "application/zip"))
        // Packed pages look like files.
        assertTrue(isPage(apk, encoding = "gzip"))
        assertFalse(isPage(apk, encoding = "identity"))
        // The source of a page, such as a raw file on GitHub.
        assertFalse(isPage(page, type = "text/plain", url = "https://example.com/template.vue"))
    }

    @Test
    fun peekingKeepsTheBeginning() {
        val all = ByteArray(5000) { (it % 251).toByte() }
        val input = BufferedInputStream(all.inputStream())
        assertArrayEquals(all.copyOf(PageCheck.HEAD_BYTES), PageCheck.peek(input))
        assertArrayEquals(all, input.readBytes())
        assertArrayEquals(ByteArray(3), PageCheck.peek(BufferedInputStream(ByteArray(3).inputStream())))
    }

    @Test
    fun aPageInPlaceOfAFileIsAPageWhateverItIsCalled() {
        assertTrue(isPage(page, type = "application/pdf", url = "https://example.com/manual.pdf"))
        assertTrue(isPage(page, name = "archive.zip"))
        assertFalse(isPage(page, name = "page.html"))
        assertFalse(isPage("%PDF-1.7".toByteArray(), type = "application/pdf", url = "https://example.com/manual.pdf"))
    }
}
