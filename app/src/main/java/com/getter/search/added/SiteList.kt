package com.getter.search.added

import android.content.Context
import com.getter.search.SearchException
import com.getter.search.SearchProblem
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** What a site is mostly for. */
enum class SiteTopic { ANIME, VIDEOS, MUSIC, BOOKS, APPS, GAMES }

/** A site that can be added with one tap. */
internal class ListedSite(val id: String, val file: SiteFile, val text: String) {
    val key: String get() = AddedSources.keyOf(file)
    val link: String get() = SiteList.linkOf(id)
}

/**
 * The torrent sites that need no account, as the Jackett project on GitHub names them, with their files.
 * Fetched when somebody opens the list; none of it comes with the app.
 */
internal object SiteList {
    const val PAGE = "https://github.com/Jackett/Jackett/tree/master/src/Jackett.Common/Definitions"
    private const val RAW = "https://raw.githubusercontent.com/Jackett/Jackett/master/"
    private const val CACHE_FILE = "search-site-list.json"
    private const val AT_ONCE = 8

    /** With more than this, the connection is gone, and waiting for the rest would take minutes. */
    private const val MOST_FAILED = 15
    private val KEEP_MS = TimeUnit.DAYS.toMillis(3)

    fun linkOf(id: String): String = RAW + "src/Jackett.Common/Definitions/$id.yml"

    /** [onProgress] gets a number from 0 to 1 while the files are fetched. */
    suspend fun load(context: Context, onProgress: (Float) -> Unit): List<ListedSite> = withContext(Dispatchers.Default) {
        val saved = File(context.cacheDir, CACHE_FILE)
        val isNew = System.currentTimeMillis() - saved.lastModified() in 0..KEEP_MS
        val texts = (if (isNew) read(saved) else null) ?: try {
            val fetched = fetch(SiteHttp::askAnyway, onProgress)
            if (fetched.isComplete) write(saved, fetched.texts)
            // Without some files, the older ones help out, and the next time everything is fetched again.
            if (fetched.isComplete) fetched.texts else read(saved).orEmpty() + fetched.texts
        } catch (e: SearchException) {
            // An older list is better than none.
            read(saved) ?: throw e
        }
        texts.map { (id, text) -> async { SiteFile.read(text)?.let { ListedSite(id, it, text) } } }.awaitAll()
            .filterNotNull().filter { it.file.isOpen }.distinctBy { it.key }.sortedBy { it.file.name.lowercase() }
    }

    internal class Fetched(val texts: Map<String, String>, val isComplete: Boolean)

    /** On a weak connection, a few of the many small requests may fail. The rest of the list is still shown. */
    internal suspend fun fetch(ask: Ask, onProgress: (Float) -> Unit): Fetched = coroutineScope {
        val sites = namesIn(textAt(RAW + "README.md", ask) ?: throw SearchException(SearchProblem.FAILED))
        val done = AtomicInteger()
        val failed = AtomicInteger()
        val turn = Semaphore(AT_ONCE)
        val answers = sites.map { names ->
            async {
                val found = turn.withPermit {
                    try {
                        // Some sites are part of Jackett's program and have no file.
                        names.firstNotNullOfOrNull { name -> textAt(linkOf(name), ask)?.let { name to it } }
                    } catch (e: SearchException) {
                        if (failed.incrementAndGet() > MOST_FAILED) throw e
                        null
                    }
                }
                onProgress(done.incrementAndGet().toFloat() / sites.size)
                found
            }
        }.awaitAll().filterNotNull().toMap()
        Fetched(answers.ifEmpty { throw SearchException(SearchProblem.FAILED) }, isComplete = failed.get() == 0)
    }

    /** Null when there is no such file. */
    private suspend fun textAt(link: String, ask: Ask): String? {
        val answer = try {
            ask(SiteRequest(link))
        } catch (_: SearchException) {
            ask(SiteRequest(link))
        }
        return when (answer.status) {
            in 200..299 -> answer.body
            404 -> null
            else -> throw SearchException(SiteHttp.problemOf(answer))
        }
    }

    /** What the file of each public site may be called: "The Pirate Bay" has thepiratebay.yml, "RuTracker.RU" rutracker-ru.yml. */
    internal fun namesIn(readme: String): List<List<String>> = readme
        .substringAfter("Supported Public Trackers", "").substringBefore("</details>").lines()
        .map { it.trim() }.filter { it.startsWith("* ") }
        .map { line -> line.drop(2).substringBefore(" (").substringBefore(" [").trim().replace('Ø', '0').lowercase() }
        .map { name ->
            listOf(name, name.replace('.', '-').replace(' ', '-'), name.replace("-", ""), name.substringBeforeLast('.'))
                .map { it.filter { letter -> letter in 'a'..'z' || letter in '0'..'9' || letter == '-' } }
                .filter { it.isNotEmpty() }.distinct()
        }
        .filter { it.isNotEmpty() }

    private fun read(file: File): Map<String, String>? = try {
        JSONObject(file.readText()).let { saved -> saved.keys().asSequence().associateWith { saved.getString(it) } }.ifEmpty { null }
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    private fun write(file: File, texts: Map<String, String>) {
        try {
            file.writeText(JSONObject(texts).toString())
        } catch (_: IOException) {
            file.delete()
        }
    }
}
