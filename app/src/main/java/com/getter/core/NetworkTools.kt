package com.getter.core

import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.min

class TokenBucketLimiter(initialKbps: Int = 0) {
    private val lock = Any()

    @Volatile
    private var rateBytesPerSec: Long = if (initialKbps > 0) initialKbps.toLong() * 1024L else 0L

    @Volatile
    private var epoch: Long = 0L

    private var nextFreeNanos: Long = System.nanoTime()

    /**
     * @param keepPacing when only retuning one limit to another (the fair-share allocator does this several
     * times a second), keep the current pacing instead of forgiving queued debt: a reset on every retune would
     * let each retune start with a free burst and the limit would leak.
     */
    fun setRateKbps(kbps: Int, keepPacing: Boolean = false) {
        val newRate = if (kbps > 0) kbps.toLong() * 1024L else 0L
        synchronized(lock) {
            if (newRate == rateBytesPerSec) return
            val wasLimited = rateBytesPerSec > 0L
            rateBytesPerSec = newRate
            if (keepPacing && wasLimited && newRate > 0L) return
            epoch++
            nextFreeNanos = System.nanoTime()
        }
    }

    fun getRateKbps(): Int = (rateBytesPerSec / 1024L).toInt()

    private fun tryReserveWaitNanos(bytes: Int): Triple<Boolean, Long, Long> {
        // Returns (reserved, delayMs, capturedEpoch). If queued > maxLeadNanos ahead,
        // callers sleep briefly and retry rather than discarding token debt.
        synchronized(lock) {
            val r = rateBytesPerSec
            if (r <= 0L || bytes <= 0) {
                return Triple(true, 0L, epoch)
            }
            val now = System.nanoTime()
            val maxBurstNanos = 80_000_000L
            val maxLeadNanos = 450_000_000L
            val floor = now - maxBurstNanos
            if (nextFreeNanos < floor) {
                nextFreeNanos = floor
            }
            val ahead = nextFreeNanos - now
            if (ahead > maxLeadNanos) {
                val backoffMs = ((ahead - maxLeadNanos) / 1_000_000L).coerceIn(10L, 45L)
                return Triple(false, backoffMs, epoch)
            }
            val costNanos = ((bytes.toDouble() / r.toDouble()) * 1_000_000_000.0)
                .toLong()
                .coerceAtLeast(1L)
            val scheduledTime = nextFreeNanos + costNanos
            nextFreeNanos = scheduledTime
            val waitMs = ((scheduledTime - now) / 1_000_000L).coerceAtLeast(0L)
            return Triple(true, waitMs, epoch)
        }
    }

    suspend fun consume(bytes: Int) {
        if (bytes <= 0 || rateBytesPerSec <= 0L) return
        var remaining = bytes
        while (remaining > 0 && rateBytesPerSec > 0L) {
            val sliceCap = maxOf(4096, (rateBytesPerSec / 8L).coerceAtMost(65_536L).toInt())
            val stepBytes = min(remaining, sliceCap)
            while (rateBytesPerSec > 0L) {
                val (reserved, waitMs, capturedEpoch) = tryReserveWaitNanos(stepBytes)
                var sleepLeft = waitMs
                while (sleepLeft > 0L && rateBytesPerSec > 0L && epoch == capturedEpoch) {
                    val step = min(35L, sleepLeft)
                    delay(step)
                    sleepLeft -= step
                }
                if (reserved || epoch != capturedEpoch) {
                    break
                }
            }
            remaining -= stepBytes
        }
    }

    companion object {
        suspend fun consumePair(
            bytes: Int,
            primary: TokenBucketLimiter,
            secondary: TokenBucketLimiter?
        ) {
            if (bytes <= 0) return
            val primaryActive = primary.rateBytesPerSec > 0L
            val secondaryActive = secondary != null && secondary.rateBytesPerSec > 0L
            if (!primaryActive && !secondaryActive) return
            if (!secondaryActive) {
                primary.consume(bytes)
                return
            }
            if (!primaryActive) {
                secondary!!.consume(bytes)
                return
            }
            val minRate = min(primary.rateBytesPerSec, secondary!!.rateBytesPerSec)
            var remaining = bytes
            while (remaining > 0) {
                val sliceCap = maxOf(4096, (minRate / 8L).coerceAtMost(65_536L).toInt())
                val stepBytes = min(remaining, sliceCap)
                var pReserved = false
                var sReserved = false
                while (!pReserved || !sReserved) {
                    val pRes = if (!pReserved && primary.rateBytesPerSec > 0L) {
                        primary.tryReserveWaitNanos(stepBytes)
                    } else {
                        Triple(true, 0L, primary.epoch)
                    }
                    if (pRes.first) pReserved = true

                    val sRes = if (!sReserved && secondary.rateBytesPerSec > 0L) {
                        secondary.tryReserveWaitNanos(stepBytes)
                    } else {
                        Triple(true, 0L, secondary.epoch)
                    }
                    if (sRes.first) sReserved = true

                    val waitMs = maxOf(pRes.second, sRes.second)
                    if (waitMs > 0L) {
                        var left = waitMs
                        val pEp = pRes.third
                        val sEp = sRes.third
                        while (left > 0L && primary.epoch == pEp && secondary.epoch == sEp) {
                            val chunkSleep = min(35L, left)
                            delay(chunkSleep)
                            left -= chunkSleep
                        }
                    } else if (!pReserved || !sReserved) {
                        delay(10L)
                    }
                }
                remaining -= stepBytes
            }
        }
    }
}

