package com.getter.search.added

import android.content.Context
import com.getter.search.SearchCategory
import com.getter.search.SearchException
import com.getter.search.SearchFile
import com.getter.search.SearchProblem
import com.getter.search.SearchResult
import com.getter.search.SearchSource
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/** A torrent site or a search server that the user added. */
data class AddedSource(
    override val key: String,
    override val displayName: String,
    /** True for a Jackett or Prowlarr server, false for a site file. */
    val isServer: Boolean,
    /** The server, or the link the site file came from; empty for a file opened from the phone. */
    val link: String = "",
    val apiKey: String = "",
    /** Which of the site's addresses answered last. */
    val address: String = "",
    val isOn: Boolean = true,
    /** When the site file was last checked for a newer one. */
    val checkedAt: Long = 0L
) : SearchSource {
    override val category: SearchCategory get() = SearchCategory.TORRENTS
}

/** The sources people added, kept only on this phone. */
object AddedSources {
    private const val PREFS_NAME = "getter_search_sources"
    private const val KEY = "sources"
    private const val HINT_KEY = "hintHidden"
    private const val FOLDER = "search-sources"
    private const val SEARCH_LIMIT_MS = 40_000L
    private const val MOST_ADDRESSES = 3
    private val UPDATE_EVERY_MS = TimeUnit.DAYS.toMillis(3)

