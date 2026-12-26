package com.getter.media

import android.content.Context
import android.net.LocalSocket
import android.net.LocalSocketAddress
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/** Runs scripts in a real WebView, as yt-dlp does for YouTube. Needs a phone, tablet or emulator, but no internet. */
@RunWith(AndroidJUnit4::class)
class WebViewScriptsTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun run(script: String) = runBlocking { WebViewScripts.run(context, script.toByteArray()) }

    @Test
    fun returnsWhatTheScriptPrints() {
        assertEquals("""{"a":"é \" \\ 狐"}""", run("""console.log(JSON.stringify({a: "é \" \\ 狐"}))"""))
        assertEquals("5", run("console.log(new Function('return 2 + 3')())"))
    }

    @Test
    fun largeScriptsAndAnswersArriveWhole() {
        val text = "x".repeat(4_000_000)
        assertEquals(4_000_000, run("console.log('$text')").length)
    }

    @Test
    fun errorsAreReported() {
        val error = runCatching { run("throw new Error('broken player')") }.exceptionOrNull()
        assertTrue("$error", error is IOException && error.message.orEmpty().contains("broken player"))
        assertTrue(runCatching { run("this is not javascript") }.exceptionOrNull() is IOException)
        assertTrue(runCatching { run("var nothing = 1") }.exceptionOrNull() is IOException)
    }

    @Test
    fun scriptsCannotLoadAnything() {
        val script = """
            var blocked = [];
            document.addEventListener('securitypolicyviolation', function (e) { blocked.push(e.blockedURI); });
            var request = new XMLHttpRequest();
            try { request.open('GET', 'https://example.org/', false); request.send(); console.log('loaded ' + request.status); }
            catch (e) { console.log('refused'); }"""
        assertEquals("refused", run(script))
    }

    @Test
    fun ytdlpIsAnsweredOverTheSocket() = runBlocking {
        var path = ""
        YtdlpHelper.serving(context) { socketPath ->
            path = socketPath!!
            val answers = (1..3).map { n -> async(Dispatchers.IO) { ask(path, "console.log($n * 10)") } }.awaitAll()
            assertEquals(listOf(true to "10", true to "20", true to "30"), answers)
            val failed = withContext(Dispatchers.IO) { ask(path, "throw new Error('no')") }
            assertFalse(failed.first)
            assertTrue(failed.second.contains("no"))
        }
        assertFalse(File(path).exists())
    }

    @Test
    fun aRunThatNeverAsksEndsAtOnce() = runBlocking {
        val start = System.nanoTime()
        repeat(20) { YtdlpHelper.serving(context) { } }
        assertTrue((System.nanoTime() - start) / 1_000_000 < 3_000)
    }

    private fun ask(path: String, script: String): Pair<Boolean, String> = LocalSocket().use { socket ->
        socket.connect(LocalSocketAddress(path, LocalSocketAddress.Namespace.FILESYSTEM))
        val bytes = script.toByteArray()
        DataOutputStream(socket.outputStream).run { writeByte('S'.code); writeInt(bytes.size); write(bytes); flush() }
        val input = DataInputStream(socket.inputStream)
        input.readBoolean() to String(ByteArray(input.readInt()).also { input.readFully(it) })
    }
}
