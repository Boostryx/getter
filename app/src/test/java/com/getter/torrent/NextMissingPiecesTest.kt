package com.getter.torrent

import org.junit.Assert.assertEquals
import org.junit.Test

class NextMissingPiecesTest {

    private fun next(cursor: Int, have: Set<Int> = emptySet(), unwanted: Set<Int> = emptySet(), count: Int = 100) =
        nextMissingPieces(
            cursor = cursor,
            first = 2,
            last = 6,
            have = BooleanArray(10) { it in have },
            wanted = BooleanArray(10) { it !in unwanted },
            count = count
        )

    @Test
    fun `goes from the cursor to the end, then the start, then other files`() {
        assertEquals(listOf(4, 5, 6, 2, 3, 0, 1, 7, 8, 9), next(cursor = 4))
    }

    @Test
    fun `skips pieces it has and files that aren't wanted`() {
        assertEquals(listOf(2, 5, 7), next(cursor = 2, have = setOf(3, 4, 6, 0), unwanted = setOf(1, 8, 9)))
    }

    @Test
    fun `stops at the window size and at the end`() {
        assertEquals(listOf(3, 4), next(cursor = 3, count = 2))
        assertEquals(emptyList<Int>(), next(cursor = 2, have = (0..9).toSet()))
    }
}
