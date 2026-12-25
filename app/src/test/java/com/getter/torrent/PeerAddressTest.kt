package com.getter.torrent

import org.junit.Assert.assertEquals
import org.junit.Test

class PeerAddressTest {

    @Test
    fun dropsSchemeAndPort() {
        assertEquals("192.0.2.7", TorrentFileHelper.peerAddress("tcp://192.0.2.7:43047"))
        assertEquals("192.0.2.7", TorrentFileHelper.peerAddress("192.0.2.7:6881"))
        assertEquals("192.0.2.7", TorrentFileHelper.peerAddress(" 192.0.2.7 "))
    }

    @Test
    fun keepsIpv6Whole() {
        assertEquals("2001:db8::1", TorrentFileHelper.peerAddress("tcp://[2001:db8::1]:51413"))
        assertEquals("2001:db8::1", TorrentFileHelper.peerAddress("2001:db8::1"))
        assertEquals("", TorrentFileHelper.peerAddress(""))
    }
}
