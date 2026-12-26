package com.getter.ui.search

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.getter.core.MdmFileUtils
import com.getter.core.tr
import com.getter.search.FreeMark
import com.getter.search.SearchCategory
import com.getter.search.SearchFile
import com.getter.search.SearchProblem
import com.getter.search.SearchResult
import com.getter.search.SearchSource
import com.getter.search.SearchState
import com.getter.search.SourceState
import com.getter.search.added.AddedSource
import java.util.Locale

internal fun SearchCategory.label(): String = when (this) {
    SearchCategory.APPS -> tr("Apps")
    SearchCategory.BOOKS -> tr("Books")
    SearchCategory.VIDEOS -> tr("Videos")
    SearchCategory.MUSIC -> tr("Music")
    SearchCategory.PICTURES -> tr("Pictures")
    SearchCategory.TORRENTS -> tr("Torrents")
}

internal val SearchCategory.icon: ImageVector
    get() = when (this) {
        SearchCategory.APPS -> Icons.Filled.Apps
        SearchCategory.BOOKS -> Icons.AutoMirrored.Filled.MenuBook
        SearchCategory.VIDEOS -> Icons.Filled.Movie
        SearchCategory.MUSIC -> Icons.Filled.MusicNote
        SearchCategory.PICTURES -> Icons.Filled.Image
        SearchCategory.TORRENTS -> Icons.Filled.Hub
    }

/** The same in light and dark themes: strong enough for both backgrounds. */
internal val SearchCategory.color: Color
    get() = when (this) {
        SearchCategory.APPS -> Color(0xFF3FA45B)
        SearchCategory.BOOKS -> Color(0xFFD98A2B)
        SearchCategory.VIDEOS -> Color(0xFFE0625F)
        SearchCategory.MUSIC -> Color(0xFF8E7BEA)
        SearchCategory.PICTURES -> Color(0xFFDB6C9E)
        SearchCategory.TORRENTS -> Color(0xFF2FA58A)
    }

internal fun FreeMark.label(): String = when (this) {
    FreeMark.OPEN_SOURCE -> tr("Open source")
    FreeMark.FREE_TO_READ -> tr("Free to read")
    FreeMark.FREE_TO_SHARE -> tr("Free to share")
    FreeMark.NOT_IN_COPYRIGHT -> tr("Not in copyright")
}

internal fun problemText(source: SearchSource, problem: SearchProblem): String = problemText(source.displayName, source is AddedSource, problem)

internal fun problemText(name: String, isAdded: Boolean, problem: SearchProblem): String = when (problem) {
    SearchProblem.BUSY -> tr("{0} is busy. Try again in a minute.", name)
    SearchProblem.OFFLINE ->
        if (isAdded) tr("Couldn't reach {0}. It may be down, or blocked on your network.", name)
        else tr("Couldn't reach {0}. Check your connection.", name)
    SearchProblem.BLOCKED -> tr("{0} refused the request. Your network may be blocking it.", name)
    SearchProblem.FAILED -> tr("{0} didn't answer.", name)
    SearchProblem.HUMAN_CHECK -> tr("{0} wants to see that you're human first.", name)
}

private fun outcomesOf(state: SearchState, category: SearchCategory?) =
    state.sources.filterKeys { category == null || it.category == category }

/** True when no site answered, so nothing is known about the search itself. */
internal fun noneAnswered(state: SearchState, category: SearchCategory?): Boolean =
    outcomesOf(state, category).filterKeys { !it.hasOwnList }.values.all { it is SourceState.Problem }

private const val MOST_PROBLEMS = 3

/** One line per source that failed, or a single one for many, or when the connection is the likely cause of them all. */
internal fun problemsOf(state: SearchState, category: SearchCategory?): List<String> {
    val failed = outcomesOf(state, category).mapNotNull { (source, outcome) -> (outcome as? SourceState.Problem)?.let { source to it.problem } }
    if (noneAnswered(state, category) && failed.all { (_, problem) -> problem == SearchProblem.OFFLINE || problem == SearchProblem.FAILED }) {
        return listOf(tr("Check your connection and try again."))
    }
    // A site searched for two categories is named once.
    val lines = failed.map { (source, problem) -> problemText(source, problem) }.distinct()
    if (lines.size <= MOST_PROBLEMS) return lines
    val names = failed.map { (source, _) -> source.displayName }.distinct()
    return listOf(tr("{0} sources gave no answer: {1}", names.size, names.joinToString(", ")))
}

/** The sites that showed a check, with the page to do it on. */
internal fun checksOf(state: SearchState, category: SearchCategory?): Map<SearchSource, SiteCheck> =
    outcomesOf(state, category).mapNotNull { (source, outcome) ->
        (outcome as? SourceState.Problem)?.page?.let { source to SiteCheck(source.displayName, it) }
    }.toMap()

internal fun fileLabel(file: SearchFile): String = if (file.tracks > 0) tr("All {0} tracks", file.tracks) else file.label

/** What helps to choose between files, or an empty text. */
internal fun fileHint(file: SearchFile): String = when {
    file.tracks > 0 -> tr("In one ZIP file")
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

private fun seedersText(seeders: Int): String = if (seeders == 1) tr("1 seeder") else tr("{0} seeders", seeders)

/** The second line of a row: who made it, or for a torrent what is in it. */
internal fun rowSubtitle(result: SearchResult): String = if (result.category != SearchCategory.TORRENTS) result.subtitle else listOfNotNull(
    result.contents?.label(),
    result.sizeBytes.takeIf { it > 0 }?.let { MdmFileUtils.formatByteCount(it) }
).joinToString(" · ")

/** The last line of a row: "3:10 · SoundCloud", "2026 · FOSS Torrents" or "41 seeders · LinuxTracker" */
internal fun rowSource(result: SearchResult): String = listOfNotNull(
    result.durationSeconds?.let(::durationText),
    result.seeders?.let(::seedersText) ?: result.year?.toString()?.takeIf { result.category == SearchCategory.TORRENTS },
    result.site.ifEmpty { result.source.displayName }
).joinToString(" · ")

/** The same for an opened torrent, which has room for all of it. */
internal fun torrentFacts(result: SearchResult): String =
    listOfNotNull(rowSubtitle(result).ifEmpty { null }, result.seeders?.let(::seedersText), result.year?.toString()).joinToString(" · ")

/** "J. R. Capablanca, 1921" */
internal fun makerAndYear(result: SearchResult): String =
    listOfNotNull(result.subtitle.ifBlank { null }, result.year?.toString()).joinToString(", ")
