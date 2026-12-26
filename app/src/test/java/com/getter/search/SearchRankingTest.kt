package com.getter.search

import com.getter.search.SearchSourceId.ARCHIVE_BOOKS
import com.getter.search.SearchSourceId.ARCHIVE_VIDEOS
import com.getter.search.SearchSourceId.F_DROID
import com.getter.search.SearchSourceId.GITHUB
import com.getter.search.SearchSourceId.OPEN_LIBRARY
import com.getter.search.SearchSourceId.YOUTUBE
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRankingTest {
    private fun keys(query: String, vararg answers: Pair<SearchSourceId, List<SearchResult>>) =
        mergeResults(query, mapOf(*answers)).map { it.sourceKey }

    @Test
    fun theTitleItselfComesFirst() {
        assertEquals(
            listOf("exact", "words", "other"),
            keys("simple gallery", F_DROID to listOf(
                result(F_DROID, "other", "Photos"),
                result(F_DROID, "words", "Simple Gallery Pro"),
                result(F_DROID, "exact", "Simple Gallery")
            ))
        )
    }

    @Test
    fun aClipThatIsOnlyNamedLikeTheSearchDoesNotBeatYouTube() {
        assertEquals(
            listOf("lesson", "clip"),
            keys("chess", ARCHIVE_VIDEOS to listOf(result(ARCHIVE_VIDEOS, "clip", "Chess")), YOUTUBE to listOf(result(YOUTUBE, "lesson", "Learn chess in 8 minutes")))
        )
    }

    @Test
    fun sourcesTakeTurns() {
        assertEquals(
            listOf("f1", "g1", "f2", "g2"),
            keys(
                "chess",
                F_DROID to listOf(result(F_DROID, "f1", "Chess One", freeMark = FreeMark.OPEN_SOURCE), result(F_DROID, "f2", "Chess Two", freeMark = FreeMark.OPEN_SOURCE)),
                GITHUB to listOf(result(GITHUB, "g1", "chess-a", freeMark = FreeMark.OPEN_SOURCE), result(GITHUB, "g2", "chess-b", freeMark = FreeMark.OPEN_SOURCE))
            )
        )
    }

    @Test
    fun freeBooksComeBeforeUnmarkedOnes() {
        assertEquals(
            listOf("free", "unmarked"),
            keys("chess", ARCHIVE_BOOKS to listOf(
                result(ARCHIVE_BOOKS, "unmarked", "Chess today"),
                result(ARCHIVE_BOOKS, "free", "Chess strategy", freeMark = FreeMark.NOT_IN_COPYRIGHT)
            ))
        )
    }

    @Test
    fun unrelatedArchiveItemsAreDropped() {
        assertEquals(
            listOf("right"),
            keys("chess fever", ARCHIVE_VIDEOS to listOf(result(ARCHIVE_VIDEOS, "wrong", "Fever dream"), result(ARCHIVE_VIDEOS, "right", "Chess Fever (1925)")))
        )
    }

    @Test
    fun wordsFromTheAuthorCount() {
        assertEquals(
            listOf("book"),
            keys("chess lasker", ARCHIVE_BOOKS to listOf(result(ARCHIVE_BOOKS, "book", "Common Sense in Chess", subtitle = "Lasker, Emanuel")))
        )
    }

    @Test
    fun oneBookFoundTwiceIsShownOnce() {
        assertEquals(
            listOf("OL1W"),
            keys(
                "chess",
                OPEN_LIBRARY to listOf(result(OPEN_LIBRARY, "OL1W", "Chess", archiveIds = listOf("chess00capa"))),
                ARCHIVE_BOOKS to listOf(result(ARCHIVE_BOOKS, "chess00capa", "Chess", archiveIds = listOf("chess00capa")))
            )
        )
    }

    @Test
    fun wordsIgnoreCaseAccentsAndPunctuation() {
        assertEquals(listOf("jose", "raul", "l", "ete"), searchWords("José-Raúl, L'été!"))
        assertEquals(listOf("शतरंज", "किताब"), searchWords("शतरंज किताब"))
        assertEquals(listOf("шахматы", "й"), searchWords("Шахматы Й"))
    }
}
