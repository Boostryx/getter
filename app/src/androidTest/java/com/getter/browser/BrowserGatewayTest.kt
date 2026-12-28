package com.getter.browser

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.getter.core.DnsProvider
import com.getter.core.UserPreferencesManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class BrowserGatewayTest {
    private lateinit var before: DnsProvider
    private val site = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))

    @Before
    fun setUp() {
        UserPreferencesManager.init(InstrumentationRegistry.getInstrumentation().targetContext)
        before = UserPreferencesManager.dnsProvider.value
        UserPreferencesManager.setDnsProvider(DnsProvider.CLOUDFLARE)
        thread(isDaemon = true) {
            runCatching { while (true) site.accept().use { it.getOutputStream().write("hello\n".toByteArray()) } }
        }
    }

    @After
    fun tearDown() {
        site.close()
        UserPreferencesManager.setDnsProvider(before)
    }

    /** What a site's service worker does: the WebView can't add the password to its requests. */
    @Test
    fun gettersOwnConnectionsNeedNoPassword() {
        val gateway = URI(checkNotNull(BrowserDnsProxy.encryptedDnsProxyUrl()))
        repeat(5) {
            Socket("127.0.0.1", gateway.port).use { socket ->
                socket.soTimeout = 10_000
                socket.getOutputStream().write("CONNECT 127.0.0.1:${site.localPort} HTTP/1.1\r\n\r\n".toByteArray())
                val answer = socket.getInputStream().bufferedReader()
                assertEquals("HTTP/1.1 200 Connection established", answer.readLine())
                assertEquals("", answer.readLine())
                assertEquals("hello", answer.readLine())
            }
        }
    }
}