object DnsOverHttpsResolver {
    private data class CachedEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long
    )

    private val cache = ConcurrentHashMap<String, CachedEntry>()
    private val inFlightLocks = ConcurrentHashMap<String, Any>()
    private val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private const val DOH_CACHE_TTL_MS = 300_000L

    fun clearCache() {
        cache.clear()
        inFlightLocks.clear()
    }

    fun resolveHost(host: String): Array<InetAddress> {
        val provider = UserPreferencesManager.dnsProvider.value
        if (provider == DnsProvider.SYSTEM || host.isBlank() || ipv4Regex.matches(host) || host.contains(':')) {
            return InetAddress.getAllByName(host)
        }

        val cacheKey = "${provider.name}:$host"
        val now = System.currentTimeMillis()
        val staleEntry = cache[cacheKey]
        if (staleEntry != null && staleEntry.expiresAtMs > now && staleEntry.addresses.isNotEmpty()) {
            return staleEntry.addresses.toTypedArray()
        }

        val hostLock = inFlightLocks.computeIfAbsent(cacheKey) { Any() }
        try {
            synchronized(hostLock) {
                val checkNow = System.currentTimeMillis()
                cache[cacheKey]?.let { fresh ->
                    if (fresh.expiresAtMs > checkNow && fresh.addresses.isNotEmpty()) {
                        return fresh.addresses.toTypedArray()
                    }
                }

                val resolved = runCatching { queryDohAddresses(host, provider) }.getOrNull()
                if (!resolved.isNullOrEmpty()) {
                    if (cache.size > 256) {
                        cache.clear()
                    }
                    cache[cacheKey] = CachedEntry(resolved, System.currentTimeMillis() + DOH_CACHE_TTL_MS)
                    return resolved.toTypedArray()
                }

                // Use stale cached IP if transient DoH error occurred before falling back to system DNS
                if (staleEntry != null && staleEntry.addresses.isNotEmpty()) {
                    return staleEntry.addresses.toTypedArray()
                }
            }
        } finally {
            inFlightLocks.remove(cacheKey, hostLock)
        }

        return InetAddress.getAllByName(host)
    }

    /** Looks [host] up through [provider]'s DNS-over-HTTPS service, whatever DNS the app is set to use. */
    fun resolveVia(host: String, provider: DnsProvider): List<InetAddress> =
        runCatching { queryDohAddresses(host, provider) }.getOrDefault(emptyList())

    private fun queryDohAddresses(host: String, provider: DnsProvider): List<InetAddress> {
        val primary = queryDohRecord(host, provider, qType = 1) // A (IPv4)
        if (primary.isNotEmpty()) return primary
        return queryDohRecord(host, provider, qType = 28) // AAAA (IPv6 fallback)
    }

    private fun queryDohRecord(host: String, provider: DnsProvider, qType: Int): List<InetAddress> {
        val endpoint = provider.bootstrapIp?.let { "https://$it/dns-query" } ?: provider.dohEndpoint ?: return emptyList()
        val queryBytes = buildDnsQueryPacket(host, qType)

        val primaryResult = executeWireQuery(endpoint, queryBytes)
        if (primaryResult.isNotEmpty()) return primaryResult

        val fallbackUrl = provider.dohEndpoint ?: return emptyList()
        if (fallbackUrl != endpoint) {
            return executeWireQuery(fallbackUrl, queryBytes)
        }
        return emptyList()
    }

    private fun executeWireQuery(endpointUrl: String, wirePayload: ByteArray): List<InetAddress> {
        var conn: HttpURLConnection? = null
        return try {
            val proxy = NetworkConnectionFactory.buildConfiguredProxy()
            conn = (if (proxy != Proxy.NO_PROXY) {
                NetworkConnectionFactory.syncProxyAuthenticator()
                URL(endpointUrl).openConnection(proxy)
            } else {
                URL(endpointUrl).openConnection()
            } as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5_000
                readTimeout = 5_000
                doOutput = true
                setRequestProperty("Content-Type", "application/dns-message")
                setRequestProperty("Accept", "application/dns-message")
            }
            DataOutputStream(conn.outputStream).use { out ->
                out.write(wirePayload)
                out.flush()
            }
            if (conn.responseCode !in 200..299) return emptyList()
            val responseBytes = conn.inputStream.use { it.readBytes() }
            parseDnsResponse(responseBytes)
        } finally {
            conn?.disconnect()
        }
    }

    private fun buildDnsQueryPacket(host: String, qType: Int): ByteArray {
        val out = ByteArrayOutputStream()
        // Header: ID=0x1234, Flags=0x0100 (RD=1), QDCOUNT=1, AN=0, NS=0, AR=0
        out.write(0x12)
        out.write(0x34)
        out.write(0x01)
        out.write(0x00)
        out.write(0x00)
        out.write(0x01)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)

        for (label in host.trimEnd('.').split('.')) {
            val bytes = label.toByteArray(StandardCharsets.US_ASCII)
            if (bytes.isEmpty() || bytes.size > 63) continue
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0x00) // Root terminator
        // QTYPE = A (1) or AAAA (28), QCLASS = IN (1)
        out.write((qType ushr 8) and 0xFF)
        out.write(qType and 0xFF)
        out.write(0x00)
        out.write(0x01)
        return out.toByteArray()
    }

    private fun parseDnsResponse(packet: ByteArray): List<InetAddress> {
        if (packet.size < 12) return emptyList()
        if (packet[0].toInt() != 0x12 || packet[1].toInt() != 0x34) return emptyList()
        val rcode = packet[3].toInt() and 0x0F
        if (rcode != 0) return emptyList()
        val qdCount = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
        val anCount = ((packet[6].toInt() and 0xFF) shl 8) or (packet[7].toInt() and 0xFF)
        if (anCount <= 0) return emptyList()

        var offset = 12
        // Skip Questions
        repeat(qdCount) {
            offset = skipDnsName(packet, offset)
            if (offset < 0 || offset + 4 > packet.size) return emptyList()
            offset += 4
        }

        val addresses = mutableListOf<InetAddress>()
        repeat(anCount) {
            offset = skipDnsName(packet, offset)
            if (offset < 0 || offset + 10 > packet.size) return addresses
            val type = ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
            val rdLength = ((packet[offset + 8].toInt() and 0xFF) shl 8) or (packet[offset + 9].toInt() and 0xFF)
            offset += 10
            if (offset + rdLength > packet.size) return addresses
            if ((type == 1 && rdLength == 4) || (type == 28 && rdLength == 16)) {
                val rawIp = packet.copyOfRange(offset, offset + rdLength)
                runCatching { InetAddress.getByAddress(rawIp) }.getOrNull()?.let { addresses.add(it) }
            }
            offset += rdLength
        }
        return addresses
    }

    private fun skipDnsName(packet: ByteArray, startOffset: Int): Int {
        var idx = startOffset
        var safety = 0
        while (idx < packet.size && safety++ < 64) {
            val len = packet[idx].toInt() and 0xFF
            if (len == 0) return idx + 1
            if ((len and 0xC0) == 0xC0) {
                return if (idx + 2 <= packet.size) idx + 2 else -1
            }
            idx += 1 + len
        }
        return -1
    }
}

