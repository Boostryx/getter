package com.getter.search

import com.getter.search.added.AddedSource
import java.text.Normalizer
import java.util.Locale

/**
 * Puts the answers of several sources into one list: titles that match best first, then what is marked as free
 * to share, and the sources taking turns so that none pushes the others down. Copies of one archive.org item
 * that two sources found are shown once, and so are copies of one torrent.
 */
internal fun mergeResults(query: String, bySource: Map<SearchSource, List<SearchResult>>): List<SearchResult> {
    val words = searchWords(query)
    val seenItems = HashSet<String>()
    val seenArchiveIds = HashSet<String>()
    val seenTorrents = HashSet<String>()
    val added = bySource.keys.filterIsInstance<AddedSource>().sortedBy { it.displayName }
    return (SearchSourceId.entries + added).flatMap { source ->
        bySource[source].orEmpty()
            .map { Ranked(it, titleMatch(it, words)) }
            .filter { it.match < NO_MATCH || source in TRUSTED_MATCHES }
            // Stable, so equally good results keep the order their source gave them.
            .sortedWith(compareBy({ it.match }, { !it.result.isFree }, { -(it.result.seeders ?: 0) }))
            .mapIndexed { place, ranked -> ranked.copy(turn = if (source == SearchSourceId.ARXIV) place * PAPER_TURNS + 2 else place) }
    }
        .sortedWith(compareBy({ it.match }, { !it.countsAsFree }, { it.turn }))
        .map { it.result }
        .filter { result ->
            val isNew = seenItems.add(result.id) && result.archiveIds.none { it in seenArchiveIds }
            if (isNew) seenArchiveIds.addAll(result.archiveIds)
            // An added source's results are known by the hash of the torrent, when there is one.
            isNew && (result.source !is AddedSource || seenTorrents.add(result.sourceKey))
        }
}

private data class Ranked(val result: SearchResult, val match: Int, val turn: Int = 0) {
    // These rarely say what is free to share, so their results aren't held back for it.
    val countsAsFree: Boolean get() = result.isFree || result.source.needsVideoTools || result.source is AddedSource
}

private const val NO_MATCH = 3

/** Most people look for books, so a paper comes up only every few turns, unless its title is exactly the search. */
private const val PAPER_TURNS = 3

/** Sources that look further than the title, so a result without the words can still be the right one. */
private val TRUSTED_MATCHES = setOf<SearchSource>(
    SearchSourceId.F_DROID, SearchSourceId.GITHUB, SearchSourceId.YOUTUBE, SearchSourceId.OPEN_LIBRARY,
    SearchSourceId.SOUNDCLOUD, SearchSourceId.COMMONS_SOUNDS, SearchSourceId.COMMONS_PICTURES
)

/** Where a title that is exactly the search tells the right result: apps and books have one name, videos don't. */
private val EXACT_NAMES = setOf<SearchSource>(SearchSourceId.F_DROID, SearchSourceId.OPEN_LIBRARY, SearchSourceId.ARCHIVE_BOOKS, SearchSourceId.ARXIV)

/** 0: the title is what was searched for. 1: it has every word. 2: title and maker have them together. 3: neither. */
private fun titleMatch(result: SearchResult, words: List<String>): Int {
    val title = searchWords(result.title)
    return when {
        words.isEmpty() -> 1
        title == words && result.source in EXACT_NAMES -> 0
        // A short list of programs: one named there is what was meant, not a talk about it.
        result.source == SearchSourceId.FOSS_TORRENTS && title.containsAll(words) -> 0
        words.all { word -> title.any { it.startsWith(word) } } -> 1
        words.all { word -> (title + searchWords(result.subtitle)).any { it.startsWith(word) } } -> 2
        else -> NO_MATCH
    }
}

private val accents = Regex("""\p{Mn}+""")
private val notInWords = Regex("""[^\p{L}\p{M}\p{N}]+""")

/** Lower-case words without punctuation or accents. */
internal fun searchWords(text: String): List<String> =
    text.split(notInWords).map { word ->
        // Only accents on Latin letters: in Hindi and others the marks are part of the word.
        val plain = Normalizer.normalize(word, Normalizer.Form.NFD).replace(accents, "")
        (if (plain.all { it.code < 0x250 }) plain else word).lowercase(Locale.ROOT)
    }.filter { it.isNotEmpty() }