    private val _items = MutableStateFlow<List<AddedSource>>(emptyList())
    val items: StateFlow<List<AddedSource>> = _items.asStateFlow()
    private val siteFiles = ConcurrentHashMap<String, SiteFile>()
    private var loaded = false

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = prefs(context).getString(KEY, null) ?: return
        _items.value = runCatching { fromJson(saved) }.getOrDefault(emptyList())
    }

    /** The card on the start page that tells people about adding sources. */
    fun isHintHidden(context: Context): Boolean = prefs(context).getBoolean(HINT_KEY, false)
    fun hideHint(context: Context) = prefs(context).edit().putBoolean(HINT_KEY, true).apply()

    /** Adds a source, or replaces the one that is the same site. */
    @Synchronized
    internal fun add(context: Context, source: AddedSource, siteFile: String?) {
        load(context)
        if (siteFile != null) fileOf(context, source.key).apply { parentFile?.mkdirs() }.writeText(siteFile)
        siteFiles.remove(source.key)
        save(context, _items.value.filterNot { it.key == source.key } + source)
    }

    /** The site's file as it is saved, for a backup. */
    internal fun siteFileText(context: Context, source: AddedSource): String? =
        if (source.isServer) null else runCatching { fileOf(context, source.key).readText() }.getOrNull()

    /** Adds a source from a backup. False when its site file is not usable. */
    internal fun restore(context: Context, source: AddedSource, siteFile: String?): Boolean {
        if (!source.isServer) {
            val file = siteFile?.let { SiteFile.read(it) } ?: return false
            if (keyOf(file) != source.key) return false
        }
        add(context, source, if (source.isServer) null else siteFile)
        return true
    }

    @Synchronized
    fun setOn(context: Context, source: AddedSource, isOn: Boolean) = change(context, source.key) { it.copy(isOn = isOn) }

    @Synchronized
    fun remove(context: Context, source: AddedSource) {
        load(context)
        save(context, _items.value.filterNot { it.key == source.key })
        siteFiles.remove(source.key)
        fileOf(context, source.key).delete()
    }

    @Synchronized
    private fun change(context: Context, key: String, change: (AddedSource) -> AddedSource) {
        load(context)
        save(context, _items.value.map { if (it.key == key) change(it) else it })
    }

    internal suspend fun search(context: Context, source: AddedSource, query: String): List<SearchResult> =
        withTimeoutOrNull(SEARCH_LIMIT_MS) {
            if (source.isServer) {
                try {
                    SearchServer.search(source, source.link, source.apiKey, query)
                } catch (e: SearchServer.KeyNeeded) {
                    throw SearchException(SearchProblem.BLOCKED, e)
                }
            } else {
                val file = siteFile(context, source)
                val (address, results) = searchSite(context, file, source, query, source.address)
                if (address != source.address) change(context, source.key) { it.copy(address = address) }
                results
            }
        } ?: throw SearchException(SearchProblem.FAILED)

    /** Tries the site's addresses, starting with [first], until one answers. Returns that one with its results. */
    internal suspend fun searchSite(context: Context, file: SiteFile, source: SearchSource, query: String, first: String): Pair<String, List<SearchResult>> {
        val asker = SiteAsker(context)
        var problem: SearchException? = null
        for (address in (listOf(first).filter { it in file.addresses } + file.addresses).distinct().take(MOST_ADDRESSES)) {
            try {
                return address to file.search(source, query, address, asker::ask)
            } catch (e: SearchException) {
                // A check for humans says more than a mirror that is gone.
                if (problem?.problem != SearchProblem.HUMAN_CHECK) problem = e
            }
        }
        throw problem ?: SearchException(SearchProblem.FAILED)
    }

    /** The torrent of a result whose link is on another page. */
    internal suspend fun filesOf(context: Context, result: SearchResult): List<SearchFile> {
        val source = result.source as? AddedSource ?: return emptyList()
        val link = result.linkPage ?: return emptyList()
        val torrent = if (source.isServer) SearchServer.torrentBehind(link)
        else siteFile(context, source).let { it.torrentBehind(link, result.title, source.address.ifEmpty { it.addresses.first() }, SiteAsker(context)::ask) }
        return listOfNotNull(torrent?.let { torrentFile(it, result.title) })
    }

    private suspend fun siteFile(context: Context, source: AddedSource): SiteFile = siteFiles[source.key] ?: withContext(Dispatchers.IO) {
        val text = try {
            fileOf(context, source.key).readText()
        } catch (e: IOException) {
            throw SearchException(SearchProblem.FAILED, e)
        }
        (SiteFile.read(text) ?: throw SearchException(SearchProblem.FAILED)).also { siteFiles[source.key] = it }
    }

    /** Sites change, and their files with them. Gets newer ones from where they came from, every few days. */
    internal suspend fun updateOld(context: Context) {
        val now = System.currentTimeMillis()
        for (source in _items.value) {
            if (source.isServer || source.link.isEmpty() || !source.isOn || now - source.checkedAt in 0..UPDATE_EVERY_MS) continue
            update(context, source)
        }
    }

    /** False when there was nothing usable at its link; the old file is kept then. */
    internal suspend fun update(context: Context, source: AddedSource): Boolean {
        val text = try {
            SiteHttp.ask(SiteRequest(source.link)).body
        } catch (_: SearchException) {
            return false
        }
        val file = SiteFile.read(text) ?: return false
        if (keyOf(file) != source.key) return false
        withContext(Dispatchers.IO) { replaceFile(context, source.key, text) }
        return true
    }

    @Synchronized
    private fun replaceFile(context: Context, key: String, text: String) {
        // It may have been removed in the meantime.
        if (_items.value.none { it.key == key }) return
        fileOf(context, key).writeText(text)
        siteFiles.remove(key)
        change(context, key) { it.copy(checkedAt = System.currentTimeMillis()) }
    }

    internal fun keyOf(file: SiteFile): String = "site:" + file.id.lowercase()

    private fun fileOf(context: Context, key: String): File =
        File(File(context.filesDir, FOLDER), key.removePrefix("site:").replace(Regex("[^a-z0-9_-]"), "_").take(80) + ".yml")

    private fun save(context: Context, items: List<AddedSource>) {
        val sorted = items.sortedBy { it.displayName.lowercase() }
        _items.value = sorted
        prefs(context).edit().putString(KEY, toJson(sorted)).apply()
    }

    internal fun toJson(items: List<AddedSource>): String = JSONArray(
        items.map {
            JSONObject().put("key", it.key).put("name", it.displayName).put("server", it.isServer).put("link", it.link)
                .put("apiKey", it.apiKey).put("address", it.address).put("on", it.isOn).put("checkedAt", it.checkedAt)
        }
    ).toString()

    internal fun fromJson(json: String): List<AddedSource> {
        val saved = JSONArray(json)
        return (0 until saved.length()).mapNotNull { saved.optJSONObject(it) }.map {
            AddedSource(
                key = it.getString("key"),
                displayName = it.getString("name"),
                isServer = it.optBoolean("server"),
                link = it.optString("link"),
                apiKey = it.optString("apiKey"),
                address = it.optString("address"),
                isOn = it.optBoolean("on", true),
                checkedAt = it.optLong("checkedAt")
            )
        }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