/**
 * Gets around DNS that blocks a host. Some ISPs answer for banned services (TikTok's CDN in India, for
 * example, which sites use to host video segments disguised as images) with the address of a block server
 * that never answers, so every connection hangs until it times out. For such a host the real address comes
 * from DNS-over-HTTPS and the request goes straight to it; TLS still uses the real host name (SNI and the
 * certificate check) and the Host header is unchanged, so the server sees a normal request.
 *
 * A host is rescued when the device's DNS answers with a known block address or a private/loopback one, or
 * when connecting to it fails and DNS-over-HTTPS knows different addresses. Only direct connections (no
 * proxy) are rescued; a proxy resolves names itself.
 */
object DnsRescue {
    private const val RESCUE_TTL_MS = 30L * 60_000L
    private const val CHECK_TTL_MS = 10L * 60_000L

    /** Addresses ISPs use for "this site is blocked" (they accept no HTTPS connections). */
    private val knownBlockAddresses = setOf("49.44.79.236")

    private data class Rescue(
        val address: InetAddress,
        val expiresAtMs: Long,
        val socketFactory: SSLSocketFactory,
        val verifier: HostnameVerifier
    )

    private val rescued = ConcurrentHashMap<String, Rescue>()
    /** host -> time until which its system DNS answer counts as fine */
    private val checkedOk = ConcurrentHashMap<String, Long>()
    private val connectionUrls = java.util.WeakHashMap<HttpURLConnection, String>()

    private fun isIpLiteral(host: String) = host.contains(':') || host.all { it.isDigit() || it == '.' }

