package com.getter.search

import com.getter.ui.search.noneAnswered
import com.getter.ui.search.problemsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchProblemTextTest {
    private fun state(vararg sources: Pair<SearchSourceId, SourceState>) = SearchState(query = "chess", sources = mapOf(*sources))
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
}
