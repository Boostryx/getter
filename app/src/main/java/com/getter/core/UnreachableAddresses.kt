package com.getter.core

import java.net.Inet4Address
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers for a while which addresses of a host did not answer, so the next connection uses another one.
 * Large sites have several addresses and some networks can't reach all of them.
 */
internal class UnreachableAddresses(
    private val ttlMs: Long = 10L * 60_000L,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val failedUntil = ConcurrentHashMap<Pair<String, InetAddress>, Long>()

    fun mark(host: String, address: InetAddress) {
        if (failedUntil.size >= MAX_ENTRIES) failedUntil.clear()
        failedUntil[key(host, address)] = now() + ttlMs
    }

    fun isMarked(host: String, address: InetAddress): Boolean {
        val until = failedUntil[key(host, address)] ?: return false
        if (until > now()) return true
        failedUntil.remove(key(host, address), until)
        return false
    }

    fun reachable(host: String, addresses: List<InetAddress>): List<InetAddress> =
        addresses.filterNot { isMarked(host, it) }

    /** The address to connect to: IPv4 first, skipping those that failed. Null when none is left. */
    fun pick(host: String, addresses: List<InetAddress>): InetAddress? {
        val left = reachable(host, addresses)
        return left.firstOrNull { it is Inet4Address } ?: left.firstOrNull()
    }

    fun forget(host: String) {
        val name = host.lowercase(Locale.ROOT)
        failedUntil.keys.removeAll { it.first == name }
    }

    fun clear() = failedUntil.clear()

    private fun key(host: String, address: InetAddress) = host.lowercase(Locale.ROOT) to address

    private companion object {
        const val MAX_ENTRIES = 512
    }
}