    private fun isLocalName(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT).trimEnd('.')
        return h == "localhost" || '.' !in h || h.endsWith(".local") || h.endsWith(".lan") ||
            h.endsWith(".home") || h.endsWith(".internal") || h.endsWith(".localhost") || h.endsWith(".test")
    }

    private fun isBlockAnswer(a: InetAddress): Boolean =
        a.hostAddress in knownBlockAddresses || a.isLoopbackAddress || a.isAnyLocalAddress ||
            a.isSiteLocalAddress || a.isLinkLocalAddress

    /** The address to use instead of the device's DNS answer for [host], or null to connect normally. */
    fun addressFor(host: String): InetAddress? {
        if (host.isBlank() || isIpLiteral(host) || isLocalName(host)) return null
        val key = host.lowercase(Locale.ROOT)
        val now = System.currentTimeMillis()
        rescued[key]?.let { if (it.expiresAtMs > now) return it.address else rescued.remove(key, it) }
        if ((checkedOk[key] ?: 0L) > now) return null
        val system = runCatching { InetAddress.getAllByName(host).toList() }.getOrNull()
        if (!system.isNullOrEmpty() && system.none(::isBlockAnswer)) {
            if (checkedOk.size > 1024) checkedOk.clear()
            checkedOk[key] = now + CHECK_TTL_MS
            return null
        }
        // Blocked (block page) or unresolvable: ask DNS-over-HTTPS
        return rescue(host, system.orEmpty())
    }

    /**
     * Called after connecting to [host] failed. Returns true when DNS-over-HTTPS knows other addresses for
     * it, so the caller should try again (the next connection to [host] then uses them).
     */
    fun rescueAfterConnectFailure(host: String, error: Throwable): Boolean {
        if (host.isBlank() || isIpLiteral(host) || isLocalName(host)) return false
        val connectFailure = error is java.net.UnknownHostException ||
            error is java.net.ConnectException ||
            error is java.net.NoRouteToHostException ||
            (error is java.net.SocketTimeoutException && error.message?.contains("connect", ignoreCase = true) == true)
        if (!connectFailure) return false
        val key = host.lowercase(Locale.ROOT)
        if (rescued[key]?.let { it.expiresAtMs > System.currentTimeMillis() } == true) return false
        val system = runCatching { InetAddress.getAllByName(host).toList() }.getOrDefault(emptyList())
        return rescue(host, system) != null
    }

    private fun rescue(host: String, systemAnswer: List<InetAddress>): InetAddress? {
        val key = host.lowercase(Locale.ROOT)
        val userProvider = UserPreferencesManager.dnsProvider.value
        val providers = buildList {
            if (userProvider != DnsProvider.SYSTEM) add(userProvider)
            add(DnsProvider.CLOUDFLARE)
            add(DnsProvider.GOOGLE)
        }.distinct()
        for (provider in providers) {
            val found = DnsOverHttpsResolver.resolveVia(host, provider).filterNot(::isBlockAnswer)
            if (found.isEmpty()) continue
            // The same addresses the device already has: DNS isn't the problem
            if (systemAnswer.isNotEmpty() && found.all { it in systemAnswer }) return null
            val address = found.firstOrNull { it is java.net.Inet4Address } ?: found.first()
            val base = HttpsURLConnection.getDefaultSSLSocketFactory()
            val defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
            if (rescued.size > 256) rescued.clear()
            rescued[key] = Rescue(
                address = address,
                expiresAtMs = System.currentTimeMillis() + RESCUE_TTL_MS,
                socketFactory = SniSocketFactory(host, base),
                verifier = HostnameVerifier { _, session -> defaultVerifier.verify(host, session) }
            )
            checkedOk.remove(key)
            return address
        }
        return null
    }

    /**
     * Opens [url] at [address] instead of wherever DNS points its host. The caller sets up the rest of the
     * request as usual.
     */
    fun openDirect(url: URL, address: InetAddress): HttpURLConnection {
        val host = url.host
        val rescue = rescued[host.lowercase(Locale.ROOT)]
        val ipHost = address.hostAddress.orEmpty().let { if (':' in it) "[${it.substringBefore('%')}]" else it }
        val target = URL(url.protocol, ipHost, url.port, url.file)
        val conn = target.openConnection(Proxy.NO_PROXY) as HttpURLConnection
        val hostHeader = if (url.port > 0 && url.port != url.defaultPort) "$host:${url.port}" else host
        conn.setRequestProperty("Host", hostHeader)
        if (conn is HttpsURLConnection && rescue != null) {
            conn.sslSocketFactory = rescue.socketFactory
            conn.hostnameVerifier = rescue.verifier
        }
        synchronized(connectionUrls) { connectionUrls[conn] = url.toString() }
        return conn
    }

    /** The URL [conn] was opened for (its own URL holds the IP address when it was rescued). */
    fun originalUrl(conn: HttpURLConnection): String? = synchronized(connectionUrls) { connectionUrls[conn] }

    /**
     * TLS to a host reached by IP: the real host name goes in SNI, and the handshake runs right away so later
     * calls that would set the IP as the SNI name have no effect.
     */
    private class SniSocketFactory(
        private val realHost: String,
        private val delegate: SSLSocketFactory
    ) : SSLSocketFactory() {
        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites
        override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket {
            val socket = delegate.createSocket(s, realHost, port, autoClose)
            (socket as? SSLSocket)?.startHandshake()
            return socket
        }
        override fun createSocket(host: String?, port: Int): Socket = delegate.createSocket(host, port)
        override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
            delegate.createSocket(host, port, localHost, localPort)
        override fun createSocket(host: InetAddress?, port: Int): Socket = delegate.createSocket(host, port)
        override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
            delegate.createSocket(address, port, localAddress, localPort)
    }
}

