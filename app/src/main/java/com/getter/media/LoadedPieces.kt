package com.getter.media

import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keeps the pieces of files that were loaded for a part in [folder], so that none has to be loaded twice. */
internal class LoadedPieces(private val folder: File) {
    private val locks = ConcurrentHashMap<String, Mutex>()

    init {
        folder.mkdirs()
    }

    /** How many bytes are there. */
    fun size(): Long = folder.listFiles()?.filterNot { it.name.endsWith(UNFINISHED) }?.sumOf { it.length() } ?: 0L

    suspend fun getOrLoad(file: String, range: LongRange, load: suspend () -> ByteArray): ByteArray {
        val name = "$file-${range.first}-${range.last}"
        // Two at a time can want the same piece.
        return locks.getOrPut(name) { Mutex() }.withLock {
            val piece = File(folder, name)
            if (piece.length() == range.last - range.first + 1) return@withLock piece.readBytes()
            load().also { bytes ->
                val unfinished = File(folder, name + UNFINISHED)
                unfinished.writeBytes(bytes)
                if (!unfinished.renameTo(piece)) throw IOException("Couldn't write ${piece.name}")
            }
        }
    }

    private companion object {
        const val UNFINISHED = ".tmp"
    }
}
