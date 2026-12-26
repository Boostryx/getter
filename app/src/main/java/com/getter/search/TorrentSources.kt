package com.getter.search

import android.content.Context
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Torrents of archive.org items whose licence allows sharing. */
internal object ArchiveTorrentsSource {
    suspend fun search(query: String): List<SearchResult> {
        val q = "${ArchiveOrg.titleQuery(query)} AND ${ArchiveOrg.FREE_LICENCE} AND btih:* AND NOT mediatype:(collection OR web)"
        return parseSearch(SearchHttp.get(ArchiveOrg.searchUrl(q)))
    }

    internal fun parseSearch(json: String): List<SearchResult> = ArchiveOrg.parseSearch(json, SearchSourceId.ARCHIVE_TORRENTS).map { item ->
        val id = encodePath(item.sourceKey)
        item.copy(
            // The same item can also be a video or a book in the results. That is another way to get it, not a copy.
            archiveIds = emptyList(),
            durationSeconds = null,
            files = listOf(SearchFile(url = "https://archive.org/download/$id/${id}_archive.torrent", fileName = "${item.title}.torrent", label = "Torrent"))
        )
    }
}

/** Linux systems and other free software. The site has one list of all its torrents, which is searched here. */
internal object FossTorrentsSource {
    private const val LIST_URL = "https://fosstorrents.com/feed/torrents.xml"
    private const val MOST = 40
    private val KEEP_MS = TimeUnit.DAYS.toMillis(1)

    private val lock = Mutex()
    private var read: Pair<Long, List<SearchResult>>? = null

    suspend fun search(context: Context, query: String): List<SearchResult> = matching(all(context), query)

    internal fun matching(torrents: List<SearchResult>, query: String): List<SearchResult> {
        val words = searchWords(query)
        if (words.isEmpty()) return emptyList()
        return torrents.map { it to searchWords(it.title) }
            .filter { (_, title) -> words.all { word -> title.any { it.startsWith(word) } } }
            // "Ubuntu 26.10" before "Rescuezilla - Ubuntu".
            .sortedBy { (_, title) -> title.take(words.size) != words }
            .map { it.first }
            .take(MOST)
    }

    /** The list, asked for once a day. Without a connection an older one is still good. */
    private suspend fun all(context: Context): List<SearchResult> = lock.withLock {
        withContext(Dispatchers.IO) {
            val file = File(context.cacheDir, "foss-torrents.xml")
            val saved = file.lastModified()
            if (saved == 0L || System.currentTimeMillis() - saved !in 0..KEEP_MS) {
                try {
                    val list = SearchHttp.get(LIST_URL, accept = "application/rss+xml")
                    val torrents = parse(list)
                    if (torrents.isEmpty()) throw SearchException(SearchProblem.FAILED)
                    try {
                        file.writeText(list)
                    } catch (_: IOException) {
                        file.delete()
                    }
                    read = file.lastModified() to torrents
                    return@withContext torrents
                } catch (e: SearchException) {
                    if (saved == 0L) throw e
                }
            }
            read?.takeIf { it.first == saved }?.second ?: parse(file.readText()).also { read = saved to it }
        }
    }

    internal fun parse(xml: String): List<SearchResult> = xmlElements(xml, "item").mapNotNull { item ->
        val link = item.childText("link")?.takeIf { it.startsWith("https://") && it.endsWith(".torrent") } ?: return@mapNotNull null
        val title = item.childText("title") ?: return@mapNotNull null
        SearchResult(
            source = SearchSourceId.FOSS_TORRENTS,
            sourceKey = link,
            title = title,
            pageUrl = "https://fosstorrents.com/",
            // "Wed, 11 Mar 2026 18:44:05 -0300"
            year = item.childText("pubDate")?.split(' ')?.getOrNull(3)?.toIntOrNull(),
            freeMark = FreeMark.OPEN_SOURCE,
            files = listOf(SearchFile(url = link, fileName = "$title.torrent", label = "Torrent"))
        )
    }
}
