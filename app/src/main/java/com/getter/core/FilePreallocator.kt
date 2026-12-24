package com.getter.core

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.File
import java.io.RandomAccessFile

/**
 * Reserves a download's full size on storage before any data is written, so a full disk is
 * reported up front instead of halfway through, and the file isn't scattered across the disk.
 *
 * Uses posix_fallocate() directly. StorageManager.allocateBytes() would fall back to ftruncate(),
 * which zero-fills the whole file on FAT/exFAT SD cards and can block for minutes there.
 * Filesystems without fallocate just keep today's behaviour (the file grows as data arrives).
 *
 * A "<file>.prealloc" marker records a finished reservation, so code that reads progress from the
 * file length (and resumes) knows the length says nothing about how much was downloaded.
 */
internal object FilePreallocator {
    private const val TAG = "GetterPrealloc"

    enum class Result { RESERVED, NOT_ENOUGH_SPACE, UNSUPPORTED }

    fun markerFor(file: File): File = File("${file.absolutePath}.prealloc")

    /** True when an earlier run already reserved [file] at exactly [size] bytes. */
    fun isReserved(file: File, size: Long): Boolean =
        size > 0L && markerFor(file).exists() && file.length() == size

    fun reserve(file: File, size: Long): Result {
        if (size <= 0L) return Result.UNSUPPORTED
        if (isReserved(file, size)) return Result.RESERVED
        val marker = markerFor(file)
        val existedBefore = file.exists()
        val result = try {
            file.parentFile?.mkdirs()
            RandomAccessFile(file, "rw").use { raf ->
                val lengthBefore = raf.length()
                try {
                    // Mode 0 keeps bytes already written and only fills the holes, so this is
                    // safe on a partly downloaded file.
                    Os.posix_fallocate(raf.fd, 0L, size)
                    // fallocate never shrinks; drop leftover bytes past the end from an older, longer file.
                    if (raf.length() > size) raf.setLength(size)
                    Result.RESERVED
                } catch (e: ErrnoException) {
                    if (e.errno == OsConstants.ENOSPC || e.errno == OsConstants.EDQUOT) {
                        // Give back whatever part of the reservation did succeed.
                        runCatching { raf.setLength(lengthBefore) }
                        Result.NOT_ENOUGH_SPACE
                    } else {
                        Log.i(TAG, "This storage can't reserve space (${e.message}); writing as data arrives")
                        Result.UNSUPPORTED
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Couldn't reserve space for ${file.name}", t)
            Result.UNSUPPORTED
        }

        if (result == Result.RESERVED) {
            runCatching { marker.createNewFile() }
        } else {
            runCatching { marker.delete() }
            if (!existedBefore && file.length() == 0L) runCatching { file.delete() }
        }
        return result
    }

    /** Forgets the reservation once the file is finished, moved or thrown away. */
    fun release(file: File) {
        runCatching { markerFor(file).delete() }
    }
}
