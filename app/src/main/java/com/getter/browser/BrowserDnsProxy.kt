package com.getter.browser

import android.annotation.SuppressLint
import android.os.ParcelFileDescriptor
import android.system.Os
import android.util.Log
import android.webkit.HttpAuthHandler
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import android.util.Base64
import com.getter.core.AddressRace
import com.getter.core.DnsOverHttpsResolver
import com.getter.core.DnsProvider
import com.getter.core.NetworkConnectionFactory
import com.getter.core.ProxyType
import com.getter.core.UserPreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Local gateway the browser's WebView is pointed at. It resolves names through the chosen encrypted DNS
 * and, when the user set a proxy (Proxy Tunnel), sends all browser traffic through that proxy too.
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

    private val workers: ExecutorService = ThreadPoolExecutor(
        0, 256, 30L, TimeUnit.SECONDS, SynchronousQueue()
    ) { r -> Thread(r, "browser-dns-${threadIds.incrementAndGet()}").apply { isDaemon = true } }

    @Volatile
    private var server: ServerSocket? = null

    // Every app on the phone can reach 127.0.0.1, so the gateway only serves callers that know this
    // process's key. The realm is random too: a website can't pose as the gateway to be sent the key.
    private const val USER = "getter"
    private val key = randomHex()
    private val realm = "getter-${randomHex()}"
    private val expectedAuthorization =
        "Basic " + Base64.encodeToString("$USER:$key".toByteArray(Charsets.US_ASCII), Base64.NO_WRAP)

    private fun randomHex(): String =
        ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(Locale.ROOT, it) }

    /** Answers the WebView's sign-in request when it comes from this gateway; false for any website's. */
    fun answerAuthRequest(handler: HttpAuthHandler, host: String?, requestRealm: String?): Boolean {
        if (requestRealm != realm || host?.substringBefore(':') != "127.0.0.1") return false
        handler.proceed(USER, key)
        return true
    }

    @Volatile
    private var overrideSet = false

    /** With [beforeFirstPage], the caller waits until it is clear whether the web engine can do this, so no page gets ahead. */
    fun start(beforeFirstPage: Boolean = false) {
        if (!started.compareAndSet(false, true)) return
        if (beforeFirstPage && !canUseProxy()) return
        scope.launch {
            // Loads the web engine, which takes time on the main thread.
            if (!beforeFirstPage && !canUseProxy()) return@launch
            combine(
                UserPreferencesManager.dnsProvider,
                UserPreferencesManager.proxyType,
                UserPreferencesManager.proxyHost
            ) { provider, type, host -> provider != DnsProvider.SYSTEM || (type != ProxyType.DIRECT && host.isNotBlank()) }
                .distinctUntilChanged()
                .collect { needed ->
                    runCatching { apply(needed) }.onFailure { Log.w(TAG, "Couldn't switch the browser's network route", it) }
                }
        }
    }

    private fun canUseProxy(): Boolean = WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE).also {
        if (!it) Log.w(TAG, "This WebView can't use a proxy; the browser keeps the device's DNS")
    }

    // Needed while encrypted DNS or a proxy is on; otherwise the browser connects on its own.
    // Only reached after start() confirmed the WebView supports PROXY_OVERRIDE.
    @SuppressLint("RequiresFeature")
    private suspend fun apply(needed: Boolean) {
        if (!needed) {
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

    /** False while encrypted DNS is chosen but the WebView still asks the network's DNS, or can't do otherwise. */
    fun webViewUsesChosenDns(): Boolean =
        UserPreferencesManager.dnsProvider.value == DnsProvider.SYSTEM || overrideSet

    /** False while the WebView would go around the chosen encrypted DNS or the user's proxy. */
    fun webViewFollowsSettings(): Boolean = overrideSet ||
        (UserPreferencesManager.dnsProvider.value == DnsProvider.SYSTEM &&
            (UserPreferencesManager.proxyType.value == ProxyType.DIRECT || UserPreferencesManager.proxyHost.value.isBlank()))

    /**
     * The local gateway's address for tools that do their own networking (yt-dlp), so they look names
     * up through the chosen encrypted DNS like the browser does. Null while System DNS is chosen or
     * when the gateway can't start. Blocking: call it off the main thread.
     */
    fun encryptedDnsProxyUrl(): String? {
        if (UserPreferencesManager.dnsProvider.value == DnsProvider.SYSTEM) return null
        val port = runCatching { ensureServer() }
            .onFailure { Log.w(TAG, "Couldn't start the local DNS gateway for downloads", it) }
            .getOrNull() ?: return null
        return "http://$USER:$key@127.0.0.1:$port"
    }

    @Synchronized
    private fun ensureServer(): Int {
        server?.takeIf { !it.isClosed }?.let { return it.localPort }
        val socket = ServerSocket(0, 128, InetAddress.getByName("127.0.0.1"))
        server = socket
        Thread({ acceptLoop(socket) }, "browser-dns-accept").apply { isDaemon = true }.start()
        return socket.localPort
    }

    @Synchronized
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
            val authorization = lines.firstOrNull { it.startsWith("Proxy-Authorization:", ignoreCase = true) }
                ?.substringAfter(':')?.trim()
            if (authorization != expectedAuthorization && !comesFromGetter(client)) {
                return reply(client, "407 Proxy Authentication Required", "Proxy-Authenticate: Basic realm=\"$realm\"\r\n")
            }

            if (method == "CONNECT") {
                val (host, port) = splitHostPort(requestLine[1], 443) ?: return reply(client, "400 Bad Request")
                upstream = connect(host, port, plainHttp = false)?.socket ?: return reply(client, "502 Bad Gateway")
                client.getOutputStream().apply {
                    write("HTTP/1.1 200 Connection established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                    flush()
                }
            } else {
                val target = requestLine[1]
                if (!target.startsWith("http://", ignoreCase = true)) return reply(client, "400 Bad Request")
                val afterScheme = target.substring(7)
                val slash = afterScheme.indexOf('/')
                val authority = if (slash >= 0) afterScheme.substring(0, slash) else afterScheme
                val path = if (slash >= 0) afterScheme.substring(slash) else "/"
                val (host, port) = splitHostPort(authority.substringAfterLast('@'), 80)
                    ?: return reply(client, "400 Bad Request")
                val route = connect(host, port, plainHttp = true) ?: return reply(client, "502 Bad Gateway")
                upstream = route.socket
                val out = StringBuilder()
                // An HTTP proxy takes the full address; a direct server or tunnel takes just the path.
                val requestTarget = if (route.viaHttpProxy) target else path
                out.append(requestLine[0]).append(' ').append(requestTarget).append(' ').append(requestLine[2]).append("\r\n")
                route.proxyAuthorization?.let { out.append("Proxy-Authorization: ").append(it).append("\r\n") }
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
        } finally {
            closeQuietly(upstream)
            closeQuietly(client)
        }
    }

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
            closeQuietly(outSocket)
        }
    }

    private class Route(val socket: Socket, val viaHttpProxy: Boolean = false, val proxyAuthorization: String? = null)

    private fun connect(host: String, port: Int, plainHttp: Boolean): Route? {
        val type = UserPreferencesManager.proxyType.value
        val proxyHost = UserPreferencesManager.proxyHost.value.trim()
        if (type == ProxyType.DIRECT || proxyHost.isBlank()) return connectDirect(host, port)?.let { Route(it) }
        val proxyPort = UserPreferencesManager.proxyPort.value.coerceIn(1, 65535)
        return when (type) {
            ProxyType.SOCKS5 -> connectSocks(host, port, proxyHost, proxyPort)?.let { Route(it) }
            else -> connectHttpProxy(host, port, proxyHost, proxyPort, plainHttp)
        }
    }

    private fun proxyAuthorization(): String? {
        val user = UserPreferencesManager.proxyUsername.value.trim()
        if (user.isBlank()) return null
        val raw = "$user:${UserPreferencesManager.proxyPassword.value}".toByteArray(Charsets.UTF_8)
        return "Basic " + Base64.encodeToString(raw, Base64.NO_WRAP)
    }

    // The proxy looks the name up, so it never reaches the device's DNS.
    private fun connectSocks(host: String, port: Int, proxyHost: String, proxyPort: Int): Socket? {
        NetworkConnectionFactory.syncProxyAuthenticator()
        val socket = Socket(Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved(proxyHost, proxyPort)))
        return try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress.createUnresolved(host, port), CONNECT_TIMEOUT_MS)
            socket
        } catch (_: IOException) {
            closeQuietly(socket)
            null
        }
    }

    private fun connectHttpProxy(host: String, port: Int, proxyHost: String, proxyPort: Int, plainHttp: Boolean): Route? {
        val socket = Socket()
        try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(proxyHost, proxyPort), CONNECT_TIMEOUT_MS)
            val auth = proxyAuthorization()
            // Plain HTTP goes to the proxy as a normal request; everything else asks it for a tunnel.
            if (plainHttp) return Route(socket, viaHttpProxy = true, proxyAuthorization = auth)
            val authority = if (':' in host) "[$host]:$port" else "$host:$port"
            val request = buildString {
                append("CONNECT ").append(authority).append(" HTTP/1.1\r\n")
                append("Host: ").append(authority).append("\r\n")
                auth?.let { append("Proxy-Authorization: ").append(it).append("\r\n") }
                append("\r\n")
            }
            socket.getOutputStream().apply {
                write(request.toByteArray(Charsets.ISO_8859_1))
                flush()
            }
            socket.soTimeout = HEADER_TIMEOUT_MS
            val head = readHead(socket.getInputStream()) ?: throw IOException("Proxy closed the tunnel")
            val status = head.substringBefore("\r\n").split(' ').getOrNull(1)?.toIntOrNull()
            if (status !in 200..299) throw IOException("Proxy refused the tunnel ($status)")
            socket.soTimeout = 0
            return Route(socket)
        } catch (_: IOException) {
            closeQuietly(socket)
            return null
        }
    }

    private fun connectDirect(host: String, port: Int): Socket? {
        val addresses = runCatching { DnsOverHttpsResolver.resolveBothKinds(host) }.getOrNull().orEmpty()
        return AddressRace.connect(addresses, port, CONNECT_TIMEOUT_MS)
    }

    /**
     * Whether the other end of [client] is a socket of Getter's own process, like those of the WebView. The WebView
     * can't answer the gateway's question for a password when the request comes from a site's service worker, and
     * the site then didn't open.
     */
    private fun comesFromGetter(client: Socket): Boolean {
        val files = File("/proc/self/fd").list().orEmpty().mapNotNull { it.toIntOrNull() }.sortedDescending()
        return files.any { number ->
            val isSocket = runCatching { Os.readlink("/proc/self/fd/$number").startsWith("socket:") }.getOrDefault(false)
            isSocket && runCatching {
                // Works on a copy, so the WebView's own socket stays as it is.
                ParcelFileDescriptor.fromFd(number).use { copy ->
                    val own = Os.getsockname(copy.fileDescriptor) as? InetSocketAddress
                    val other = Os.getpeername(copy.fileDescriptor) as? InetSocketAddress
                    own != null && other != null && own.address.isLoopbackAddress && other.address.isLoopbackAddress &&
                        own.port == client.port && other.port == client.localPort
                }
            }.getOrDefault(false)
        }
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

    private fun reply(client: Socket, status: String, headers: String = "") {
        runCatching {
            client.getOutputStream().apply {
                write("HTTP/1.1 $status\r\n${headers}Content-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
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
