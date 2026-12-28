package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.util.Collections

class AddressRaceTest {
    private fun ip(text: String): InetAddress = InetAddress.getByName(text)
    private val tried = Collections.synchronizedList(mutableListOf<String>())

    /** Addresses that never answer, until the race closes the socket. */
    private fun waitUntilClosed(socket: Socket) {
        while (!socket.isClosed) Thread.sleep(5)
        throw IOException("closed")
    }

    private fun race(vararg addresses: String, open: (Socket, InetAddress) -> Unit): Socket? =
        AddressRace.connect(addresses.map(::ip), 443, 5_000) { socket, address ->
            tried += address.hostAddress.orEmpty()
            open(socket, address)
        }

    @Test
    fun takesTurnsStartingWithIpv6() {
        val order = AddressRace.order(listOf("1.1.1.1", "1.1.1.2", "1.1.1.3", "2001:db8::1", "1.1.1.1").map(::ip))
        assertEquals(listOf("2001:db8::1", "1.1.1.1", "1.1.1.2", "1.1.1.3").map(::ip), order)
    }

    @Test
    fun aDeadAddressDoesNotHoldUpTheOthers() {
        val start = System.nanoTime()
        val winner = race("1.1.1.1", "2001:db8::1") { socket, address ->
            if (address == ip("2001:db8::1")) waitUntilClosed(socket)
        }
        assertNotNull(winner)
        assertTrue("took too long", System.nanoTime() - start < 2_000_000_000L)
        assertEquals(2, tried.size)
    }

    @Test
    fun aRefusalMovesOnAtOnce() {
        val start = System.nanoTime()
        assertNotNull(race("1.1.1.1", "2001:db8::1") { _, address -> if (address == ip("2001:db8::1")) throw IOException("refused") })
        assertTrue(System.nanoTime() - start < 250_000_000L)
    }

    @Test
    fun aQuickAnswerKeepsTheOthersOutOfIt() {
        assertNotNull(race("1.1.1.1", "2001:db8::1") { _, _ -> })
        assertEquals(1, tried.size)
    }

    @Test
    fun nothingAnswers() {
        assertNull(race("1.1.1.1", "1.1.1.2") { _, _ -> throw IOException("refused") })
        assertNull(race { _, _ -> })
        assertNull("a DNS that blocks the site", race("0.0.0.0", "::") { _, _ -> })
        assertEquals(2, tried.size)
    }
}
