package com.getter.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartialFileCheckTest {
    @Test
    fun freshDownloadIsFine() {
        assertTrue(PartialFileCheck.progressStillOnDisk(false, 0L, 0L, emptyList()))
    }

    @Test
    fun missingFileWithSavedProgressIsNotFine() {
        assertFalse(PartialFileCheck.progressStillOnDisk(false, 0L, 5_000L, emptyList()))
        assertFalse(PartialFileCheck.progressStillOnDisk(false, 0L, 0L, listOf(4_096L)))
    }

    @Test
    fun fileShorterThanWrittenPartsIsNotFine() {
        assertFalse(PartialFileCheck.progressStillOnDisk(true, 1_000L, 3_000L, listOf(800L, 3_000L)))
    }

    @Test
    fun fileCoveringWrittenPartsIsFine() {
        assertTrue(PartialFileCheck.progressStillOnDisk(true, 10_000L, 3_000L, listOf(800L, 3_000L)))
        // Single-stream resume has no parts; it trims to the file length on its own.
        assertTrue(PartialFileCheck.progressStillOnDisk(true, 100L, 3_000L, emptyList()))
    }
}