private class DohSSLSocketFactory(
    private val delegate: SSLSocketFactory
) : SSLSocketFactory() {

    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

    override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket {
        if (!host.isNullOrBlank() && UserPreferencesManager.dnsProvider.value != DnsProvider.SYSTEM) {
            val resolved = runCatching { DnsOverHttpsResolver.resolveHost(host) }.getOrNull()
            if (!resolved.isNullOrEmpty()) {
                val existingIp = s?.inetAddress
                if (existingIp == null || resolved.none { it == existingIp }) {
                    val raw = Socket()
                    return try {
                        runCatching {
                            raw.tcpNoDelay = true
                            raw.receiveBufferSize = 256 * 1024
                        }
                        raw.connect(InetSocketAddress(resolved.first(), port), 15_000)
                        if (autoClose) runCatching { s?.close() }
                        delegate.createSocket(raw, host, port, true)
                    } catch (t: Throwable) {
                        runCatching { raw.close() }
                        delegate.createSocket(s, host, port, autoClose)
                    }
                }
            }
        }
        return delegate.createSocket(s, host, port, autoClose)
    }

    override fun createSocket(host: String?, port: Int): Socket {
        if (host.isNullOrBlank()) return delegate.createSocket(host, port)
        val ip = DnsOverHttpsResolver.resolveHost(host).firstOrNull()
            ?: return delegate.createSocket(host, port)
        val raw = Socket()
        return try {
            runCatching {
                raw.tcpNoDelay = true
                raw.receiveBufferSize = 256 * 1024
            }
            raw.connect(InetSocketAddress(ip, port), 15_000)
            delegate.createSocket(raw, host, port, true)
        } catch (t: Throwable) {
            runCatching { raw.close() }
            throw t
        }
    }

    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket {
        if (host.isNullOrBlank()) return delegate.createSocket(host, port, localHost, localPort)
        val ip = DnsOverHttpsResolver.resolveHost(host).firstOrNull()
            ?: return delegate.createSocket(host, port, localHost, localPort)
        val raw = Socket()
        return try {
            runCatching {
                raw.tcpNoDelay = true
                raw.receiveBufferSize = 256 * 1024
            }
            if (localHost != null) {
                raw.bind(InetSocketAddress(localHost, localPort))
            }
            raw.connect(InetSocketAddress(ip, port), 15_000)
            delegate.createSocket(raw, host, port, true)
        } catch (t: Throwable) {
            runCatching { raw.close() }
            throw t
        }
    }

    override fun createSocket(host: InetAddress?, port: Int): Socket {
        return delegate.createSocket(host, port)
    }

    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket {
        return delegate.createSocket(address, port, localAddress, localPort)
    }
}

object NetworkConnectionFactory {

    init {
        // Expand Android's default 5-connection HTTP keep-alive pool so multi-threaded
        // segment downloads and parallel HLS workers reuse warm TCP/TLS sockets.
        runCatching {
            System.setProperty("http.keepAlive", "true")
            System.setProperty("http.maxConnections", "32")
        }
    }

    private val authLock = Any()

    @Volatile
    private var lastAuthSignature: String? = null

    private val dohSocketFactory: SSLSocketFactory by lazy {
        DohSSLSocketFactory(HttpsURLConnection.getDefaultSSLSocketFactory())
    }

    private val disconnectScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeTaskConnections = ConcurrentHashMap<String, MutableSet<HttpURLConnection>>()

