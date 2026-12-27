package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ChecksumsTest {
    private val sha256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val md5 = "900150983cd24fb0d6963f7d28e17f72"
    private val sha1 = "a9993e364706816aba3e25717850c26c9cd0d89d"
    private val sha512 = "ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a" +
        "2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f"

    private val sha256Only = listOf(Checksum(ChecksumKind.SHA256, sha256))

    @Test
    fun `a checksum is found the way websites write it`() {
        val ways = listOf(
            sha256, " ${sha256.uppercase()} \n", "$sha256  app-release.apk", "$sha256 *app-release.apk", "sha256:$sha256",
            "SHA-256: $sha256", "SHA256 (app.apk) = $sha256", "sha256=$sha256", sha256.chunked(8).joinToString(" "),
            sha256.chunked(2).joinToString(":")
        )
        for (way in ways) assertEquals(way, sha256Only, Checksums.findIn(way))
    }

    @Test
    fun `the length tells the kind`() {
        assertEquals(
            listOf(ChecksumKind.MD5, ChecksumKind.SHA1, ChecksumKind.SHA256, ChecksumKind.SHA512),
            listOf(md5, sha1, sha256, sha512).map { Checksums.findIn(it).single().kind }
        )
    }

    @Test
    fun `a list for several files gives all of them`() {
        assertEquals(
            listOf(Checksum(ChecksumKind.SHA256, sha256), Checksum(ChecksumKind.SHA256, "0".repeat(64))),
            Checksums.findIn("$sha256  a.apk\n${"0".repeat(64)}  b.apk\n$sha256  c.apk")
        )
    }

    @Test
    fun `other text is not a checksum`() {
        val texts = listOf("", "hello", sha256.dropLast(1), sha256 + "0", "https://example.com/file.zip", "g".repeat(64), "٣".repeat(32))
        for (text in texts) assertEquals(text, emptyList<Checksum>(), Checksums.findIn(text))
    }

    @Test
    fun `a file is read once for all kinds`() {
        assertEquals(
            mapOf(ChecksumKind.MD5 to md5, ChecksumKind.SHA1 to sha1, ChecksumKind.SHA256 to sha256, ChecksumKind.SHA512 to sha512),
            Checksums.of("abc".byteInputStream(), ChecksumKind.entries.toSet())
        )
    }
}
