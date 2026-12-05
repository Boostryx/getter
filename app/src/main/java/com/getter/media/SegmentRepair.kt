package com.getter.media

object SegmentRepair {

    private const val TS_PACKET = 188
    private const val SEARCH_LIMIT = 2 * 1024 * 1024

    private val MP4_START_BOXES = setOf("ftyp", "styp", "moof", "sidx", "moov", "emsg", "prft")

    fun mediaStartOffset(data: ByteArray, length: Int = data.size): Int {
        if (length < 8) return 0
        if (looksLikeMediaStart(data, 0, length)) return 0

        val limit = minOf(length, SEARCH_LIMIT)
        val imagePrefix = hasImageSignature(data, length)
        var i = 1
        while (i < limit) {
            val b = data[i].toInt() and 0xFF
            if (b == 0x47 && isTsSyncRun(data, i, length)) return i
            if (i >= 4 && isMp4BoxAt(data, i - 4, length)) return i - 4
            if (imagePrefix && b == 0xFF && isAdtsRun(data, i, length)) return i
            i++
        }
        return 0
    }

    fun looksLikeMediaStart(data: ByteArray, offset: Int, length: Int): Boolean {
        if (length - offset < 8) return false
        val b0 = data[offset].toInt() and 0xFF
        if (b0 == 0x47 && isTsSyncRun(data, offset, length)) return true
        if (isMp4BoxAt(data, offset, length)) return true
        if (data[offset] == 'I'.code.toByte() && data[offset + 1] == 'D'.code.toByte() && data[offset + 2] == '3'.code.toByte()) return true
        if (b0 == 0xFF && isAdtsRun(data, offset, length)) return true
        return false
    }

    fun hasImageSignature(data: ByteArray, length: Int): Boolean {
        if (length < 12) return false
        fun at(i: Int) = data[i].toInt() and 0xFF
        return (at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47) ||
            (at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF) ||
            (at(0) == 0x47 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x38) ||
            (at(0) == 0x42 && at(1) == 0x4D && at(6) == 0 && at(7) == 0) ||
            (at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 &&
                at(8) == 0x57 && at(9) == 0x45 && at(10) == 0x42 && at(11) == 0x50)
    }

    private fun isTsSyncRun(data: ByteArray, at: Int, length: Int): Boolean {
        if (data[at].toInt() and 0xFF != 0x47) return false
        val remaining = length - at
        val needed = when {
            remaining >= TS_PACKET * 3 -> 2
            remaining >= TS_PACKET * 2 -> 1
            else -> return false
        }
        for (k in 1..needed) {
            if (data[at + k * TS_PACKET].toInt() and 0xFF != 0x47) return false
        }
        return (data[at + 1].toInt() and 0x80) == 0
    }

    private fun isMp4BoxAt(data: ByteArray, at: Int, length: Int): Boolean {
        if (at < 0 || length - at < 8) return false
        val c0 = data[at + 4].toInt()
        if (c0 < 'a'.code || c0 > 'z'.code) return false
        val type = String(data, at + 4, 4, Charsets.ISO_8859_1)
        if (type !in MP4_START_BOXES) return false
        val size = ((data[at].toLong() and 0xFF) shl 24) or ((data[at + 1].toLong() and 0xFF) shl 16) or
            ((data[at + 2].toLong() and 0xFF) shl 8) or (data[at + 3].toLong() and 0xFF)
        return size == 1L || (size >= 8L && size <= 512L * 1024 * 1024)
    }

    private fun isAdtsRun(data: ByteArray, at: Int, length: Int): Boolean {
        val first = adtsFrameLength(data, at, length)
        if (first <= 7) return false
        val next = at + first
        if (next >= length) return length - at >= 7
        return adtsFrameLength(data, next, length) > 7
    }

    private fun adtsFrameLength(data: ByteArray, at: Int, length: Int): Int {
        if (length - at < 7) return -1
        val b0 = data[at].toInt() and 0xFF
        val b1 = data[at + 1].toInt() and 0xFF
        if (b0 != 0xFF || (b1 and 0xF6) != 0xF0) return -1
        val b3 = data[at + 3].toInt() and 0xFF
        val b4 = data[at + 4].toInt() and 0xFF
        val b5 = data[at + 5].toInt() and 0xFF
        return ((b3 and 0x03) shl 11) or (b4 shl 3) or (b5 ushr 5)
    }
}