    fun registerTaskConnection(taskId: String?, connection: HttpURLConnection?) {
        val id = taskId?.trim()?.takeIf { it.isNotBlank() } ?: return
        if (connection == null) return
        activeTaskConnections.computeIfAbsent(id) {
            java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(java.util.IdentityHashMap()))
        }.add(connection)
    }

    fun unregisterTaskConnection(taskId: String?, connection: HttpURLConnection?) {
        val id = taskId?.trim()?.takeIf { it.isNotBlank() } ?: return
        if (connection == null) return
        val set = activeTaskConnections[id] ?: return
        set.remove(connection)
        if (set.isEmpty()) {
            activeTaskConnections.remove(id, set)
        }
    }

    fun cancelTaskConnections(taskId: String?) {
        val id = taskId?.trim()?.takeIf { it.isNotBlank() } ?: return
        val conns = activeTaskConnections.remove(id) ?: return
        val snapshot = synchronized(conns) { conns.toList() }
        if (snapshot.isEmpty()) return
        disconnectScope.launch {
            snapshot.forEach { conn ->
                runCatching { conn.disconnect() }
            }
        }
    }

    /** Where [connection] ended up, with the real host name (also for connections [DnsRescue] opened by IP). */
    fun finalUrlOf(connection: HttpURLConnection): String? =
        DnsRescue.originalUrl(connection) ?: connection.url?.toString()

    fun parseRetryAfterMs(connection: HttpURLConnection, defaultMs: Long = 2_000L): Long {
        val raw = connection.getHeaderField("Retry-After")?.trim()
        if (raw.isNullOrBlank()) return defaultMs
        val seconds = raw.toLongOrNull()
        if (seconds != null && seconds >= 0L) {
            return (seconds * 1000L).coerceIn(500L, 30_000L)
        }
        // RFC 9110 also allows an HTTP-date ("Wed, 21 Oct 2026 07:28:00 GMT")
        val atMs = runCatching {
            java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).parse(raw)?.time
        }.getOrNull()
        if (atMs != null) {
            return (atMs - System.currentTimeMillis()).coerceIn(500L, 30_000L)
        }
        return defaultMs
    }

    /** How [openFollowingRedirects] may use the per-link cache of where a redirect chain ends. */
    enum class RedirectCache {
        /** Always walk the redirect chain (default). */
        OFF,
        /** Walk the chain and remember where it ended (probes). */
        REFRESH,
        /** Start at the remembered end of the chain when it is fresh; fall back to the full chain if it fails. */
        USE
    }

    private data class ResolvedTarget(val url: String, val resolvedAtMs: Long)

    // Signed CDN targets (S3/GitHub/Drive/mirrors) typically live 5+ minutes; stay well inside that.
    private const val RESOLVED_TARGET_TTL_MS = 4L * 60_000L
    private const val RESOLVED_TARGET_MAX_ENTRIES = 256
    private val resolvedTargets = ConcurrentHashMap<String, ResolvedTarget>()

    private fun resolvedTargetKey(rawUrl: String, cookies: String?): String =
        rawUrl + "\u0000" + (cookies?.hashCode() ?: 0)

    fun syncProxyAuthenticator() {
        val type = UserPreferencesManager.proxyType.value
        val host = UserPreferencesManager.proxyHost.value.trim()
        val user = UserPreferencesManager.proxyUsername.value.trim()
        val pass = UserPreferencesManager.proxyPassword.value
        val enabled = type != ProxyType.DIRECT && host.isNotBlank() && user.isNotBlank()
        val nextSignature = if (enabled) "${type.name}|$host|$user|$pass" else "NONE"
        if (nextSignature == lastAuthSignature) return

        synchronized(authLock) {
            if (nextSignature == lastAuthSignature) return
            if (enabled) {
                Authenticator.setDefault(object : Authenticator() {
                    override fun getPasswordAuthentication(): PasswordAuthentication? {
                        if (requestorType == RequestorType.PROXY) {
                            return PasswordAuthentication(user, pass.toCharArray())
                        }
                        return null
                    }
                })
            } else {
                Authenticator.setDefault(null)
            }
            lastAuthSignature = nextSignature
        }
    }

    fun buildConfiguredProxy(): Proxy {
        val type = UserPreferencesManager.proxyType.value
        val host = UserPreferencesManager.proxyHost.value.trim()
        val port = UserPreferencesManager.proxyPort.value.coerceIn(1, 65535)
        if (type == ProxyType.DIRECT || host.isBlank()) {
            return Proxy.NO_PROXY
        }
        val javaProxyType = when (type) {
            ProxyType.HTTP -> Proxy.Type.HTTP
            ProxyType.SOCKS5 -> Proxy.Type.SOCKS
            ProxyType.DIRECT -> Proxy.Type.DIRECT
        }
        return Proxy(javaProxyType, InetSocketAddress.createUnresolved(host, port))
    }

    fun openConnection(rawUrl: String): HttpURLConnection {
        syncProxyAuthenticator()
        val proxy = buildConfiguredProxy()
        val urlObj = URL(rawUrl)
        if (proxy == Proxy.NO_PROXY && (urlObj.protocol == "https" || urlObj.protocol == "http")) {
            DnsRescue.addressFor(urlObj.host)?.let { address ->
                return DnsRescue.openDirect(urlObj, address)
            }
        }
        val conn = if (proxy != Proxy.NO_PROXY) {
            urlObj.openConnection(proxy) as HttpURLConnection
        } else {
            urlObj.openConnection() as HttpURLConnection
        }

        if (conn is HttpsURLConnection &&
            proxy == Proxy.NO_PROXY &&
            UserPreferencesManager.dnsProvider.value != DnsProvider.SYSTEM
        ) {
            conn.sslSocketFactory = dohSocketFactory
        }

        // Never attach Proxy-Authorization directly on HTTPS connections (it could leak on direct tunnels);
        // Authenticator handles HTTP 407 proxy challenges securely. Only pre-attach for plain HTTP proxy hops.
        if (conn !is HttpsURLConnection &&
            proxy != Proxy.NO_PROXY &&
            UserPreferencesManager.proxyType.value == ProxyType.HTTP
        ) {
            val user = UserPreferencesManager.proxyUsername.value.trim()
            val pass = UserPreferencesManager.proxyPassword.value
            if (user.isNotBlank()) {
                val creds = Base64.encodeToString("$user:$pass".toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
                conn.setRequestProperty("Proxy-Authorization", "Basic $creds")
            }
        }
        return conn
    }

    private fun isSameRegistrableDomain(hostA: String, hostB: String): Boolean {
        val a = hostA.lowercase(Locale.ROOT).trimEnd('.')
        val b = hostB.lowercase(Locale.ROOT).trimEnd('.')
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b || a.endsWith(".$b") || b.endsWith(".$a")) return true
        val partsA = a.split('.')
        val partsB = b.split('.')
        if (partsA.size < 2 || partsB.size < 2) return false
        val rootA = "${partsA[partsA.size - 2]}.${partsA[partsA.size - 1]}"
        val rootB = "${partsB[partsB.size - 2]}.${partsB[partsB.size - 1]}"
        return rootA == rootB && rootA !in setOf("co.uk", "com.au", "co.jp", "org.uk", "com.br")
    }

    /**
     * Opens [rawUrl] and follows up to [maxRedirects] redirects by hand. The returned connection has its
     * response code available.
     *
     * With [RedirectCache.USE], requests for the same link (every part, slice and reconnect of a download)
     * start at the remembered end of the redirect chain instead of re-walking it each time, which saves one or
     * more round trips plus TLS handshakes per request. A remembered target that no longer answers 2xx (expired
     * signature, mirror gone) is forgotten and the full chain from [rawUrl] is walked again, so callers see
     * exactly the same results as without the cache.
     */
    fun openFollowingRedirects(
        rawUrl: String,
        method: String,
        rangeHeader: String?,
        cookies: String?,
        userAgent: String?,
        refererUrl: String?,
        readTimeoutMs: Int,
        maxRedirects: Int = 6,
        extraHeaders: Map<String, String> = emptyMap(),
        redirectCache: RedirectCache = RedirectCache.OFF
    ): HttpURLConnection {
        val cacheKey = resolvedTargetKey(rawUrl, cookies)
        if (redirectCache == RedirectCache.USE) {
            val cached = resolvedTargets[cacheKey]
                ?.takeIf { System.currentTimeMillis() - it.resolvedAtMs <= RESOLVED_TARGET_TTL_MS }
            if (cached != null) {
                val viaCache = runCatching {
                    walkRedirects(
                        originUrl = rawUrl, startUrl = cached.url, method = method, rangeHeader = rangeHeader,
                        cookies = cookies, userAgent = userAgent, refererUrl = refererUrl,
                        readTimeoutMs = readTimeoutMs, maxRedirects = maxRedirects, extraHeaders = extraHeaders
                    )
                }.getOrNull()
                if (viaCache != null) {
                    val code = runCatching { viaCache.responseCode }.getOrDefault(-1)
                    val acceptable = if (rangeHeader.isNullOrBlank()) code in 200..299 else code == HttpURLConnection.HTTP_PARTIAL
                    if (acceptable) return viaCache
                    runCatching { viaCache.disconnect() }
                }
                resolvedTargets.remove(cacheKey, cached)
            }
        }

        val conn = walkRedirects(
            originUrl = rawUrl, startUrl = rawUrl, method = method, rangeHeader = rangeHeader,
            cookies = cookies, userAgent = userAgent, refererUrl = refererUrl,
            readTimeoutMs = readTimeoutMs, maxRedirects = maxRedirects, extraHeaders = extraHeaders
        )
        if (redirectCache != RedirectCache.OFF) {
            val finalUrl = finalUrlOf(conn).orEmpty()
            val code = runCatching { conn.responseCode }.getOrDefault(-1)
            if (code in 200..299 && finalUrl.isNotBlank() && finalUrl != rawUrl) {
                if (resolvedTargets.size >= RESOLVED_TARGET_MAX_ENTRIES) resolvedTargets.clear()
                resolvedTargets[cacheKey] = ResolvedTarget(finalUrl, System.currentTimeMillis())
            } else if (finalUrl == rawUrl) {
                resolvedTargets.remove(cacheKey)
            }
        }
        return conn
    }

    private fun walkRedirects(
        originUrl: String,
        startUrl: String,
        method: String,
        rangeHeader: String?,
        cookies: String?,
        userAgent: String?,
        refererUrl: String?,
        readTimeoutMs: Int,
        maxRedirects: Int,
        extraHeaders: Map<String, String>
    ): HttpURLConnection {
        var currentUrl = startUrl
        var redirects = 0
        var rescueTriedFor: String? = null
        val parsedOrigin = runCatching { URL(originUrl) }.getOrNull()
        val initialHost = parsedOrigin?.host.orEmpty()
        val originIsHttps = parsedOrigin?.protocol.equals("https", ignoreCase = true)
        while (true) {
            val parsedCurrent = runCatching { URL(currentUrl) }.getOrNull()
            val currentHost = parsedCurrent?.host.orEmpty()
            // Credentials never follow a redirect to another site, nor an HTTPS -> plain HTTP downgrade
            val downgradedToHttp = originIsHttps && parsedCurrent?.protocol.equals("http", ignoreCase = true)
            val keepCookies = !downgradedToHttp &&
                (initialHost.isEmpty() || currentHost.isEmpty() || isSameRegistrableDomain(initialHost, currentHost))
            val conn = openConnection(currentUrl).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = readTimeoutMs
                instanceFollowRedirects = false
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Connection", "keep-alive")
                if (!rangeHeader.isNullOrBlank()) {
                    setRequestProperty("Range", rangeHeader)
                }
                if (keepCookies) {
                    cookies?.takeIf { it.isNotBlank() }?.let { setRequestProperty("Cookie", it) }
                }
                val effectiveUa = userAgent?.takeIf { it.isNotBlank() }
                    ?: "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                setRequestProperty("User-Agent", effectiveUa)
                refererUrl?.takeIf { it.isNotBlank() }?.let { ref ->
                    setRequestProperty("Referer", ref)
                    runCatching {
                        val parsedRef = URL(ref)
                        val refPort = if (parsedRef.port > 0 && parsedRef.port != parsedRef.defaultPort) ":${parsedRef.port}" else ""
                        if (parsedRef.protocol.equals("http", true) || parsedRef.protocol.equals("https", true)) {
                            setRequestProperty("Origin", "${parsedRef.protocol}://${parsedRef.host}$refPort")
                        }
                    }
                }
                extraHeaders.forEach { (k, v) ->
                    val lower = k.lowercase(Locale.ROOT)
                    val blockedHeader = lower in setOf("host", "content-length", "connection", "accept-encoding") ||
                        (!keepCookies && (lower == "cookie" || lower == "authorization"))
                    if (!blockedHeader && k.isNotBlank() && v.isNotBlank()) {
                        setRequestProperty(k, v)
                    }
                }
            }
            val code = try {
                conn.connect()
                conn.responseCode
            } catch (t: Throwable) {
                runCatching { conn.disconnect() }
                // DNS pointed at a server that doesn't answer (an ISP block): retry this hop at the real address
                if (currentHost.isNotEmpty() && rescueTriedFor != currentHost &&
                    buildConfiguredProxy() == Proxy.NO_PROXY && DnsRescue.originalUrl(conn) == null
                ) {
                    rescueTriedFor = currentHost
                    if (DnsRescue.rescueAfterConnectFailure(currentHost, t)) continue
                }
                throw t
            }
            val isRedirect = code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            if (isRedirect) {
                val location = conn.getHeaderField("Location")
                runCatching { conn.disconnect() }
                if (redirects >= maxRedirects) {
                    throw IOException("Too many redirects ($maxRedirects)")
                }
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect with empty Location header")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                redirects++
            } else {
                return conn
            }
        }
    }
}

