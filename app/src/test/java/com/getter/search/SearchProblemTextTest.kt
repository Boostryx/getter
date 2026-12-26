package com.getter.search

import com.getter.search.added.AddedSource
import com.getter.ui.search.SiteCheck
import com.getter.ui.search.checksOf
import com.getter.ui.search.noneAnswered
import com.getter.ui.search.problemsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchProblemTextTest {
    private fun state(vararg sources: Pair<SearchSource, SourceState>) = SearchState(query = "chess", sources = mapOf(*sources))
    private fun problem(problem: SearchProblem) = SourceState.Problem(problem)

    @Test
    fun oneLineWhenNothingAnswers() {
        val state = state(SearchSourceId.F_DROID to problem(SearchProblem.OFFLINE), SearchSourceId.YOUTUBE to problem(SearchProblem.FAILED))
        assertTrue(noneAnswered(state, null))
        assertEquals(listOf("Check your connection and try again."), problemsOf(state, null))
    }

    @Test
    fun aListKeptOnThePhoneIsNoSignOfAConnection() {
        val state = state(SearchSourceId.ARCHIVE_TORRENTS to problem(SearchProblem.OFFLINE), SearchSourceId.FOSS_TORRENTS to SourceState.Done(0))
        assertTrue(noneAnswered(state, SearchCategory.TORRENTS))
        assertEquals(listOf("Check your connection and try again."), problemsOf(state, null))
    }

    @Test
    fun aBusySourceIsNamedWhileOthersAnswer() {
        val state = state(SearchSourceId.F_DROID to SourceState.Done(3), SearchSourceId.GITHUB to problem(SearchProblem.BUSY))
        assertFalse(noneAnswered(state, SearchCategory.APPS))
        assertEquals(listOf("GitHub is busy. Try again in a minute."), problemsOf(state, SearchCategory.APPS))
        assertTrue(problemsOf(state(SearchSourceId.F_DROID to SourceState.Done(0)), null).isEmpty())
    }

    @Test
    fun manyProblemsTakeOneLine() {
        val added = (1..4).map { AddedSource("site:$it", "Site $it", isServer = false) to problem(SearchProblem.OFFLINE) }
        val state = state(SearchSourceId.F_DROID to SourceState.Done(3), *added.toTypedArray())
        assertEquals(listOf("4 sources gave no answer: Site 1, Site 2, Site 3, Site 4"), problemsOf(state, null))
        val two = state(SearchSourceId.F_DROID to SourceState.Done(3), added[0], added[1].first to problem(SearchProblem.HUMAN_CHECK))
        assertEquals(
            listOf("Couldn't reach Site 1. It may be down, or blocked on your network.", "Site 2 wants to see that you're human first."),
            problemsOf(two, null)
        )
    }

    @Test
    fun offersOnlyChecksThatHaveAPage() {
        val site = AddedSource("site:1", "Site 1", isServer = false)
        val state = state(
            SearchSourceId.F_DROID to SourceState.Done(3),
            site to SourceState.Problem(SearchProblem.HUMAN_CHECK, "https://example.org/find"),
            AddedSource("server:1", "Jackett", isServer = true) to problem(SearchProblem.HUMAN_CHECK)
        )
        assertEquals(mapOf<SearchSource, SiteCheck>(site to SiteCheck("Site 1", "https://example.org/find")), checksOf(state, null))
        assertTrue(checksOf(state, SearchCategory.BOOKS).isEmpty())
    }
}
