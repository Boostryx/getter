package com.getter.core

import com.getter.media.MediaFailure
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadProblemTest {
    private fun reason(error: Throwable) = DownloadProblem.reasonOf(error)

    @Test
    fun knownProblemsGetPlainWords() {
        assertEquals(DownloadProblem.STORAGE_FULL, reason(IOException("write failed: ENOSPC (No space left on device)")))
        assertEquals(DownloadProblem.CANT_WRITE, reason(FileNotFoundException("/storage/emulated/0/a.mp4: open failed: EACCES (Permission denied)")))
        assertEquals(DownloadProblem.NO_ADDRESS, reason(UnknownHostException("Unable to resolve host \"a.example\"")))
        assertEquals(DownloadProblem.TOO_SLOW, reason(SocketTimeoutException("timeout")))
        assertEquals(DownloadProblem.REFUSED_CONNECTION, reason(ConnectException("Failed to connect: ECONNREFUSED (Connection refused)")))
        assertEquals(DownloadProblem.NOT_CONNECTED, reason(ConnectException("Failed to connect to /127.0.0.1:9")))
        assertEquals(DownloadProblem.CONNECTION_LOST, reason(SSLException("Read error", SocketException("Connection reset by peer"))))
        assertEquals(DownloadProblem.NOT_SECURE, reason(SSLHandshakeException("Trust anchor for certification path not found.")))
        assertEquals(DownloadProblem.WEB_PAGE, reason(IllegalStateException("Server returned HTML webpage instead of file")))
        assertEquals(DownloadProblem.CUT_SHORT, reason(IllegalStateException("Download ended early (403 / 1404 bytes on disk)")))
    }

    @Test
    fun theErrorOfTheServerIsNamed() {
        assertEquals("The file isn't there anymore (error 404).", reason(PermanentHttpException(404, "Server returned HTTP 404")))
        assertEquals("The server answered with error 416.", reason(PermanentHttpException(416, "Server returned HTTP 416")))
        assertEquals("The site has a problem and can't send this file right now (error 503).", reason(IOException("HTTP 503 (server busy)")))
        assertTrue(reason(IllegalStateException("HTTP 403 while downloading")).startsWith("The site refused this download (error 403)."))
    }

    @Test
    fun readableMessagesStayWhole() {
        val long = "Getter can't read videos from this site directly. Play the video in Getter's browser and it can usually be detected there, " +
            "but it has to play for a few seconds first, or nothing of it is known. Then tap the button at the top."
        assertEquals(long, reason(MediaFailure(long)))
        assertEquals("The site took too long to answer. Try again", reason(ReadableIOException("The site took too long to answer. Try again")))
        assertNull(DownloadProblem.adviceFor(long))
    }

    @Test
    fun aVideoThatIsGoneIsNotTriedAgain() {
        val cause = Exception("WARNING: connection timed out, retrying\nERROR: [youtube] abc: Video unavailable. HTTP Error 404")
        assertFalse(NetworkMonitor.isTransientNetworkError(MediaFailure("The video isn't available (removed, private or region-locked)", cause)))
        assertTrue(NetworkMonitor.isTransientNetworkError(ReadableIOException("The site took too long to answer. Try again", cause)))
    }

    @Test
    fun anUnknownProblemIsToldAndCanBeReported() {
        val reason = reason(IllegalStateException("Something odd"))
        assertEquals("The download stopped with an unexpected error: Something odd", reason)
        assertNotNull(DownloadProblem.adviceFor(reason))
        assertTrue(reason(IllegalStateException()).endsWith("IllegalStateException"))
        assertEquals("Something odd", DownloadProblem.messageOf(IllegalStateException("Something odd")))
        assertNull(DownloadProblem.messageOf(IllegalStateException()))
    }

    @Test
    fun everyTextIsTranslated() {
        val reasons = with(DownloadProblem) {
            listOf(STORAGE_FULL, CANT_WRITE, NO_ADDRESS, TOO_SLOW, REFUSED_CONNECTION, NOT_CONNECTED, CONNECTION_LOST, NOT_SECURE, WEB_PAGE, CHANGED, CUT_SHORT, NOTHING_SENT, LIMITED) +
                listOf(403, 404, 416, 500).map { reasonOf(it) } + reasonOf(IllegalStateException("x"))
        }
        val texts = reasons + reasons.mapNotNull { DownloadProblem.adviceFor(it) }
        for (file in File("src/main/assets/i18n").listFiles().orEmpty()) {
            val known = JSONObject(file.readText()).keys().asSequence().toSet()
            for (text in texts) {
                val template = text.replace(Regex("error \\d{3}"), "error {0}").replace(Regex("error: x$"), "error: {0}")
                assertTrue("${file.name}: $template", template in known)
            }
        }
    }

    @Test
    fun theReportHasNothingPrivate() {
        val said = FailureLog.describe(
            IOException(
                "Couldn't open https://me:secret@files.example.com/private/My holiday.mp4?token=abc for /storage/emulated/0/Download/Getter/My holiday.mp4: open failed",
                IllegalStateException("magnet:?xt=urn:btih:abcdef&dn=Name was refused")
            )
        )
        listOf("secret", "token", "abc", "/private", "btih", "emulated").forEach { assertFalse("$it in $said", it in said) }
        for (name in listOf("“My holiday.mp4”", "„My holiday.mp4“", "« My holiday.mp4 »", "「My holiday.mp4」")) {
            assertEquals("Couldn't copy <file> to your folder", FailureLog.withoutPrivate("Couldn't copy $name to your folder"))
        }
        assertEquals("ERROR: [youtube]: Video unavailable", FailureLog.withoutPrivate("ERROR: [youtube] dQw4w9WgXcQ: Video unavailable"))
        assertTrue(said, "https://files.example.com/…" in said && "open failed" in said && "Caused by IllegalStateException" in said)
    }
}
