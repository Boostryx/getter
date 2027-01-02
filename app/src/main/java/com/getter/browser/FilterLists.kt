package com.getter.browser

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import com.getter.core.NetworkConnectionFactory
import com.getter.core.NetworkMonitor
import com.getter.core.UserPreferencesManager
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** A list of ad and tracker domains on the internet. */
data class FilterList(
    val id: String,
    val name: String,
    val url: String,
    /** What it is good for; empty for a list the person added. */
    val about: String = "",
    /** Lists of one family contain each other, so only one of them is on. */
    val family: String? = null,
    /** Only has ads. The other lists also have domains that people open on purpose, such as download servers. */
    val isGentle: Boolean = false,
    /** A copy that comes with the app, so the list works without a download. */
    val asset: String? = null
) {
    val isAdded: Boolean get() = about.isEmpty()
}

/** FINE: on no list. STRONG_LIST: only on a list that also has domains people open on purpose. */
enum class HostVerdict { FINE, STRONG_LIST, AD }

interface BlockedHosts {
    /** Goes up when the lists change, so remembered answers can be dropped. */
    val version: Int
    fun judge(host: String): HostVerdict
}

enum class FilterListProblem { NO_CONNECTION, WEB_PAGE, NO_DOMAINS }

data class FilterListState(
    val list: FilterList,
    val isOn: Boolean,
    val domains: Int = 0,
    val updatedAt: Long = 0L,
    val isUpdating: Boolean = false,
    val problem: FilterListProblem? = null
)

/** The filter lists of the browser's ad blocker. They work on top of the rules built into [AdBlockEngine]. */
object FilterLists : BlockedHosts {
    private const val TAG = "FilterLists"
    private const val OLD_FILE = "adblock_dynamic_hosts.txt"
    private const val CHOICE_VERSION = 2
    private const val MOST_BYTES = 100L * 1024 * 1024
    private val refreshAfterMs = TimeUnit.DAYS.toMillis(7)

    private const val HAGEZI = "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard"

    /** On for everyone, until they switch it off. */
    private val popupAds = FilterList(
        "hagezi-popupads", "HaGeZi Pop-Up Ads", "$HAGEZI/popupads-onlydomains.txt", "Pop-ups and redirects. Hardly ever breaks a site.",
        isGentle = true, asset = "filters/popup_ads.txt"
    )

    private val oisdSmall =
        FilterList("oisd-small", "OISD Small", "https://small.oisd.nl/domainswild2", "Common ads. Hardly ever breaks a site.", "oisd", isGentle = true)

