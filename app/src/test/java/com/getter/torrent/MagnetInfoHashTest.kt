package com.getter.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MagnetInfoHashTest {
    private val v1 = "c12fe1c06bba254a9dc9f519b335aa7c1367a88a"
    private val v2 = "d8dd32ac93357c368556af3ac1d95c9d76bd0dff6fa9833ecdac3d53134efabb"

    @Test
    fun v1MagnetUsesBtih() {
        assertEquals(v1, TorrentFileHelper.extractInfoHashFromMagnet("magnet:?xt=urn:btih:${v1.uppercase()}&dn=x"))
    }

    @Test
    fun base32BtihIsDecoded() {
        // Base32 of the 20 bytes 0x00..0x13.
        val hex = (0 until 20).joinToString("") { "%02x".format(it) }
        assertEquals(hex, TorrentFileHelper.extractInfoHashFromMagnet("magnet:?xt=urn:btih:AAAQEAYEAUDAOCAJBIFQYDIOB4IBCEQT"))
    }

    @Test
    fun v2OnlyMagnetUsesTruncatedV2Hash() {
        assertEquals(v2.take(40), TorrentFileHelper.extractInfoHashFromMagnet("magnet:?xt=urn:btmh:1220$v2&dn=x"))
    }

    @Test
    fun hybridMagnetPrefersV2LikeLibtorrent() {
        assertEquals(
            v2.take(40),
            TorrentFileHelper.extractInfoHashFromMagnet("magnet:?xt=urn:btih:$v1&xt=urn:btmh:1220$v2")
        )
    }

    @Test
    fun garbageGivesNull() {
        assertNull(TorrentFileHelper.extractInfoHashFromMagnet("magnet:?dn=nothing"))
    }

    @Test
    fun onlyMagnetsThatNameATorrentAreComplete() {
        assertEquals(true, TorrentFileHelper.isCompleteMagnet("magnet:?xt=urn:btih:" + "ab".repeat(20)))
        assertEquals(false, TorrentFileHelper.isCompleteMagnet("magnet:?xt=invalid"))
        assertEquals(false, TorrentFileHelper.isCompleteMagnet("https://a.example/a.torrent"))
    }
}
