package com.getter.media

import android.content.Context
import android.util.Base64
import android.webkit.CookieManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** Reads pages with a real WebView from a small server in the test. Needs a phone, tablet or emulator, but no internet. */
@RunWith(AndroidJUnit4::class)
class WebViewPagesTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
    private val site = "http://127.0.0.1:${server.localPort}"

    private class Asked(val line: String, val headers: Map<String, String>, val body: ByteArray)

    private val asked = java.util.concurrent.CopyOnWriteArrayList<Asked>()

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching { server.accept() }.onSuccess { thread(isDaemon = true) { runCatching { it.use(::answer) } } }
        }
    }

    @After
    fun stop() {
        server.close()
        CookieManager.getInstance().setCookie(site, "test_login=; Max-Age=0")
    }

    @Test
    fun pageArrivesWithStatusAndHeaders() {
        val page = fetch("/page", headers = mapOf("X-Client" to "abc"), referer = "$site/before")
        assertEquals(200, page.getInt("status"))
        assertEquals("$site/page", page.getString("url"))
        assertEquals("yes", page.getJSONObject("headers").getString("x-test"))
        assertEquals("page é 狐", String(body(page)))
        val request = asked.single { it.line.startsWith("GET /page ") }
        assertEquals("abc", request.headers["x-client"])
        assertEquals("$site/before", request.headers["referer"])
        assertFalse("${request.headers}", request.headers.getValue("user-agent").contains("wv"))
    }

    @Test
    fun errorPagesAndRedirectsAreAnswers() {
        assertEquals(404, fetch("/missing").getInt("status"))
        assertEquals("$site/page", fetch("/moved").getString("url"))
        assertEquals(0, body(fetch("/empty")).size)
    }

    @Test
    fun postedBytesArriveUnchanged() {
        val bytes = ByteArray(256) { it.toByte() }
        fetch("/page", method = "POST", body = bytes)
        assertTrue(asked.single { it.line.startsWith("POST /page ") }.body.contentEquals(bytes))
    }

    @Test
    fun cookiesAreOnlySentWhenAllowed() {
        CookieManager.getInstance().setCookie(site, "test_login=secret")
        fetch("/page")
        assertEquals(null, asked.last { "/page" in it.line }.headers["cookie"])
        fetch("/page", browserCookies = true)
        assertEquals("test_login=secret", asked.last { "/page" in it.line }.headers["cookie"])
    }

    @Test
    fun videosAreNotReadIntoMemory() {
        val error = runCatching { fetch("/large") }.exceptionOrNull()
        assertTrue("$error", error is IOException && error.message.orEmpty().contains("too large"))
    }

    @Test
    fun onlyWebPagesCanBeAskedFor() {
        for (url in listOf("file:///data/local/tmp/a", "content://settings/system", "javascript:1")) {
            assertTrue(url, runCatching { fetch(url, base = "") }.exceptionOrNull() is IOException)
        }
        assertTrue(runCatching { fetch("http://127.0.0.1:1/", base = "") }.exceptionOrNull() is IOException)
    }

    private fun fetch(
        path: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        referer: String? = null,
        body: ByteArray? = null,
        browserCookies: Boolean = false,
        base: String = site
    ) = runBlocking {
        val question = JSONObject()
            .put("url", base + path)
            .put("method", method)
            .put("headers", JSONObject(headers))
            .put("referer", referer ?: JSONObject.NULL)
            .put("body", body?.let { Base64.encodeToString(it, Base64.NO_WRAP) } ?: JSONObject.NULL)
        JSONObject(WebViewPages.fetch(context, question, browserCookies))
    }

    private fun body(page: JSONObject): ByteArray = Base64.decode(page.getString("body"), Base64.DEFAULT)

    private fun answer(client: Socket) {
        val input = client.getInputStream()
        val head = ByteArrayOutputStream()
        while (!head.toString("ISO-8859-1").endsWith("\r\n\r\n")) head.write(input.read().also { if (it < 0) return })
        val lines = head.toString("ISO-8859-1").trim().split("\r\n")
        val headers = lines.drop(1).associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val body = ByteArray(headers["content-length"]?.toInt() ?: 0)
        var read = 0
        while (read < body.size) read += input.read(body, read, body.size - read)
        asked += Asked(lines[0], headers, body)
        val (status, extra, content) = when (lines[0].split(" ")[1]) {
            "/page" -> Triple("200 OK", "X-Test: yes\r\n", "page é 狐".toByteArray())
            "/moved" -> Triple("302 Found", "Location: /page\r\n", ByteArray(0))
            "/empty" -> Triple("200 OK", "", ByteArray(0))
            "/large" -> Triple("200 OK", "", ByteArray(9 * 1024 * 1024))
            else -> Triple("404 Not Found", "", "missing".toByteArray())
        }
        client.getOutputStream().run {
            write("HTTP/1.1 $status\r\n${extra}Content-Type: text/html\r\nContent-Length: ${content.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(content)
            flush()
        }
    }
}
