package com.getter.core

import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Optional
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Connects to whichever address of a server answers first, like browsers do (RFC 8305). On mobile networks one kind
 * of address, IPv4 or IPv6, is often dead or very slow while the other works, and waiting for it takes 10 seconds.
 */
internal object AddressRace {
    private const val NEXT_AFTER_MS = 300L
    private const val MOST_ADDRESSES = 6

    private val workers = ThreadPoolExecutor(0, 128, 20L, TimeUnit.SECONDS, SynchronousQueue()) { task ->
        Thread(task, "address-race").apply { isDaemon = true }
    }

    /** IPv6 and IPv4 in turns, IPv6 first. */
    internal fun order(addresses: List<InetAddress>): List<InetAddress> {
        val (newer, older) = addresses.distinct().partition { it is Inet6Address }
        return (0 until maxOf(newer.size, older.size)).flatMap { listOfNotNull(newer.getOrNull(it), older.getOrNull(it)) }
    }

    /** Null when none of [addresses] answers. */
    fun connect(
        addresses: List<InetAddress>,
        port: Int,
        timeoutMs: Int,
        open: (Socket, InetAddress) -> Unit = { socket, address -> socket.connect(InetSocketAddress(address, port), timeoutMs) }
    ): Socket? {
        val waiting = ArrayDeque(order(addresses.filterNot { it.isAnyLocalAddress }).take(MOST_ADDRESSES))
        val sockets = mutableListOf<Socket>()
        val results = LinkedBlockingQueue<Optional<Socket>>()
        var underWay = 0
        var winner: Socket? = null
        try {
            while (winner == null && (waiting.isNotEmpty() || underWay > 0)) {
                waiting.removeFirstOrNull()?.let { address ->
                    val socket = Socket().also(sockets::add)
                    underWay++
                    try {
                        workers.execute { results.put(Optional.ofNullable(socket.takeIf { tryOpen(it, address, open) })) }
                    } catch (_: RejectedExecutionException) {
                        results.put(Optional.empty())
                    }
                }
                // The next address gets its turn when this one failed, or takes long.
                val patience = if (waiting.isEmpty()) timeoutMs + 1_000L else NEXT_AFTER_MS
                val result = results.poll(patience, TimeUnit.MILLISECONDS)
                if (result != null) {
                    underWay--
                    winner = result.orElse(null)
                } else if (waiting.isEmpty()) {
                    break
                }
            }
        } finally {
            // Also ends the attempts that are still waiting for an answer.
            sockets.forEach { if (it !== winner) runCatching { it.close() } }
        }
        return winner
    }

    private fun tryOpen(socket: Socket, address: InetAddress, open: (Socket, InetAddress) -> Unit): Boolean = try {
        socket.tcpNoDelay = true
        open(socket, address)
        true
    } catch (_: IOException) {
        false
    } catch (_: RuntimeException) {
        false
    }
}