    val catalog = listOf(
        popupAds,
        oisdSmall,
        FilterList("oisd-big", "OISD Big", "https://big.oisd.nl/domainswild2", "Ads, trackers and harmful sites.", "oisd"),
        FilterList("hagezi-light", "HaGeZi Light", "$HAGEZI/light-onlydomains.txt", "Ads and trackers. Hardly ever breaks a site.", "hagezi", isGentle = true),
        FilterList("hagezi-normal", "HaGeZi Normal", "$HAGEZI/multi-onlydomains.txt", "Ads, trackers and harmful sites.", "hagezi"),
        FilterList("hagezi-pro", "HaGeZi Pro", "$HAGEZI/pro-onlydomains.txt", "Strong. Now and then a site needs to be allowed.", "hagezi"),
        FilterList("hagezi-pro-plus", "HaGeZi Pro++", "$HAGEZI/pro.plus-onlydomains.txt", "Very strong. Some sites may stop working.", "hagezi"),
        FilterList("adguard", "AdGuard DNS", "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt", "Ads and trackers, from the makers of AdGuard."),
        FilterList("stevenblack", "StevenBlack", "https://cdn.jsdelivr.net/gh/StevenBlack/hosts@master/hosts", "Several well-known lists in one.")
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val changes = Mutex()
    private var folder: File? = null

    @Volatile
    private var isLoaded = false

    private val _items = MutableStateFlow(catalog.map { FilterListState(it, isOn = false) })
    val items: StateFlow<List<FilterListState>> = _items.asStateFlow()

    private val rules = HashMap<String, FilterRules>()
    private var assets: AssetManager? = null

    private class Active(val gentle: List<FilterRules>, val strong: List<FilterRules>)

    @Volatile
    private var active = Active(emptyList(), emptyList())

    @Volatile
    override var version = 0
        private set

    override fun judge(host: String): HostVerdict {
        val lists = active
        val hashes = FilterRules.hashesOf(host)
        return when {
            lists.gentle.any { it.blocks(hashes) } -> HostVerdict.AD
            lists.strong.any { it.blocks(hashes) } -> HostVerdict.STRONG_LIST
            else -> HostVerdict.FINE
        }
    }

    /** Reads the lists from the phone, then fetches those that are missing or a week old. */
    fun load(context: Context) {
        val app = context.applicationContext
        scope.launch {
            changes.withLock {
                if (folder != null) return@launch
                val files = File(app.filesDir, "filter_lists").apply { mkdirs() }
                folder = files
                assets = app.assets
                takeOverOldFile(app)
                val (on, added) = readChoice(UserPreferencesManager.adblockLists.value)
                _items.value = (catalog + added).map { FilterListState(it, it.id in on) }
                _items.value.filter { it.isOn }.forEach { item ->
                    val file = fileOf(item.list)
                    unpack(item.list, file)
                    if (file.isFile) {
                        runCatching { use(item.list, FilterRules.read(file), file.lastModified()) }
                            .onFailure { Log.w(TAG, "Can't read ${item.list.id}", it) }
                    }
                }
                val unknown = files.list().orEmpty().toSet() - _items.value.map { fileOf(it.list).name }.toSet()
                unknown.forEach { File(files, it).delete() }
                isLoaded = true
            }
            val network = NetworkMonitor.currentSnapshot(app)
            if (!network.isConnected) return@launch
            val old = System.currentTimeMillis() - refreshAfterMs
            _items.value.filter { it.isOn && (it.domains == 0 || (it.updatedAt < old && !network.isMetered)) }
                .forEach { update(it.list.id) }
        }
    }

    fun setOn(id: String, on: Boolean) {
        if (!isLoaded) return
        change(id) { it.copy(isOn = on, problem = null) }
        saveChoice()
        scope.launch {
            if (!on) {
                changes.withLock {
                    if (item(id)?.isOn != false) return@launch
                    rules.remove(id)
                    apply()
                }
                return@launch
            }
            val list = item(id)?.list ?: return@launch
            val file = fileOf(list)
            val isThere = changes.withLock {
                unpack(list, file)
                file.isFile && runCatching { use(list, FilterRules.read(file), file.lastModified()) }.isSuccess
            }
            if (isThere) switchOffRelatives(list) else update(id)
        }
    }

    /** Takes the copy from the app when it is newer than the one on the phone, or the only one. */
    private fun unpack(list: FilterList, to: File) {
        val asset = list.asset ?: return
        runCatching {
            val date = assets?.open(asset)?.bufferedReader()?.useLines { listDate(it.take(12)) } ?: return
            if (to.isFile && to.lastModified() >= date) return
            val builder = FilterRules.Builder()
            assets?.open(asset)?.bufferedReader()?.useLines { it.forEach(builder::add) }
            builder.build().write(to)
            to.setLastModified(date)
        }.onFailure { Log.w(TAG, "Can't unpack ${list.id}", it) }
    }

    /** The day a list was made, from the lines at its start. */
    internal fun listDate(lines: Sequence<String>): Long {
        val text = lines.firstOrNull { it.startsWith("# Last modified: ") }?.substringAfter(": ").orEmpty()
        return runCatching { SimpleDateFormat("dd MMM yyyy HH:mm z", Locale.US).parse(text)?.time }.getOrNull() ?: 1L
    }

    /** False when [link] is no web address. */
    fun add(link: String): Boolean {
        val url = listAddress(link) ?: return false
        if (!isLoaded) return true
        val known = _items.value.firstOrNull { it.list.url == url }
        if (known == null) _items.update { it + FilterListState(addedList(url, null), isOn = false) }
        setOn(known?.list?.id ?: idOf(url), true)
        return true
    }

    fun remove(id: String) {
        val list = item(id)?.list?.takeIf { it.isAdded && isLoaded } ?: return
        _items.update { items -> items.filter { it.list.id != id } }
        saveChoice()
        scope.launch {
            changes.withLock {
                rules.remove(id)
                fileOf(list).delete()
                apply()
            }
        }
    }

    fun updateAll() {
        scope.launch { _items.value.filter { it.isOn }.forEach { update(it.list.id) } }
    }

    private suspend fun update(id: String) {
        val list = item(id)?.takeIf { it.isOn && !it.isUpdating }?.list ?: return
        change(id) { it.copy(isUpdating = true, problem = null) }
        try {
            val (new, title) = try {
                download(list.url)
            } catch (e: IOException) {
                download(mirrorOf(list.url) ?: throw e)
            }
            changes.withLock {
                if (item(id) == null) return
                new.write(fileOf(list))
                if (list.isAdded && title != null) change(id) { it.copy(list = it.list.copy(name = title)) }
                use(list, new, System.currentTimeMillis())
            }
            saveChoice()
            switchOffRelatives(list)
        } catch (e: ListException) {
            change(id) { it.copy(problem = e.problem) }
        } catch (e: IOException) {
            Log.w(TAG, "Can't update $id: $e")
            change(id) { it.copy(problem = FilterListProblem.NO_CONNECTION) }
        } finally {
            change(id) { it.copy(isUpdating = false) }
        }
    }

    /** Only after the new list is there: until then the old one keeps blocking. */
    private fun switchOffRelatives(list: FilterList) {
        if (list.family == null || item(list.id)?.isOn != true) return
        _items.value.filter { it.isOn && it.list.family == list.family && it.list.id != list.id }.forEach { setOn(it.list.id, false) }
    }

    private class ListException(val problem: FilterListProblem) : IOException()

    private fun download(url: String): Pair<FilterRules, String?> {
        val connection = NetworkConnectionFactory.openConnection(url).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", NetworkConnectionFactory.APP_USER_AGENT)
        }
        try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            if (connection.contentType.orEmpty().startsWith("text/html", ignoreCase = true)) throw ListException(FilterListProblem.WEB_PAGE)
            val builder = FilterRules.Builder()
            LimitedStream(connection.inputStream).bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (builder.isFull) break
                    builder.add(line)
                }
            }
            val rules = builder.build()
            if (rules.size == 0) throw ListException(FilterListProblem.NO_DOMAINS)
            return rules to builder.title
        } finally {
            connection.disconnect()
        }
    }

    private class LimitedStream(input: InputStream) : FilterInputStream(input) {
        private var left = MOST_BYTES
        override fun read(): Int = super.read().also { count(1) }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = super.read(buffer, offset, length).also(::count)
        private fun count(bytes: Int) {
            left -= bytes
            if (left < 0) throw IOException("The list is too big")
        }
    }

    /** Call with [changes] locked. */
    private fun use(list: FilterList, new: FilterRules, updatedAt: Long) {
        change(list.id) { it.copy(domains = new.size, updatedAt = updatedAt, problem = null) }
        if (item(list.id)?.isOn == true) rules[list.id] = new
        apply()
    }

    private fun apply() {
        val (gentle, strong) = rules.entries.partition { item(it.key)?.list?.isGentle == true }
        active = Active(gentle.map { it.value }, strong.map { it.value })
        version++
    }

    private fun item(id: String) = _items.value.firstOrNull { it.list.id == id }

    private fun change(id: String, how: (FilterListState) -> FilterListState) =
        _items.update { items -> items.map { if (it.list.id == id) how(it) else it } }

    private fun fileOf(list: FilterList) = File(folder, "${list.id}.bin")

    private fun saveChoice() = UserPreferencesManager.setAdblockLists(writeChoice(_items.value))

    internal fun writeChoice(items: List<FilterListState>): String = JSONObject()
        .put("version", CHOICE_VERSION)
        .put("on", JSONArray(items.filter { it.isOn }.map { it.list.id }))
        .put("added", JSONArray(items.filter { it.list.isAdded }.map { JSONObject().put("name", it.list.name).put("url", it.list.url) }))
        .toString()

    /** The ids of the lists that are on, and the added lists. It can come from a backup, so nothing in it is trusted. */
    internal fun readChoice(text: String): Pair<Set<String>, List<FilterList>> = runCatching {
        val json = JSONObject(text)
        val on = json.optJSONArray("on") ?: JSONArray()
        val added = json.optJSONArray("added") ?: JSONArray()
        // Choices from before the list of pop-up ads say nothing about it.
        val new = if (json.optInt("version") < CHOICE_VERSION) setOf(popupAds.id) else emptySet()
        (0 until on.length()).map { on.optString(it) }.toSet() + new to (0 until added.length()).mapNotNull { index ->
            val item = added.optJSONObject(index) ?: return@mapNotNull null
            listAddress(item.optString("url"))?.let { addedList(it, item.optString("name").take(60)) }
        }.distinctBy { it.id }
    }.getOrDefault(setOf(popupAds.id) to emptyList())

    private fun addedList(url: String, name: String?) =
        FilterList(idOf(url), name?.ifBlank { null } ?: url.substringAfter("://").removePrefix("www."), url)

    private fun idOf(url: String) = "added-" + java.lang.Long.toHexString(FilterRules.hashesOf(url).last())

    private val gitHubFile = Regex("""https://raw\.githubusercontent\.com/([^/]+/[^/]+)/(?:refs/heads/)?([^/]+)/(.+)""", RegexOption.IGNORE_CASE)

    /** The same file from jsDelivr. Some mobile networks can't reach GitHub's file server. */
    internal fun mirrorOf(url: String): String? =
        gitHubFile.matchEntire(url)?.groupValues?.let { (_, repository, branch, path) -> "https://cdn.jsdelivr.net/gh/$repository@$branch/$path" }

    private val gitHubPage = Regex("""https?://(?:www\.)?github\.com/([^/]+/[^/]+)/(?:blob|raw)/(.+)""", RegexOption.IGNORE_CASE)

    /** The address of the list itself. A link to its page on GitHub is turned into one. */
    internal fun listAddress(link: String): String? {
        val text = link.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        val url = if ("://" in text) text else "https://$text"
        val host = runCatching { java.net.URL(url) }.getOrNull()?.takeIf { it.protocol in setOf("http", "https") }?.host.orEmpty()
        if ('.' !in host) return null
        return gitHubPage.matchEntire(url)?.let { "https://raw.githubusercontent.com/${it.groupValues[1]}/${it.groupValues[2]}" } ?: url
    }

    /** Before 1.1.0 the "Update Filters" button filled one file, nearly all of it from OISD Small. */
    private fun takeOverOldFile(context: Context) {
        val old = File(context.filesDir, OLD_FILE).takeIf { it.isFile } ?: return
        runCatching {
            val list = oisdSmall
            val file = fileOf(list)
            FilterRules.Builder().apply { old.forEachLine(action = ::add) }.build().write(file)
            file.setLastModified(old.lastModified())
            if (UserPreferencesManager.adblockLists.value.isEmpty()) {
                UserPreferencesManager.setAdblockLists(writeChoice(listOf(popupAds, list).map { FilterListState(it, isOn = true) }))
            }
        }.onFailure { Log.w(TAG, "Can't take over the old filter file", it) }
        old.delete()
    }
}
