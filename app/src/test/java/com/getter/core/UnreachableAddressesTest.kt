package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class UnreachableAddressesTest {

    private var clock = 0L
    private val memory = UnreachableAddresses(ttlMs = 1_000L, now = { clock })

    private fun ip(last: Int): InetAddress = InetAddress.getByAddress(byteArrayOf(192.toByte(), 0, 2, last.toByte()))
    private val ipv6: InetAddress = InetAddress.getByAddress(ByteArray(16).also { it[0] = 0x20; it[15] = 1 })

    @Test
    fun movesOnToTheNextAddressAfterAFailure() {
        val all = listOf(ip(1), ip(2), ip(3))
        assertEquals(ip(1), memory.pick("files.example.com", all))
        memory.mark("files.example.com", ip(1))
        assertEquals(ip(2), memory.pick("files.example.com", all))
        memory.mark("files.example.com", ip(2))
        assertEquals(ip(3), memory.pick("files.example.com", all))
        memory.mark("files.example.com", ip(3))
        assertNull(memory.pick("files.example.com", all))
    }

    @Test
    fun prefersIpv4ButUsesIpv6WhenItIsAllThatIsLeft() {
        val all = listOf(ipv6, ip(1))
        assertEquals(ip(1), memory.pick("example.com", all))
        memory.mark("example.com", ip(1))
        assertEquals(ipv6, memory.pick("example.com", all))
    }

    @Test
    fun aFailureCountsForThatHostOnlyInAnyLetterCase() {
        memory.mark("Example.com", ip(1))
        assertTrue(memory.isMarked("example.COM", ip(1)))
        assertFalse(memory.isMarked("other.com", ip(1)))
    }

    @Test
    fun failuresExpireAndCanBeForgotten() {
        memory.mark("example.com", ip(1))
        clock = 999L
        assertTrue(memory.isMarked("example.com", ip(1)))
        clock = 1_000L
        assertFalse(memory.isMarked("example.com", ip(1)))

        memory.mark("example.com", ip(1))
        memory.mark("other.com", ip(1))
        memory.forget("EXAMPLE.com")
        assertFalse(memory.isMarked("example.com", ip(1)))
        assertTrue(memory.isMarked("other.com", ip(1)))
        memory.clear()
        assertFalse(memory.isMarked("other.com", ip(1)))
    }
}
