package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FilePreallocatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun fileOfLength(name: String, length: Long): File =
        tmp.newFile(name).apply { java.io.RandomAccessFile(this, "rw").use { it.setLength(length) } }

    @Test
    fun unknownSizeIsNeverReserved() {
        val file = File(tmp.root, "a.part")
        assertEquals(FilePreallocator.Result.UNSUPPORTED, FilePreallocator.reserve(file, 0L))
        assertEquals(FilePreallocator.Result.UNSUPPORTED, FilePreallocator.reserve(file, -1L))
        assertFalse(file.exists())
    }

    @Test
    fun earlierReservationIsReusedOnResume() {
        val file = fileOfLength("b.part", 4096L)
        FilePreallocator.markerFor(file).createNewFile()

        assertTrue(FilePreallocator.isReserved(file, 4096L))
        assertEquals(FilePreallocator.Result.RESERVED, FilePreallocator.reserve(file, 4096L))
        assertEquals(4096L, file.length())
    }

    @Test
    fun markerForADifferentSizeDoesNotCount() {
        val file = fileOfLength("c.part", 4096L)
        FilePreallocator.markerFor(file).createNewFile()

        assertFalse(FilePreallocator.isReserved(file, 8192L))
        assertFalse(FilePreallocator.isReserved(fileOfLength("d.part", 4096L), 4096L))
    }

    @Test
    fun releaseRemovesOnlyTheMarker() {
        val file = fileOfLength("e.part", 10L)
        val marker = FilePreallocator.markerFor(file).apply { createNewFile() }

        FilePreallocator.release(file)

        assertFalse(marker.exists())
        assertTrue(file.exists())
        assertEquals("${file.absolutePath}.prealloc", marker.absolutePath)
    }
}
