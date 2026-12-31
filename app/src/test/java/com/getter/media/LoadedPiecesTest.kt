package com.getter.media

import java.io.File
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LoadedPiecesTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val bytes = byteArrayOf(1, 2, 3, 4)
    private var loads = 0

    private suspend fun LoadedPieces.get(file: String = "0-100", range: LongRange = 0L..3L) = getOrLoad(file, range) {
        loads++
        delay(20)
        bytes
    }

    @Test
    fun aPieceIsLoadedOnceAlsoAfterAPause() = runBlocking {
        val folder = File(temporary.root, "loaded")
        assertArrayEquals(bytes, LoadedPieces(folder).get())
        val later = LoadedPieces(folder)
        assertEquals(4L, later.size())
        assertArrayEquals(bytes, later.get())
        assertEquals(1, loads)
    }

    @Test
    fun twoThatWantTheSamePieceShareIt() = runBlocking {
        val pieces = LoadedPieces(temporary.root)
        List(3) { async { pieces.get() } }.awaitAll().forEach { assertArrayEquals(bytes, it) }
        assertEquals(1, loads)
    }

    @Test
    fun otherFilesAndPlacesAreLoadedOnTheirOwn() = runBlocking {
        val pieces = LoadedPieces(temporary.root)
        pieces.get()
        pieces.get(file = "1-100")
        pieces.get(file = "0-200")
        pieces.get(range = 4L..7L)
        assertEquals(4, loads)
        assertEquals(16L, pieces.size())
    }

    @Test
    fun aFailedOrHalfWrittenPieceIsLoadedAgain() = runBlocking {
        val pieces = LoadedPieces(temporary.root)
        runCatching { pieces.getOrLoad("0-100", 0L..3L) { throw IOException("gone") } }
        File(temporary.root, "0-100-0-3").writeBytes(byteArrayOf(1))
        assertArrayEquals(bytes, pieces.get())
        assertEquals(1, loads)
    }
}