data class DebridUnrestrictResult(
    val directUrl: String,
    val fileName: String?,
    val fileSize: Long,
    val providerName: String
)

object DebridClient {
    private val SUPPORTED_HOSTS = setOf(
        "rapidgator.net", "rg.to",
        "1fichier.com",
        "mega.nz", "mega.co.nz",
        "turbobit.net", "turbobit.pw",
        "nitroflare.com",
        "katfile.com",
        "mexashare.com",
        "uploadgig.com",
        "ddownload.com", "ddl.to",
        "uploaded.net", "ul.to",
        "keep2share.cc", "k2s.cc",
        "filer.net",
        "hitfile.net",
        "filefactory.com",
        "sendspace.com",
        "mediafire.com",
        "pixeldrain.com",
        "alfafile.net",
        "tezfiles.com",
        "dailyuploads.net"
    )

    fun extractHost(rawUrl: String): String {
        return runCatching {
            URL(rawUrl).host.lowercase(Locale.ROOT).removePrefix("www.")
        }.getOrDefault("")
    }

    fun isSupportedDebridHost(rawUrl: String): Boolean {
        val host = extractHost(rawUrl)
        if (host.isBlank()) return false
        return SUPPORTED_HOSTS.any { h -> host == h || host.endsWith(".$h") }
    }

