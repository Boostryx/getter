package com.getter.ui.search

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Movie
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.getter.core.tr
import com.getter.search.FreeMark
import com.getter.search.SearchCategory
import com.getter.search.SearchFile
import com.getter.search.SearchProblem
import com.getter.search.SearchResult
import com.getter.search.SearchSourceId
import com.getter.search.SearchState
import com.getter.search.SourceState
import java.util.Locale

internal fun SearchCategory.label(): String = when (this) {
    SearchCategory.APPS -> tr("Apps")
    SearchCategory.BOOKS -> tr("Books")
    SearchCategory.VIDEOS -> tr("Videos")
}

internal val SearchCategory.icon: ImageVector
    get() = when (this) {
        SearchCategory.APPS -> Icons.Filled.Apps
        SearchCategory.BOOKS -> Icons.AutoMirrored.Filled.MenuBook
        SearchCategory.VIDEOS -> Icons.Filled.Movie
    }

/** The same in light and dark themes: strong enough for both backgrounds. */
internal val SearchCategory.color: Color
    get() = when (this) {
        SearchCategory.APPS -> Color(0xFF3FA45B)
        SearchCategory.BOOKS -> Color(0xFFD98A2B)
        SearchCategory.VIDEOS -> Color(0xFFE0625F)
    }

internal fun FreeMark.label(): String = when (this) {
    FreeMark.OPEN_SOURCE -> tr("Open source")
    FreeMark.FREE_TO_READ -> tr("Free to read")
    FreeMark.FREE_TO_SHARE -> tr("Free to share")
    FreeMark.NOT_IN_COPYRIGHT -> tr("Not in copyright")
}

internal fun problemText(source: SearchSourceId, problem: SearchProblem): String = when (problem) {
    SearchProblem.BUSY -> tr("{0} is busy. Try again in a minute.", source.displayName)
    SearchProblem.OFFLINE -> tr("Couldn't reach {0}. Check your connection.", source.displayName)
    SearchProblem.BLOCKED -> tr("{0} refused the request. Your network may be blocking it.", source.displayName)
    SearchProblem.FAILED -> tr("{0} didn't answer.", source.displayName)
}

private fun outcomesOf(state: SearchState, category: SearchCategory?) =
    state.sources.filterKeys { category == null || it.category == category }

/** True when no source answered, so nothing is known about the search itself. */
internal fun noneAnswered(state: SearchState, category: SearchCategory?): Boolean =
    outcomesOf(state, category).values.all { it is SourceState.Problem }

/** One line per source that failed, or a single one when the connection is the likely cause of them all. */
internal fun problemsOf(state: SearchState, category: SearchCategory?): List<String> {
    val failed = outcomesOf(state, category).mapNotNull { (source, outcome) -> (outcome as? SourceState.Problem)?.let { source to it.problem } }
    if (noneAnswered(state, category) && failed.all { (_, problem) -> problem == SearchProblem.OFFLINE || problem == SearchProblem.FAILED }) {
        return listOf(tr("Check your connection and try again."))
    }
    // A site searched for two categories is named once.
    return failed.map { (source, problem) -> problemText(source, problem) }.distinct()
}

/** What helps to choose between files, or an empty text. */
internal fun fileHint(file: SearchFile): String = when {
    file.detail.isNotBlank() -> file.detail
    file.label == "EPUB" -> tr("Best for phones")
    file.label == "PDF" -> tr("Looks like the printed book")
    else -> ""
}

internal fun durationText(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = seconds / 60 % 60
    return if (hours > 0) "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds % 60)
    else "%d:%02d".format(Locale.ROOT, minutes, seconds % 60)
}

/** "J. R. Capablanca, 1921" */
internal fun makerAndYear(result: SearchResult): String =
    listOfNotNull(result.subtitle.ifBlank { null }, result.year?.toString()).joinToString(", ")
