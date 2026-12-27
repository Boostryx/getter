package com.getter.core

import java.io.InputStream
import java.security.MessageDigest

/** The kinds of checksums websites give for their files. Each has its own length. */
enum class ChecksumKind(val label: String, val length: Int) {
    MD5("MD5", 32),
    SHA1("SHA-1", 40),
    SHA256("SHA-256", 64),
    SHA512("SHA-512", 128)
}

data class Checksum(val kind: ChecksumKind, val value: String)

object Checksums {
    private val hex = Regex("(?<![0-9A-Za-z])[0-9A-Fa-f]{32,128}(?![0-9A-Za-z])")

    /**
     * Finds the checksums in what somebody pasted: a bare one, "sha256:…", or lines with file names
     * as in a SHA256SUMS file. Empty when there is none.
     */
    fun findIn(text: String): List<Checksum> {
        val found = hex.findAll(text).mapNotNull { checksum(it.value) }.distinct().toList()
        // Some sites print them in groups, with spaces or colons in between.
        return found.ifEmpty { listOfNotNull(checksum(text.filterNot { it.isWhitespace() || it == ':' })) }
    }

    private fun checksum(value: String): Checksum? {
        if (!value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val kind = ChecksumKind.entries.firstOrNull { it.length == value.length } ?: return null
        return Checksum(kind, value.lowercase())
    }

    /** Reads [input] once for all [kinds]. */
    fun of(input: InputStream, kinds: Set<ChecksumKind>, checkRunning: () -> Unit = {}): Map<ChecksumKind, String> {
        val digests = kinds.associateWith { MessageDigest.getInstance(it.label) }
        val buffer = ByteArray(256 * 1024)
        while (true) {
            checkRunning()
            val read = input.read(buffer)
            if (read < 0) break
            digests.values.forEach { it.update(buffer, 0, read) }
        }
        return digests.mapValues { (_, digest) -> digest.digest().joinToString("") { "%02x".format(it) } }
    }
}
