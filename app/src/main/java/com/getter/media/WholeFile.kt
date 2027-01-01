package com.getter.media

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Some servers ignore which part of a file is asked for and send all of it every time. Such a file is loaded once,
 * and its pieces are cut out of it.
 */
internal object WholeFile {
    private const val START = "whole_"

    fun of(folder: File, url: String): File {
        val name = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        return File(folder, "$START$name.bin")
    }

    fun has(file: File, range: HlsByteRange): Boolean = file.length() >= range.offset + range.length

    /** Writes the piece at [range] to [target], as much of it as there is. Returns false if [file] ends before it. */
    fun cut(file: File, range: HlsByteRange, target: File): Boolean {
        RandomAccessFile(file, "r").use { input ->
            if (input.length() <= range.offset) return false
            input.seek(range.offset)
            target.outputStream().use { out -> copy(range.length, out) { input.read(it, 0, it.size) } }
        }
        return true
    }

    fun cut(input: InputStream, range: HlsByteRange, out: OutputStream) {
        var left = range.offset
        val buf = ByteArray(64 * 1024)
        while (left > 0) {
            val n = input.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
            if (n < 0) return
            left -= n
        }
        copy(range.length, out) { input.read(it, 0, it.size) }
    }

    private inline fun copy(length: Long, out: OutputStream, read: (ByteArray) -> Int) {
        var left = length
        val buf = ByteArray(128 * 1024)
        while (left > 0) {
            val n = read(buf)
            if (n < 0) return
            out.write(buf, 0, minOf(left, n.toLong()).toInt())
            left -= n
        }
    }

    fun deleteIn(folder: File) {
        folder.listFiles { file -> file.name.startsWith(START) }?.forEach { it.delete() }
    }
}
