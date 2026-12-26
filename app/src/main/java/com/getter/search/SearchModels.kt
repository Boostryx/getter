package com.getter.search

/** The kinds of file the Search tab looks for. */
enum class SearchCategory { APPS, BOOKS, VIDEOS, MUSIC, PICTURES, TORRENTS }

/** Where results come from. Names are shown as they are, in every language. */
enum class SearchSourceId(val displayName: String, val category: SearchCategory, val isBackup: Boolean = false) {
    F_DROID("F-Droid", SearchCategory.APPS),
    GITHUB("GitHub", SearchCategory.APPS),
    OPEN_LIBRARY("Open Library", SearchCategory.BOOKS),
    ARCHIVE_BOOKS("Internet Archive", SearchCategory.BOOKS),
    ARXIV("arXiv", SearchCategory.BOOKS),
    YOUTUBE("YouTube", SearchCategory.VIDEOS),
    ARCHIVE_VIDEOS("Internet Archive", SearchCategory.VIDEOS),
    SOUNDCLOUD("SoundCloud", SearchCategory.MUSIC),
    ARCHIVE_MUSIC("Internet Archive", SearchCategory.MUSIC),
    COMMONS_SOUNDS("Wikimedia Commons", SearchCategory.MUSIC),
    COMMONS_PICTURES("Wikimedia Commons", SearchCategory.PICTURES),
    /** Allows ten searches a day, so it is asked only when Commons can't answer. */
    OPENVERSE("Openverse", SearchCategory.PICTURES, isBackup = true),
    ARCHIVE_TORRENTS("Internet Archive", SearchCategory.TORRENTS),
    FOSS_TORRENTS("FOSS Torrents", SearchCategory.TORRENTS);

    /** Searched in a list kept on the phone, so its answer doesn't mean there is a connection. */
    val hasOwnList: Boolean get() = this == FOSS_TORRENTS

    /** Its results are web pages for the video tools, which show the qualities to choose from. */
    val needsVideoTools: Boolean get() = this == YOUTUBE || this == SOUNDCLOUD
}

enum class FreeMark { OPEN_SOURCE, FREE_TO_READ, FREE_TO_SHARE, NOT_IN_COPYRIGHT }

data class SearchResult(
    val source: SearchSourceId,
    /** What the source calls it: a package name, "owner/repository", an archive.org identifier or a video id. */
    val sourceKey: String,
    val title: String,
    /** The maker: a book's author, a video's channel, an app's one-line description. */
    val subtitle: String = "",
    val imageUrl: String? = null,
    val pageUrl: String,
    val year: Int? = null,
    val durationSeconds: Int? = null,
    /** What its source says about using it freely; null when it says nothing. */
    val freeMark: FreeMark? = null,
    /** Old enough to be out of copyright in many countries. Only used to order results, never claimed. */
    val isOld: Boolean = false,
    /** Every archive.org copy of a book, best first. */
    val archiveIds: List<String> = emptyList(),
    /** What is in a torrent, when its source says. */
    val contents: SearchCategory? = null,
    /** -1 when the source doesn't say. */
    val sizeBytes: Long = -1L,
    /** What a paper is about, in its authors' words. */
    val summary: String = "",
    /** The files, when the search already told. Otherwise they are looked up when the result is opened. */
    val files: List<SearchFile> = emptyList()
) {
    val id: String get() = "${source.name}:$sourceKey"
    val category: SearchCategory get() = source.category
    val isFree: Boolean get() = freeMark != null || isOld
}

/** One file that can be downloaded for a result. */
data class SearchFile(
    val url: String,
    /** The name it is saved under. */
    val fileName: String,
    /** "EPUB", "1080p", an app's version. */
    val label: String,
    /** Extra words to tell files apart; may be empty. */
    val detail: String = "",
    /** -1 when the source doesn't say. */
    val sizeBytes: Long = -1L,
    val imageUrl: String? = null,
    val pageUrl: String? = null,
    /** For a ZIP: how many tracks are in it. */
    val tracks: Int = 0
)

/** Why a source gave no results. The text for each is chosen where it is shown. */
enum class SearchProblem { BUSY, OFFLINE, BLOCKED, FAILED }

class SearchException(val problem: SearchProblem, cause: Throwable? = null) : Exception(problem.name, cause)

sealed interface SourceState {
    data object Loading : SourceState
    data class Done(val count: Int) : SourceState
    data class Problem(val problem: SearchProblem) : SourceState
}
