package com.getter.browser

import android.util.Log
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.getter.core.DnsOverHttpsResolver
import com.getter.core.DnsProvider
import com.getter.core.UserPreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Makes the browser tab use the DNS chosen in Settings.
 *
 * WebView looks host names up with the device's DNS and has no setting for another resolver. What it does
 * allow is a proxy, so while a DNS other than "System Default" is chosen, the browser is pointed at this
 * small proxy on 127.0.0.1. It looks each host up through [DnsOverHttpsResolver] (the same lookups downloads
 * use) and connects straight to the answer. HTTPS stays end-to-end encrypted: the proxy only opens a tunnel
 * (CONNECT) and never sees the page. Local addresses (localhost, 127.0.0.1, the app's own stream servers)
 * skip the proxy, as WebView always does for them.
 */
object BrowserDnsProxy {
    private const val TAG = "BrowserDnsProxy"
    private const val MAX_HEADER_BYTES = 64 * 1024
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val HEADER_TIMEOUT_MS = 30_000
    private const val BUFFER_SIZE = 32 * 1024

    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val threadIds = AtomicInteger()

    // Tunnels are long-lived and blocking, so they get their own threads instead of a shared dispatcher
    private val workers: ExecutorService = ThreadPoolExecutor(
        0, 256, 30L, TimeUnit.SECONDS, SynchronousQueue()
    ) { r -> Thread(r, "browser-dns-${threadIds.incrementAndGet()}").apply { isDaemon = true } }

    @Volatile
    private var server: ServerSocket? = null

    // Whether the browser is pointed at the proxy; checked so the default setting never loads WebView early
    private var overrideSet = false

    /** Follows the DNS setting for the rest of the process. Safe to call more than once. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            Log.w(TAG, "This WebView can't use a proxy; the browser keeps the device's DNS")
            return
        }
        scope.launch {
            UserPreferencesManager.dnsProvider.collect { provider ->
                runCatching { apply(provider) }.onFailure { Log.w(TAG, "Couldn't switch the browser's DNS", it) }
            }
        }
    }

    private suspend fun apply(provider: DnsProvider) {
        if (provider == DnsProvider.SYSTEM) {
            if (overrideSet) {
                withContext(Dispatchers.Main) {
                    ProxyController.getInstance().clearProxyOverride(Executor { it.run() }) {}
                }
                overrideSet = false
            }
            stopServer()
            return
        }
        val port = withContext(Dispatchers.IO) { ensureServer() }
        val config = ProxyConfig.Builder()
            .addProxyRule("127.0.0.1:$port")
            .build()
        withContext(Dispatchers.Main) {
            ProxyController.getInstance().setProxyOverride(config, Executor { it.run() }) {}
        }
        overrideSet = true
    }

    private fun ensureServer(): Int {
        server?.takeIf { !it.isClosed }?.let { return it.localPort }
        val socket = ServerSocket(0, 128, InetAddress.getByName("127.0.0.1"))
        server = socket
        Thread({ acceptLoop(socket) }, "browser-dns-accept").apply { isDaemon = true }.start()
        return socket.localPort
    }

    private fun stopServer() {
        val s = server ?: return
        server = null
        runCatching { s.close() }
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: IOException) {
                break
            }
            try {
                workers.execute { handle(client) }
            } catch (_: Exception) {
                // Too many open tunnels: refuse this one, the browser retries
                closeQuietly(client)
            }
        }
    }

    private fun handle(client: Socket) {
        var upstream: Socket? = null
        try {
            client.tcpNoDelay = true
            client.soTimeout = HEADER_TIMEOUT_MS
            val fromClient = BufferedInputStream(client.getInputStream(), BUFFER_SIZE)
            val head = readHead(fromClient) ?: return closeQuietly(client)
            val lines = head.split("\r\n")
            val requestLine = lines.first().split(' ')
            if (requestLine.size < 3) return reply(client, "400 Bad Request")
            val method = requestLine[0].uppercase(Locale.ROOT)

            if (method == "CONNECT") {
                val (host, port) = splitHostPort(requestLine[1], 443) ?: return reply(client, "400 Bad Request")
                upstream = connect(host, port) ?: return reply(client, "502 Bad Gateway")
                client.getOutputStream().apply {
                    write("HTTP/1.1 200 Connection established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                    flush()
                }
            } else {
                // Plain http://: the request line carries the full address. Send it on in the usual form and
                // close afterwards, since the browser may reuse a proxy connection for a different site.
                val target = requestLine[1]
                if (!target.startsWith("http://", ignoreCase = true)) return reply(client, "400 Bad Request")
                val afterScheme = target.substring(7)
                val slash = afterScheme.indexOf('/')
                val authority = if (slash >= 0) afterScheme.substring(0, slash) else afterScheme
                val path = if (slash >= 0) afterScheme.substring(slash) else "/"
                val (host, port) = splitHostPort(authority.substringAfterLast('@'), 80)
                    ?: return reply(client, "400 Bad Request")
                upstream = connect(host, port) ?: return reply(client, "502 Bad Gateway")
                val out = StringBuilder()
                out.append(requestLine[0]).append(' ').append(path).append(' ').append(requestLine[2]).append("\r\n")
                for (line in lines.drop(1)) {
                    if (line.isEmpty()) continue
                    val name = line.substringBefore(':').trim().lowercase(Locale.ROOT)
                    if (name == "proxy-connection" || name == "connection" || name == "keep-alive" ||
                        name == "proxy-authorization"
                    ) continue
                    out.append(line).append("\r\n")
                }
                out.append("Connection: close\r\n\r\n")
                upstream.getOutputStream().apply {
                    write(out.toString().toByteArray(Charsets.ISO_8859_1))
                    flush()
                }
            }

            client.soTimeout = 0
            val up = upstream
            val pumpUp = workers.submit { pump(fromClient, up.getOutputStream(), up) }
            pump(up.getInputStream(), client.getOutputStream(), client)
            runCatching { pumpUp.get(60, TimeUnit.SECONDS) }
        } catch (_: Exception) {
            // The page or the site hung up; nothing to report
        } finally {
            closeQuietly(upstream)
            closeQuietly(client)
        }
    }

    /** Copies [input] to [output] until either side ends, then half-closes [outSocket] so the other end sees it. */
    private fun pump(input: InputStream, output: OutputStream, outSocket: Socket) {
        val buf = ByteArray(BUFFER_SIZE)
        try {
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                output.write(buf, 0, n)
                output.flush()
            }
            runCatching { outSocket.shutdownOutput() }
        } catch (_: IOException) {
            // One side closed or the network dropped: closing both ends lets the browser retry
            closeQuietly(outSocket)
        }
    }

    private fun connect(host: String, port: Int): Socket? {
        val addresses = runCatching { DnsOverHttpsResolver.resolveHost(host).toList() }.getOrNull().orEmpty()
        for (address in addresses.take(4)) {
            if (address.isAnyLocalAddress) continue // 0.0.0.0: the DNS blocked this site (ad blocking DNS)
            val socket = Socket()
            try {
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(address, port), CONNECT_TIMEOUT_MS)
                return socket
            } catch (_: IOException) {
                closeQuietly(socket)
            }
        }
        return null
    }

    private fun readHead(input: InputStream): String? {
        val out = ByteArrayOutputStream(1024)
        var matched = 0
        while (out.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            matched = when {
                b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) return out.toString(Charsets.ISO_8859_1.name()).removeSuffix("\r\n\r\n")
        }
        return null
    }

    /** "host:port", "[v6]:port" or a bare host. */
    private fun splitHostPort(authority: String, defaultPort: Int): Pair<String, Int>? {
        if (authority.isBlank()) return null
        if (authority.startsWith('[')) {
            val end = authority.indexOf(']')
            if (end < 0) return null
            val host = authority.substring(1, end)
            val port = authority.substring(end + 1).removePrefix(":").toIntOrNull() ?: defaultPort
            return host to port
        }
        val colon = authority.lastIndexOf(':')
        if (colon < 0) return authority to defaultPort
        val port = authority.substring(colon + 1).toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        return authority.substring(0, colon) to port
    }

    private fun reply(client: Socket, status: String) {
        runCatching {
            client.getOutputStream().apply {
                write("HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                flush()
            }
        }
        closeQuietly(client)
    }

    private fun closeQuietly(c: Closeable?) {
        try {
            c?.close()
        } catch (_: IOException) {
        } catch (_: SocketException) {
        }
    }
}
