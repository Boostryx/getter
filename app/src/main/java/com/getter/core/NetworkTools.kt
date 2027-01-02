package com.getter.core

import android.util.Base64
import com.getter.core.debrid.DebridFailure
import com.getter.core.debrid.DebridService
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
import java.net.DatagramSocket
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
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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

/** Leaves something alone for [pauseMs] after it failed [failures] times in a row. */
internal class FailurePause<K : Any>(private val failures: Int, private val pauseMs: Long) {
    private class State(val failed: Int, val pausedUntilMs: Long)

    private val states = ConcurrentHashMap<K, State>()

    fun isPaused(key: K, nowMs: Long): Boolean = (states[key]?.pausedUntilMs ?: 0L) > nowMs

    fun onFailure(key: K, nowMs: Long) {
        states.compute(key) { _, old ->
            val failed = (old?.failed ?: 0) + 1
            State(failed, if (failed >= failures) nowMs + pauseMs else 0L)
        }
    }

    fun onAnswer(key: K) {
        states.remove(key)
    }

    fun clear() = states.clear()
}

object DnsOverHttpsResolver {
    private data class CachedEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long
    ) {
        /** Old, but sites seldom move. It is used at once while a newer answer is on its way. */
        fun isUsable(now: Long) = now < expiresAtMs + STILL_USABLE_MS
    }

    private val cache = ConcurrentHashMap<String, CachedEntry>()
    private val inFlightLocks = ConcurrentHashMap<String, Any>()
    private val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private const val DOH_CACHE_TTL_MS = 300_000L
    private const val STILL_USABLE_MS = 3 * 60 * 60_000L
    private val renewing: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // About as long as a provider keeps an unused connection open.
    private const val WARM_MS = 60_000L

    @Volatile
    private var lastAnswerAtMs = 0L

    private val ipv6Cache = ConcurrentHashMap<String, CachedEntry>()
    private const val IPV6_PATIENCE_MS = 1_500L
    private val lookups = Executors.newCachedThreadPool { task -> Thread(task, "dns-lookup").apply { isDaemon = true } }

    // Some networks block encrypted DNS. Without this, every new site would wait for it again.
    private val blocked = FailurePause<DnsProvider>(failures = 2, pauseMs = 60_000L)

    fun clearCache() {
        cache.clear()
        blocked.clear()
        lastAnswerAtMs = 0L
        inFlightLocks.clear()
        ipv6Cache.clear()
        DnsRescue.forgetUnreachable()
    }

    fun resolveHost(host: String): Array<InetAddress> {
        val provider = UserPreferencesManager.dnsProvider.value
        if (provider == DnsProvider.SYSTEM || host.isBlank() || ipv4Regex.matches(host) || host.contains(':')) {
            return InetAddress.getAllByName(host)
        }
        return resolveEncrypted(host)?.toTypedArray() ?: InetAddress.getAllByName(host)
    }

    /**
     * Looks [host] up through the chosen encrypted DNS only (cached for 5 minutes). Null when System DNS is
     * chosen or the encrypted lookup has no answer; it never asks the network's own resolver.
     * Names of the home network, which only that resolver knows, have no answer here.
     */
    fun resolveEncrypted(host: String): List<InetAddress>? {
        val provider = UserPreferencesManager.dnsProvider.value
        if (provider == DnsProvider.SYSTEM || host.isBlank() || ipv4Regex.matches(host) || host.contains(':') || DnsRescue.isLocalName(host)) {
            return null
        }

        val cacheKey = "${provider.name}:$host"
        val now = System.currentTimeMillis()
        val staleEntry = cache[cacheKey]
        if (staleEntry != null && staleEntry.expiresAtMs > now && staleEntry.addresses.isNotEmpty()) {
            return staleEntry.addresses
        }

        if (blocked.isPaused(provider, now)) return staleEntry?.addresses?.ifEmpty { null }
        if (staleEntry != null && staleEntry.addresses.isNotEmpty() && staleEntry.isUsable(now)) {
            renew(cacheKey) { askAndKeep(host, provider, cacheKey) }
            return staleEntry.addresses
        }

        val hostLock = inFlightLocks.computeIfAbsent(cacheKey) { Any() }
        try {
            synchronized(hostLock) {
                val checkNow = System.currentTimeMillis()
                cache[cacheKey]?.let { fresh ->
                    if (fresh.expiresAtMs > checkNow && fresh.addresses.isNotEmpty()) {
                        return fresh.addresses
                    }
                }

                askAndKeep(host, provider, cacheKey)?.let { return it }

                if (staleEntry != null && staleEntry.addresses.isNotEmpty()) {
                    return staleEntry.addresses
                }
            }
        } finally {
            inFlightLocks.remove(cacheKey, hostLock)
        }

        return null
    }

    private fun askAndKeep(host: String, provider: DnsProvider, cacheKey: String): List<InetAddress>? {
        val resolved = try {
            queryDohAddresses(host, provider).also { blocked.onAnswer(provider) }
        } catch (_: IOException) {
            blocked.onFailure(provider, System.currentTimeMillis())
            null
        } catch (_: RuntimeException) {
            null
        }
        if (resolved.isNullOrEmpty()) return null
        if (cache.size > 256) cache.clear()
        cache[cacheKey] = CachedEntry(resolved, System.currentTimeMillis() + DOH_CACHE_TTL_MS)
        return resolved
    }

    private fun renew(key: String, ask: () -> Unit) {
        if (!renewing.add(key)) return
        lookups.execute {
            try {
                runCatching(ask)
            } finally {
                renewing.remove(key)
            }
        }
    }

    /**
     * Connects to the chosen encrypted DNS before it is needed. The first lookup takes several times as long as the next
     * ones, which use the same connection. Asks only for the provider's own name.
     */
    fun warmUp() {
        val provider = UserPreferencesManager.dnsProvider.value
        val now = System.currentTimeMillis()
        if (provider == DnsProvider.SYSTEM || now - lastAnswerAtMs < WARM_MS || blocked.isPaused(provider, now)) return
        val name = provider.dohEndpoint?.substringAfter("://")?.substringBefore('/') ?: return
        renew("warm:${provider.name}") { queryDohRecord(name, provider, qType = 1) }
    }

    /**
     * The IPv4 and IPv6 addresses of [host], for a connection that can try several. [resolveHost] only asks
     * for IPv6 when there is no IPv4. Blocking.
     */
    fun resolveBothKinds(host: String): List<InetAddress> {
        val provider = UserPreferencesManager.dnsProvider.value
        if (provider == DnsProvider.SYSTEM || DnsRescue.isLocalName(host) || !hasIpv6()) return resolveHost(host).toList()
        val ipv6 = CompletableFuture.supplyAsync({ resolveIpv6(host, provider) }, lookups)
        val ipv4 = resolveHost(host).toList()
        // A DNS that blocks the site says so with an address that can't be used: respect that.
        if (ipv4.any { it.isAnyLocalAddress || it.isLoopbackAddress }) return ipv4
        return ipv4 + runCatching { ipv6.get(IPV6_PATIENCE_MS, TimeUnit.MILLISECONDS) }.getOrDefault(emptyList())
    }

    private fun resolveIpv6(host: String, provider: DnsProvider): List<InetAddress> {
        if (ipv4Regex.matches(host) || host.contains(':')) return emptyList()
        val key = "${provider.name}:$host"
        val now = System.currentTimeMillis()
        ipv6Cache[key]?.takeIf { it.isUsable(now) }?.let { known ->
            if (known.expiresAtMs <= now) renew("6:$key") { askIpv6(host, provider, key) }
            return known.addresses
        }
        return askIpv6(host, provider, key)
    }

    private fun askIpv6(host: String, provider: DnsProvider, key: String): List<InetAddress> {
        val found = runCatching { queryDohRecord(host, provider, qType = 28) }.getOrNull() ?: return emptyList()
        if (ipv6Cache.size > 256) ipv6Cache.clear()
        // Also remembers that a site has none.
        ipv6Cache[key] = CachedEntry(found, System.currentTimeMillis() + DOH_CACHE_TTL_MS)
        return found
    }

    /** Whether the network has IPv6 at all. Connecting a datagram socket sends nothing, it only looks for a route. */
    private fun hasIpv6(): Boolean = runCatching {
        DatagramSocket().use { it.connect(InetAddress.getByName("2606:4700:4700::1111"), 53) }
    }.isSuccess

    fun resolveVia(host: String, provider: DnsProvider): List<InetAddress> =
        runCatching { queryDohAddresses(host, provider) }.getOrDefault(emptyList())

    private fun queryDohAddresses(host: String, provider: DnsProvider): List<InetAddress> {
        val primary = queryDohRecord(host, provider, qType = 1)
        if (primary.isNotEmpty()) return primary
        return queryDohRecord(host, provider, qType = 28)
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
            lastAnswerAtMs = System.currentTimeMillis()
            parseDnsResponse(responseBytes)
        } finally {
            conn?.disconnect()
        }
    }

    private fun buildDnsQueryPacket(host: String, qType: Int): ByteArray {
        val out = ByteArrayOutputStream()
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
        out.write(0x00)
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

object DnsRescue {
    private const val RESCUE_TTL_MS = 30L * 60_000L
    private const val CHECK_TTL_MS = 10L * 60_000L

    private val knownBlockAddresses = setOf("49.44.79.236")

    private data class Rescue(
        val address: InetAddress,
        val expiresAtMs: Long,
        val socketFactory: SSLSocketFactory,
        val verifier: HostnameVerifier
    )

    private val rescued = ConcurrentHashMap<String, Rescue>()
    // TLS pieces for connections made straight to an encrypted-DNS address, one per host so keep-alive reuse works.
    private val directTls = ConcurrentHashMap<String, Pair<SSLSocketFactory, HostnameVerifier>>()
    private val checkedOk = ConcurrentHashMap<String, Long>()
    private val directConnections = java.util.WeakHashMap<HttpURLConnection, DirectConnection>()
    private val unreachable = UnreachableAddresses()

    private class DirectConnection(val url: String, val address: InetAddress)

    private fun isIpLiteral(host: String) = host.contains(':') || host.all { it.isDigit() || it == '.' }

    fun isLocalName(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT).trimEnd('.')
        return h == "localhost" || '.' !in h || h.endsWith(".local") || h.endsWith(".lan") ||
            h.endsWith(".home") || h.endsWith(".internal") || h.endsWith(".localhost") || h.endsWith(".test")
    }

    // A system answer that means "blocked": DNS sinkholes (0.0.0.0, 127.x) and known ISP block pages.
    // A private LAN address is not one: split-horizon and home-network names legitimately resolve there.
    private fun isBlockAnswer(a: InetAddress): Boolean =
        a.hostAddress.orEmpty() in knownBlockAddresses || a.isLoopbackAddress || a.isAnyLocalAddress

    // A public resolver has no business handing out LAN addresses, so those answers are not used for a rescue.
    private fun isUnusableRescue(a: InetAddress): Boolean =
        isBlockAnswer(a) || a.isSiteLocalAddress || a.isLinkLocalAddress

    fun addressFor(host: String): InetAddress? {
        if (host.isBlank() || isIpLiteral(host) || isLocalName(host)) return null
        val key = host.lowercase(Locale.ROOT)
        val now = System.currentTimeMillis()
        activeRescue(key, now)?.let { return it.address }
        // Encrypted DNS chosen: ask it first, so the name never reaches the network's own resolver.
        // Only if it has no answer does the system lookup below run, so the download still works.
        DnsOverHttpsResolver.resolveEncrypted(host)?.let { found ->
            unreachable.pick(host, found)?.let { return it }
        }
        if ((checkedOk[key] ?: 0L) > now) return null
        val system = runCatching { InetAddress.getAllByName(host).toList() }.getOrNull()
        if (!system.isNullOrEmpty() && system.none(::isBlockAnswer)) {
            if (checkedOk.size > 1024) checkedOk.clear()
            checkedOk[key] = now + CHECK_TTL_MS
            return null
        }
        return rescue(host, system.orEmpty())
    }

    private fun activeRescue(key: String, now: Long): Rescue? {
        val rescue = rescued[key] ?: return null
        if (rescue.expiresAtMs > now) return rescue
        rescued.remove(key, rescue)
        return null
    }

    private fun isConnectFailure(error: Throwable): Boolean =
        error is java.net.UnknownHostException ||
            error is java.net.ConnectException ||
            error is java.net.NoRouteToHostException ||
            (error is java.net.SocketTimeoutException && error.message?.contains("connect", ignoreCase = true) == true)

    /** Of [addresses], those that answered or were not tried yet. */
    fun reachable(host: String, addresses: List<InetAddress>): List<InetAddress> = unreachable.reachable(host, addresses)

    fun forgetUnreachable() = unreachable.clear()

    /**
     * Call when [connection] to [host] could not be opened. True when there is another address to try,
     * which the next connection to the host then uses.
     */
    fun recoverFromConnectFailure(connection: HttpURLConnection, host: String, error: Throwable): Boolean {
        val failed = synchronized(directConnections) { directConnections[connection] }?.address
            ?: return rescueAfterConnectFailure(host, error)
        // A blocking DNS (such as AdGuard) answers with an unusable address on purpose: respect that.
        if (!isConnectFailure(error) || isBlockAnswer(failed)) return false
        val key = host.lowercase(Locale.ROOT)
        unreachable.mark(host, failed)
        rescued[key]?.let { if (it.address == failed) rescued.remove(key, it) }
        if (activeRescue(key, System.currentTimeMillis()) != null) return true
        if (unreachable.pick(host, DnsOverHttpsResolver.resolveEncrypted(host).orEmpty()) != null) return true
        // Every address of the chosen DNS failed: ask the other encrypted ones, and the network's own DNS last.
        if (rescue(host, emptyList()) != null) return true
        val system = runCatching { InetAddress.getAllByName(host).toList() }.getOrDefault(emptyList())
        if (system.none(::isBlockAnswer) && unreachable.pick(host, system) != null) {
            checkedOk[key] = System.currentTimeMillis() + CHECK_TTL_MS
            return true
        }
        // Nothing answers, so it is probably the connection and not the addresses. Start fresh next time.
        unreachable.forget(host)
        return false
    }

    private fun rescueAfterConnectFailure(host: String, error: Throwable): Boolean {
        if (host.isBlank() || isIpLiteral(host) || isLocalName(host)) return false
        if (!isConnectFailure(error)) return false
        val key = host.lowercase(Locale.ROOT)
        if (activeRescue(key, System.currentTimeMillis()) != null) return false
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
            val found = DnsOverHttpsResolver.resolveVia(host, provider).filterNot(::isUnusableRescue)
            val address = unreachable.pick(host, found) ?: continue
            if (systemAnswer.isNotEmpty() && found.all { it in systemAnswer }) return null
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

    fun openDirect(url: URL, address: InetAddress): HttpURLConnection {
        val host = url.host
        val rescue = rescued[host.lowercase(Locale.ROOT)]
        val ipHost = address.hostAddress.orEmpty().let { if (':' in it) "[${it.substringBefore('%')}]" else it }
        val target = URL(url.protocol, ipHost, url.port, url.file)
        val conn = target.openConnection(Proxy.NO_PROXY) as HttpURLConnection
        val hostHeader = if (url.port > 0 && url.port != url.defaultPort) "$host:${url.port}" else host
        conn.setRequestProperty("Host", hostHeader)
        if (conn is HttpsURLConnection) {
            // Connected by IP: send the real name for SNI and check the certificate against it.
            val tls = rescue?.let { it.socketFactory to it.verifier } ?: directTlsFor(host)
            conn.sslSocketFactory = tls.first
            conn.hostnameVerifier = tls.second
        }
        synchronized(directConnections) { directConnections[conn] = DirectConnection(url.toString(), address) }
        return conn
    }

    private fun directTlsFor(host: String): Pair<SSLSocketFactory, HostnameVerifier> {
        val key = host.lowercase(Locale.ROOT)
        directTls[key]?.let { return it }
        if (directTls.size > 256) directTls.clear()
        val base = HttpsURLConnection.getDefaultSSLSocketFactory()
        val defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
        val made = SniSocketFactory(host, base) to HostnameVerifier { _, session -> defaultVerifier.verify(host, session) }
        return directTls.putIfAbsent(key, made) ?: made
    }

    fun originalUrl(conn: HttpURLConnection): String? = synchronized(directConnections) { directConnections[conn] }?.url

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
            val resolved = runCatching { DnsRescue.reachable(host, DnsOverHttpsResolver.resolveHost(host).toList()) }.getOrNull()
            if (!resolved.isNullOrEmpty()) {
                val existingIp = s?.inetAddress
                if (existingIp == null || resolved.none { it == existingIp }) {
                    val raw = Socket()
                    return try {
                        runCatching {
                            raw.tcpNoDelay = true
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

/** Small stand-in for the Public Suffix List, shared by the downloader and the ad blocker. */
internal object PublicSuffixHints {
    val KNOWN_CCTLD_SLDS: Set<String> = hashSetOf(
        "co", "com", "org", "net", "edu", "gov", "ac", "ne", "or", "go", "mil", "nom"
    )

    val MULTI_TENANT_ROOTS: Set<String> = hashSetOf(
        "github.io", "pages.dev", "vercel.app", "netlify.app", "herokuapp.com",
        "blogspot.com", "wordpress.com", "cloudfront.net", "amazonaws.com",
        "workers.dev", "appspot.com", "firebaseapp.com", "web.app",
        "azurewebsites.net", "glitch.me", "repl.co"
    )

    fun isIpLiteral(host: String): Boolean =
        host.contains(':') || (host.isNotEmpty() && host.all { it.isDigit() || it == '.' })

    /** "cdn.example.co.in" -> "example.co.in", "alice.github.io" -> "alice.github.io". */
    fun registrableBase(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return parts.joinToString(".")
        val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        val tld = parts[parts.size - 1]
        val sld = parts[parts.size - 2]
        val sharedSuffix = lastTwo in MULTI_TENANT_ROOTS || (tld.length == 2 && sld in KNOWN_CCTLD_SLDS)
        return if (sharedSuffix) parts.takeLast(3).joinToString(".") else lastTwo
    }
}

object NetworkConnectionFactory {

    init {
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

    fun finalUrlOf(connection: HttpURLConnection): String? =
        DnsRescue.originalUrl(connection) ?: connection.url?.toString()

    fun parseRetryAfterMs(connection: HttpURLConnection, defaultMs: Long = 2_000L): Long {
        val raw = connection.getHeaderField("Retry-After")?.trim()
        if (raw.isNullOrBlank()) return defaultMs
        val seconds = raw.toLongOrNull()
        if (seconds != null && seconds >= 0L) {
            return (seconds * 1000L).coerceIn(500L, 30_000L)
        }
        val atMs = runCatching {
            java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).parse(raw)?.time
        }.getOrNull()
        if (atMs != null) {
            return (atMs - System.currentTimeMillis()).coerceIn(500L, 30_000L)
        }
        return defaultMs
    }

    enum class RedirectCache {
        OFF,
        REFRESH,
        USE
    }

    private class ResolvedTarget(val url: String, val handedOut: RedirectCookies, val resolvedAtMs: Long)

    private const val RESOLVED_TARGET_TTL_MS = 4L * 60_000L
    private const val RESOLVED_TARGET_MAX_ENTRIES = 256
    private val resolvedTargets = ConcurrentHashMap<String, ResolvedTarget>()

    /** Forgets where the link of the download [taskId] redirected to, so the next request asks its server again. */
    fun forgetResolvedTarget(taskId: String) {
        resolvedTargets.keys.removeAll { it.startsWith(taskId + "\u0000") }
    }

    /** Each download has its own: what a server hands out for an Incognito tab is not for the others. */
    internal fun resolvedTargetKey(taskId: String, rawUrl: String, cookies: String?): String =
        taskId + "\u0000" + rawUrl + "\u0000" + (cookies?.hashCode() ?: 0)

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

    /** Decides, for one request, whether to try another address of a host after a failed connection. */
    class ConnectRecovery {
        private val attempts = HashMap<String, Int>()

        fun canRetry(connection: HttpURLConnection, url: String, error: Throwable): Boolean {
            val host = runCatching { URL(url).host }.getOrNull().orEmpty()
            if (host.isEmpty() || buildConfiguredProxy() != Proxy.NO_PROXY) return false
            val used = attempts[host] ?: 0
            if (used >= MAX_CONNECT_RECOVERIES) return false
            attempts[host] = used + 1
            return DnsRescue.recoverFromConnectFailure(connection, host, error)
        }
    }

    private const val MAX_CONNECT_RECOVERIES = 4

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

    /** The same host and port. Moving on from http to https is fine, but not back. */
    internal fun isSameServer(from: URL, to: URL): Boolean {
        fun isDefaultPort(url: URL) = url.port < 0 || url.port == url.defaultPort
        fun portOf(url: URL) = if (url.port < 0) url.defaultPort else url.port
        if (!from.host.equals(to.host, ignoreCase = true)) return false
        if (from.protocol.equals("https", ignoreCase = true) && !to.protocol.equals("https", ignoreCase = true)) return false
        return (isDefaultPort(from) && isDefaultPort(to)) || portOf(from) == portOf(to)
    }

    private fun browserCookies(url: String): String? =
        runCatching { android.webkit.CookieManager.getInstance().getCookie(url) }.getOrNull()

    private fun cookieNames(header: String?): Set<String> =
        header.orEmpty().split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.toSet()

    /**
     * The [cookies] of one host that may go to another host of the same site, or null for none. Cookies don't say
     * whether they are for the whole site, but the browser knows: [atOrigin] and [atTarget] is what it would send
     * to each. When it doesn't know them, such as those of an Incognito tab, only cookies marked as belonging to
     * one host are held back.
     */
    internal fun cookiesForOtherHost(cookies: String, atOrigin: String?, atTarget: String?): String? {
        val pairs = cookies.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        val known = cookieNames(atOrigin)
        val shared = cookieNames(atTarget)
        return pairs.filter { pair ->
            val name = pair.substringBefore('=').trim()
            !name.startsWith("__Host-") && (name !in known || name in shared)
        }.joinToString("; ").ifEmpty { null }
    }

    // Decides whether cookies may follow a redirect. Hosts on shared
    // platforms (alice.github.io vs bob.github.io) and under country suffixes (a.co.in vs
    // b.co.in) belong to different owners, so they don't count as the same site.
    internal fun isSameRegistrableDomain(hostA: String, hostB: String): Boolean {
        val a = hostA.lowercase(Locale.ROOT).trimEnd('.').removeSurrounding("[", "]")
        val b = hostB.lowercase(Locale.ROOT).trimEnd('.').removeSurrounding("[", "]")
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        if (PublicSuffixHints.isIpLiteral(a) || PublicSuffixHints.isIpLiteral(b)) return false
        val baseA = PublicSuffixHints.registrableBase(a)
        return baseA.contains('.') && baseA == PublicSuffixHints.registrableBase(b)
    }

    /** Says it is an app, as some sites ask, and nothing about the person using it. */
    const val APP_USER_AGENT = "Getter (Android download manager)"

    private const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    /** Most sites expect a browser. Wikimedia refuses apps that call themselves one and serves those that say what they are. */
    internal fun defaultUserAgent(host: String): String =
        if (host.lowercase(Locale.ROOT).endsWith(".wikimedia.org")) APP_USER_AGENT else BROWSER_USER_AGENT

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
        redirectCache: RedirectCache = RedirectCache.OFF,
        // The download that remembers where the link leads. Without it, nothing is remembered.
        taskId: String? = null,
        // Browsers say where a request comes from when a player on the page asks, but not for a download.
        // Some servers refuse a download that does.
        sendOrigin: Boolean = false
    ): HttpURLConnection {
        val cacheKey = if (taskId == null || redirectCache == RedirectCache.OFF) null else resolvedTargetKey(taskId, rawUrl, cookies)
        if (cacheKey != null && redirectCache == RedirectCache.USE) {
            val cached = resolvedTargets[cacheKey]
                ?.takeIf { System.currentTimeMillis() - it.resolvedAtMs <= RESOLVED_TARGET_TTL_MS }
            if (cached != null) {
                val viaCache = runCatching {
                    walkRedirects(
                        originUrl = rawUrl, startUrl = cached.url, handedOut = cached.handedOut, method = method, rangeHeader = rangeHeader,
                        cookies = cookies, userAgent = userAgent, refererUrl = refererUrl,
                        readTimeoutMs = readTimeoutMs, maxRedirects = maxRedirects, extraHeaders = extraHeaders,
                        sendOrigin = sendOrigin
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

        val handedOut = RedirectCookies()
        val conn = walkRedirects(
            originUrl = rawUrl, startUrl = rawUrl, handedOut = handedOut, method = method, rangeHeader = rangeHeader,
            cookies = cookies, userAgent = userAgent, refererUrl = refererUrl,
            readTimeoutMs = readTimeoutMs, maxRedirects = maxRedirects, extraHeaders = extraHeaders,
            sendOrigin = sendOrigin
        )
        if (cacheKey != null) {
            val finalUrl = finalUrlOf(conn).orEmpty()
            val code = runCatching { conn.responseCode }.getOrDefault(-1)
            if (code in 200..299 && finalUrl.isNotBlank() && finalUrl != rawUrl) {
                if (resolvedTargets.size >= RESOLVED_TARGET_MAX_ENTRIES) resolvedTargets.clear()
                resolvedTargets[cacheKey] = ResolvedTarget(finalUrl, handedOut, System.currentTimeMillis())
            } else if (finalUrl == rawUrl) {
                resolvedTargets.remove(cacheKey)
            }
        }
        return conn
    }

    private fun walkRedirects(
        originUrl: String,
        startUrl: String,
        handedOut: RedirectCookies,
        method: String,
        rangeHeader: String?,
        cookies: String?,
        userAgent: String?,
        refererUrl: String?,
        readTimeoutMs: Int,
        maxRedirects: Int,
        extraHeaders: Map<String, String>,
        sendOrigin: Boolean
    ): HttpURLConnection {
        var currentUrl = startUrl
        var redirects = 0
        val recovery = ConnectRecovery()
        val logins = RequestLogins()
        val hasOwnLogin = extraHeaders.keys.any { it.equals("Authorization", ignoreCase = true) }
        val parsedOrigin = runCatching { URL(originUrl) }.getOrNull()
        val initialHost = parsedOrigin?.host.orEmpty()
        val originIsHttps = parsedOrigin?.protocol.equals("https", ignoreCase = true)
        while (true) {
            val parsedCurrent = runCatching { URL(currentUrl) }.getOrNull()
            val currentHost = parsedCurrent?.host.orEmpty()
            val downgradedToHttp = originIsHttps && parsedCurrent?.protocol.equals("http", ignoreCase = true)
            val keepCookies = !downgradedToHttp &&
                (initialHost.isEmpty() || currentHost.isEmpty() || isSameRegistrableDomain(initialHost, currentHost))
            // A login only belongs to the server it was given for, not to others of the same site.
            val keepLogin = parsedOrigin == null || parsedCurrent == null || isSameServer(parsedOrigin, parsedCurrent)
            val isOtherHost = initialHost.isNotEmpty() && currentHost.isNotEmpty() && !initialHost.equals(currentHost, ignoreCase = true)
            val loginHeader = if (hasOwnLogin) null else logins.headerFor(currentUrl, method)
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
                val allowed = cookies?.takeIf { it.isNotBlank() && keepCookies }
                    ?.let { if (isOtherHost) cookiesForOtherHost(it, browserCookies(originUrl), browserCookies(currentUrl)) else it }
                val withNew = if (parsedCurrent == null) allowed else handedOut.headerFor(parsedCurrent, allowed)
                withNew?.let { setRequestProperty("Cookie", it) }
                setRequestProperty("User-Agent", userAgent?.takeIf { it.isNotBlank() } ?: defaultUserAgent(currentHost))
                refererUrl?.takeIf { it.isNotBlank() }?.let { ref ->
                    setRequestProperty("Referer", ref)
                    if (sendOrigin) runCatching {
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
                        (lower == "cookie" && (!keepCookies || isOtherHost)) || (lower == "authorization" && !keepLogin)
                    if (!blockedHeader && k.isNotBlank() && v.isNotBlank()) {
                        setRequestProperty(k, v)
                    }
                }
                loginHeader?.let { setRequestProperty("Authorization", it) }
            }
            val code = try {
                conn.connect()
                conn.responseCode
            } catch (t: Throwable) {
                runCatching { conn.disconnect() }
                if (recovery.canRetry(conn, currentUrl, t)) continue
                throw t
            }
            if (!hasOwnLogin && logins.shouldRetry(currentUrl, conn, loginHeader)) {
                runCatching { conn.disconnect() }
                continue
            }
            val isRedirect = code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            if (isRedirect) {
                val location = conn.getHeaderField("Location")
                val newCookies = conn.headerFields.filterKeys { it.equals("Set-Cookie", ignoreCase = true) }.values.flatten()
                handedOut.remember(URL(currentUrl), newCookies)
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

    /** The address of a file that [service] hands out at [link]. */
    internal suspend fun unlock(service: DebridService, link: String): DebridUnrestrictResult = withContext(Dispatchers.IO) {
        if (service.savedKey.isEmpty()) throw DebridFailure("${service.label} doesn't accept your key. Check it in Settings.")
        try {
            when (service) {
                DebridService.REAL_DEBRID -> unrestrictWithRealDebrid(link, service.savedKey)
                DebridService.ALL_DEBRID -> unrestrictWithAllDebrid(link, service.savedKey)
            }
        } catch (e: IllegalStateException) {
            throw DebridFailure("${service.label}: ${e.message}")
        }
    }

    private fun unrestrictWithRealDebrid(rawUrl: String, apiKey: String): DebridUnrestrictResult {
        var conn: HttpURLConnection? = null
        try {
            val encodedLink = URLEncoder.encode(rawUrl, "UTF-8")
            val bodyBytes = "link=$encodedLink".toByteArray(StandardCharsets.UTF_8)
            conn = NetworkConnectionFactory.openConnection("${DebridService.REAL_DEBRID.api}/unrestrict/link").apply {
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
            val bodyBytes = "link=$encodedLink".toByteArray(StandardCharsets.UTF_8)
            conn = NetworkConnectionFactory.openConnection("${DebridService.ALL_DEBRID.api}/v4/link/unlock").apply {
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