    fun hasAnyConfiguredKey(): Boolean {
        return UserPreferencesManager.realDebridApiKey.value.isNotBlank() ||
            UserPreferencesManager.allDebridApiKey.value.isNotBlank()
    }

    suspend fun unrestrictIfApplicable(rawUrl: String): Result<DebridUnrestrictResult?> = withContext(Dispatchers.IO) {
        if (!isSupportedDebridHost(rawUrl)) return@withContext Result.success(null)

        val rdKey = UserPreferencesManager.realDebridApiKey.value.trim()
        val adKey = UserPreferencesManager.allDebridApiKey.value.trim()
        if (rdKey.isEmpty() && adKey.isEmpty()) {
            return@withContext Result.success(null)
        }

        if (rdKey.isNotEmpty()) {
            val rdAttempt = runCatching { unrestrictWithRealDebrid(rawUrl, rdKey) }
            if (rdAttempt.isSuccess || adKey.isEmpty()) {
                return@withContext rdAttempt
            }
        }

        if (adKey.isNotEmpty()) {
            return@withContext runCatching { unrestrictWithAllDebrid(rawUrl, adKey) }
        }

        Result.success(null)
    }

    private fun unrestrictWithRealDebrid(rawUrl: String, apiKey: String): DebridUnrestrictResult {
        var conn: HttpURLConnection? = null
        try {
            val encodedLink = URLEncoder.encode(rawUrl, "UTF-8")
            val bodyBytes = "link=$encodedLink".toByteArray(StandardCharsets.UTF_8)
            conn = NetworkConnectionFactory.openConnection("https://api.real-debrid.com/rest/1.0/unrestrict/link").apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            conn.outputStream.use { it.write(bodyBytes) }
            val code = conn.responseCode
            val payload = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val errMsg = runCatching { JSONObject(payload).optString("error") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "Real-Debrid HTTP $code"
                throw IllegalStateException(errMsg)
            }
            val json = JSONObject(payload)
            val downloadUrl = json.optString("download").takeIf { it.startsWith("http", ignoreCase = true) }
                ?: throw IllegalStateException("Real-Debrid returned no direct link")
            return DebridUnrestrictResult(
                directUrl = downloadUrl,
                fileName = json.optString("filename").takeIf { it.isNotBlank() },
                fileSize = json.optLong("filesize", -1L),
                providerName = "Real-Debrid"
            )
        } finally {
            conn?.disconnect()
        }
    }

    private fun unrestrictWithAllDebrid(rawUrl: String, apiKey: String): DebridUnrestrictResult {
        var conn: HttpURLConnection? = null
        try {
            val encodedLink = URLEncoder.encode(rawUrl, "UTF-8")
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val endpoint = "https://api.alldebrid.com/v4/link/unlock?agent=Getter&apikey=$encodedKey&link=$encodedLink"
            conn = NetworkConnectionFactory.openConnection(endpoint).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
            }
            val code = conn.responseCode
            val payload = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(payload)
            if (code !in 200..299 || !json.optString("status").equals("success", ignoreCase = true)) {
                val errMsg = json.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: "AllDebrid unlock failed"
                throw IllegalStateException(errMsg)
            }
            val data = json.optJSONObject("data") ?: throw IllegalStateException("Empty AllDebrid response")
            val directUrl = data.optString("link").takeIf { it.startsWith("http", ignoreCase = true) }
                ?: throw IllegalStateException("AllDebrid returned no direct link")
            return DebridUnrestrictResult(
                directUrl = directUrl,
                fileName = data.optString("filename").takeIf { it.isNotBlank() },
                fileSize = data.optLong("filesize", -1L),
                providerName = "AllDebrid"
            )
        } finally {
            conn?.disconnect()
        }
    }
}
