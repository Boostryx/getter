package com.getter.browser

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import com.getter.core.UserPreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = DEFAULT_HOME_URL,
    val title: String = "New Tab",
    val favicon: Bitmap? = null,
    val isIncognito: Boolean = false,
    val desktopMode: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val parentTabId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val NEW_TAB_URL = "about:newtab"
        const val DEFAULT_HOME_URL = NEW_TAB_URL

        fun isNewTabUrl(url: String?): Boolean {
            return url?.trim().equals(NEW_TAB_URL, ignoreCase = true)
        }
    }
}

data class BrowserHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

data class BrowserBookmark(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis()
)

enum class BookmarkToggleResult {
    ADDED,
    REMOVED,
    INVALID_URL
}

class TabManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val _tabs = MutableStateFlow<List<BrowserTab>>(emptyList())
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTab = MutableStateFlow(BrowserTab())
    val activeTab: StateFlow<BrowserTab> = _activeTab.asStateFlow()

    private val _history = MutableStateFlow<List<BrowserHistoryEntry>>(emptyList())
    val history: StateFlow<List<BrowserHistoryEntry>> = _history.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<BrowserBookmark>>(emptyList())
    val bookmarks: StateFlow<List<BrowserBookmark>> = _bookmarks.asStateFlow()

    // Normalized URLs of all bookmarks, kept in step with _bookmarks so isBookmarked() is a set lookup.
    @Volatile
    private var bookmarkUrlSet: Set<String> = emptySet()

    private fun setBookmarks(list: List<BrowserBookmark>) {
        bookmarkUrlSet = list.mapNotNullTo(HashSet()) { normalizeBookmarkUrl(it.url) }
        _bookmarks.value = list
    }

    init {
        restoreTabsFromStorage()
        restoreHistoryFromStorage()
        restoreBookmarksFromStorage()
    }

    @Synchronized
    fun openTab(
        url: String = BrowserTab.DEFAULT_HOME_URL,
        isIncognito: Boolean = false,
        desktopMode: Boolean = false,
        selectImmediately: Boolean = true,
        parentTabId: String? = null
    ): BrowserTab {
        val sanitizedUrl = url.trim().ifEmpty { BrowserTab.DEFAULT_HOME_URL }
        val newTab = BrowserTab(
            id = UUID.randomUUID().toString(),
            url = sanitizedUrl,
            title = deriveInitialTitle(sanitizedUrl, isIncognito),
            isIncognito = isIncognito,
            desktopMode = desktopMode,
            parentTabId = parentTabId,
            createdAt = System.currentTimeMillis()
        )

        _tabs.update { current -> current + newTab }
        if (selectImmediately || _tabs.value.size == 1) {
            _activeTab.value = newTab
        }
        if (sanitizedUrl != "about:blank" && !isIncognito) {
            persistTabsToStorage()
        }
        return newTab
    }

    @Synchronized
    fun closeTab(tabId: String) {
        closeTabForUndo(tabId)
    }

    /** Closes a tab and returns what restoreClosedTab() needs to bring it back. */
    @Synchronized
    fun closeTabForUndo(tabId: String): ClosedTabSnapshot? {
        val (result, snapshot) = TabListOps.close(_tabs.value, _activeTab.value, tabId) {
            BrowserTab(
                id = UUID.randomUUID().toString(),
                url = BrowserTab.DEFAULT_HOME_URL,
                title = "New Tab"
            )
        } ?: return null
        _tabs.value = result.tabs
        _activeTab.value = result.activeTab
        persistTabsToStorage()
        return snapshot
    }

    /** Puts a tab closed with closeTabForUndo() back at its old place. False if it can't be restored. */
    @Synchronized
    fun restoreClosedTab(snapshot: ClosedTabSnapshot): Boolean {
        val result = TabListOps.restore(_tabs.value, _activeTab.value, snapshot) ?: return false
        _tabs.value = result.tabs
        _activeTab.value = result.activeTab
        persistTabsToStorage()
        return true
    }

    @Synchronized
    fun selectTab(tabId: String) {
        if (_activeTab.value.id == tabId) return
        val target = _tabs.value.firstOrNull { it.id == tabId } ?: return
        _activeTab.value = target
        persistTabsToStorage()
    }

    @Synchronized
    fun closeAllTabs() {
        val freshTab = BrowserTab(
            id = UUID.randomUUID().toString(),
            url = BrowserTab.DEFAULT_HOME_URL,
            title = "New Tab"
        )
        _tabs.value = listOf(freshTab)
        _activeTab.value = freshTab
        persistTabsToStorage()
    }

    @Synchronized
    fun closeIncognitoTabs() {
        val remaining = _tabs.value.filterNot { it.isIncognito }
        if (remaining.isEmpty()) {
            closeAllTabs()
        } else {
            _tabs.value = remaining
            if (_activeTab.value.isIncognito) {
                _activeTab.value = remaining.last()
            }
            persistTabsToStorage()
        }
    }

    @Synchronized
    fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        var previousTarget: BrowserTab? = null
        var updatedTarget: BrowserTab? = null
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    previousTarget = tab
                    transform(tab).also { updatedTarget = it }
                } else {
                    tab
                }
            }
        }
        val modified = updatedTarget ?: return
        val prior = previousTarget
        if (_activeTab.value.id == tabId) {
            _activeTab.value = modified
        }
        val persistedFieldsChanged = prior == null ||
            prior.url != modified.url ||
            prior.title != modified.title ||
            prior.desktopMode != modified.desktopMode
        if (!modified.isIncognito && persistedFieldsChanged && modified.url != "about:blank") {
            persistTabsToStorage()
        }
    }

    @Synchronized
    fun recordHistory(title: String, url: String, isIncognito: Boolean) {
        if (isIncognito || !UserPreferencesManager.browserKeepHistory.value) return
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty() || cleanUrl.startsWith("about:") || cleanUrl.startsWith("javascript:")) {
            return
        }
        val cleanTitle = title.trim().ifEmpty { cleanUrl }
        val existing = _history.value
        if (existing.firstOrNull()?.url == cleanUrl && existing.firstOrNull()?.title == cleanTitle) return

        val entry = BrowserHistoryEntry(
            title = cleanTitle,
            url = cleanUrl,
            visitedAt = System.currentTimeMillis()
        )
        val updated = (listOf(entry) + existing.filterNot { it.url == cleanUrl }).take(MAX_HISTORY_ENTRIES)
        _history.value = updated
        persistHistoryToStorage(updated)
    }

    @Synchronized
    fun removeHistoryEntry(entryId: String) {
        val updated = _history.value.filterNot { it.id == entryId }
        _history.value = updated
        persistHistoryToStorage(updated)
    }

    @Synchronized
    fun clearHistory() {
        _history.value = emptyList()
        persistScope.launch {
            prefs.edit().remove(KEY_HISTORY_JSON).apply()
        }
    }

    fun matchingHistory(query: String, limit: Int = 4): List<BrowserHistoryEntry> {
        val clean = query.trim().lowercase(Locale.ROOT)
        val entries = _history.value
        if (clean.isEmpty()) return entries.take(limit)
        return entries
            .filter {
                it.title.lowercase(Locale.ROOT).contains(clean) || it.url.lowercase(Locale.ROOT).contains(clean)
            }
            .take(limit)
    }

    fun isBookmarked(url: String): Boolean {
        val normalized = normalizeBookmarkUrl(url) ?: return false
        return normalized in bookmarkUrlSet
    }

    @Synchronized
    fun toggleBookmarkResult(title: String, url: String): BookmarkToggleResult {
        val cleanUrl = sanitizeBookmarkInputUrl(url) ?: return BookmarkToggleResult.INVALID_URL
        val targetNorm = normalizeBookmarkUrl(cleanUrl) ?: return BookmarkToggleResult.INVALID_URL
        val existing = _bookmarks.value
        val alreadyExists = existing.any { normalizeBookmarkUrl(it.url) == targetNorm }
        val updated = if (alreadyExists) {
            existing.filterNot { normalizeBookmarkUrl(it.url) == targetNorm }
        } else {
            val cleanTitle = title.trim().ifEmpty { deriveInitialTitle(cleanUrl, false) }
            listOf(BrowserBookmark(title = cleanTitle, url = cleanUrl)) + existing
        }
        setBookmarks(updated)
        persistBookmarksToStorage(updated)
        return if (alreadyExists) BookmarkToggleResult.REMOVED else BookmarkToggleResult.ADDED
    }

    @Synchronized
    fun toggleBookmark(title: String, url: String): Boolean {
        return toggleBookmarkResult(title, url) == BookmarkToggleResult.ADDED
    }

    @Synchronized
    fun addBookmark(title: String, url: String): Boolean {
        val cleanUrl = sanitizeBookmarkInputUrl(url) ?: return false
        val targetNorm = normalizeBookmarkUrl(cleanUrl) ?: return false
        val cleanTitle = title.trim().ifEmpty { deriveInitialTitle(cleanUrl, false) }
        val existing = _bookmarks.value
        val matchIdx = existing.indexOfFirst { normalizeBookmarkUrl(it.url) == targetNorm }
        val updated = if (matchIdx >= 0) {
            existing.mapIndexed { idx, b ->
                if (idx == matchIdx) b.copy(title = cleanTitle, url = cleanUrl) else b
            }
        } else {
            listOf(BrowserBookmark(title = cleanTitle, url = cleanUrl)) + existing
        }
        setBookmarks(updated)
        persistBookmarksToStorage(updated)
        return true
    }

    @Synchronized
    fun updateBookmark(bookmarkId: String, title: String, url: String): Boolean {
        val cleanUrl = sanitizeBookmarkInputUrl(url) ?: return false
        val targetNorm = normalizeBookmarkUrl(cleanUrl) ?: return false
        val cleanTitle = title.trim().ifEmpty { deriveInitialTitle(cleanUrl, false) }
        val existing = _bookmarks.value
        if (existing.none { it.id == bookmarkId }) return false
        val updated = existing
            .filterNot { it.id != bookmarkId && normalizeBookmarkUrl(it.url) == targetNorm }
            .map { item ->
                if (item.id == bookmarkId) item.copy(title = cleanTitle, url = cleanUrl) else item
            }
        setBookmarks(updated)
        persistBookmarksToStorage(updated)
        return true
    }

    @Synchronized
    fun removeBookmark(url: String) {
        val targetNorm = normalizeBookmarkUrl(url)
        val updated = if (targetNorm != null) {
            _bookmarks.value.filterNot { normalizeBookmarkUrl(it.url) == targetNorm }
        } else {
            _bookmarks.value.filterNot { it.url.equals(url.trim(), ignoreCase = true) }
        }
        setBookmarks(updated)
        persistBookmarksToStorage(updated)
    }

    @Synchronized
    fun removeBookmarkById(bookmarkId: String) {
        val updated = _bookmarks.value.filterNot { it.id == bookmarkId }
        setBookmarks(updated)
        persistBookmarksToStorage(updated)
    }

    @Synchronized
    fun clearBookmarks() {
        setBookmarks(emptyList())
        persistScope.launch {
            prefs.edit().remove(KEY_BOOKMARKS_JSON).apply()
        }
    }

    fun matchingBookmarks(query: String, limit: Int = 3): List<BrowserBookmark> {
        val clean = query.trim().lowercase(Locale.ROOT)
        val entries = _bookmarks.value
        if (clean.isEmpty()) return entries.take(limit)
        return entries
            .filter {
                it.title.lowercase(Locale.ROOT).contains(clean) || it.url.lowercase(Locale.ROOT).contains(clean)
            }
            .take(limit)
    }

    private fun sanitizeBookmarkInputUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.startsWith("about:") || lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("blob:")) {
            return null
        }
        val candidate = if (lower.startsWith("http://") || lower.startsWith("https://")) {
            trimmed
        } else if (!trimmed.contains(' ') && trimmed.contains('.')) {
            "https://$trimmed"
        } else {
            return null
        }
        val host = runCatching { Uri.parse(candidate).host }.getOrNull().orEmpty()
        return candidate.takeIf { host.isNotBlank() }
    }

    private fun normalizeBookmarkUrl(raw: String): String? = BookmarkUrls.normalize(raw)

    fun hasAnyIncognitoTabs(): Boolean = _tabs.value.any { it.isIncognito }

    private fun restoreTabsFromStorage() {
        val rawJson = prefs.getString(KEY_TABS_JSON, null)
        val savedActiveId = prefs.getString(KEY_ACTIVE_TAB_ID, null)
        val restored = mutableListOf<BrowserTab>()

        if (!rawJson.isNullOrBlank()) {
            try {
                val array = JSONArray(rawJson)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                    val url = obj.optString("url").ifBlank { BrowserTab.DEFAULT_HOME_URL }
                    val title = obj.optString("title").ifBlank { deriveInitialTitle(url, false) }
                    val desktopMode = obj.optBoolean("desktopMode", false)
                    val createdAt = obj.optLong("createdAt", System.currentTimeMillis())

                    restored.add(
                        BrowserTab(
                            id = id,
                            url = url,
                            title = title,
                            favicon = null,
                            isIncognito = false,
                            desktopMode = desktopMode,
                            canGoBack = false,
                            canGoForward = false,
                            createdAt = createdAt
                        )
                    )
                }
            } catch (_: Exception) {
                restored.clear()
            }
        }

        if (restored.isEmpty()) {
            val defaultTab = BrowserTab(
                id = UUID.randomUUID().toString(),
                url = BrowserTab.DEFAULT_HOME_URL,
                title = "New Tab"
            )
            restored.add(defaultTab)
        }

        _tabs.value = restored
        _activeTab.value = restored.firstOrNull { it.id == savedActiveId } ?: restored.last()
    }

    private fun persistTabsToStorage() {
        val nonIncognitoSnapshot = _tabs.value.filterNot { it.isIncognito }
        val activeSnapshot = _activeTab.value
        persistScope.launch {
            try {
                val jsonArray = JSONArray()
                for (tab in nonIncognitoSnapshot) {
                    val obj = JSONObject().apply {
                        put("id", tab.id)
                        put("url", tab.url)
                        put("title", tab.title)
                        put("desktopMode", tab.desktopMode)
                        put("createdAt", tab.createdAt)
                    }
                    jsonArray.put(obj)
                }

                val activeIdToSave = if (!activeSnapshot.isIncognito) {
                    activeSnapshot.id
                } else {
                    nonIncognitoSnapshot.lastOrNull()?.id.orEmpty()
                }

                prefs.edit()
                    .putString(KEY_TABS_JSON, jsonArray.toString())
                    .putString(KEY_ACTIVE_TAB_ID, activeIdToSave)
                    .apply()
            } catch (_: Exception) {
            }
        }
    }

    private fun restoreHistoryFromStorage() {
        val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return
        try {
            val arr = JSONArray(raw)
            val list = mutableListOf<BrowserHistoryEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                val title = obj.optString("title").ifBlank { "Visited Page" }
                val url = obj.optString("url")
                val visitedAt = obj.optLong("visitedAt", System.currentTimeMillis())
                if (url.isNotBlank()) {
                    list.add(BrowserHistoryEntry(id = id, title = title, url = url, visitedAt = visitedAt))
                }
            }
            _history.value = list
        } catch (_: Exception) {
        }
    }

    private fun persistHistoryToStorage(entries: List<BrowserHistoryEntry>) {
        persistScope.launch {
            try {
                val arr = JSONArray()
                for (item in entries) {
                    val obj = JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("url", item.url)
                        put("visitedAt", item.visitedAt)
                    }
                    arr.put(obj)
                }
                prefs.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply()
            } catch (_: Exception) {
            }
        }
    }

    private fun restoreBookmarksFromStorage() {
        setBookmarks(readBookmarks(prefs))
    }

    private fun persistBookmarksToStorage(entries: List<BrowserBookmark>) {
        persistScope.launch {
            try {
                prefs.edit().putString(KEY_BOOKMARKS_JSON, bookmarksToJson(entries)).apply()
            } catch (_: Exception) {
            }
        }
    }

    private fun deriveInitialTitle(url: String, isIncognito: Boolean): String {
        if (BrowserTab.isNewTabUrl(url)) return if (isIncognito) "Incognito Tab" else "New Tab"
        if (isIncognito && url == BrowserTab.DEFAULT_HOME_URL) return "Incognito Tab"
        return try {
            val host = Uri.parse(url).host?.removePrefix("www.")
            if (!host.isNullOrBlank()) host else if (isIncognito) "Incognito Tab" else "New Tab"
        } catch (_: Exception) {
            if (isIncognito) "Incognito Tab" else "New Tab"
        }
    }

    companion object {
        private const val PREFS_NAME = "getter_browser_tabs_prefs"
        private const val KEY_TABS_JSON = "persisted_tabs_v1"
        private const val KEY_ACTIVE_TAB_ID = "persisted_active_tab_id_v1"
        private const val KEY_HISTORY_JSON = "persisted_history_v1"
        private const val KEY_BOOKMARKS_JSON = "persisted_bookmarks_v1"
        private const val MAX_HISTORY_ENTRIES = 150

        private fun savedPrefs(context: Context) =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        internal fun savedBookmarks(context: Context): List<BrowserBookmark> = readBookmarks(savedPrefs(context))

        /**
         * Adds the bookmarks whose pages have none yet, and returns how many. Only for a restore: the open
         * browser shows them after a restart.
         */
        internal fun addSavedBookmarks(context: Context, bookmarks: List<BrowserBookmark>): Int {
            val prefs = savedPrefs(context)
            val here = readBookmarks(prefs)
            val pages = here.mapNotNullTo(HashSet()) { BookmarkUrls.normalize(it.url) }
            val new = withFreeIds(
                taken = here.map { it.id },
                bookmarks = bookmarks.filter { bookmark -> BookmarkUrls.normalize(bookmark.url)?.let { pages.add(it) } == true }
            )
            if (new.isNotEmpty()) prefs.edit().putString(KEY_BOOKMARKS_JSON, bookmarksToJson(here + new)).commit()
            return new.size
        }

        /** A bookmark keeps its id when its address is edited, so a backup can hold the same id for another page. */
        internal fun withFreeIds(taken: Collection<String>, bookmarks: List<BrowserBookmark>): List<BrowserBookmark> {
            val used = taken.toHashSet()
            return bookmarks.map { if (used.add(it.id)) it else it.copy(id = UUID.randomUUID().toString()).also { fresh -> used.add(fresh.id) } }
        }

        private fun readBookmarks(prefs: SharedPreferences): List<BrowserBookmark> {
            val raw = prefs.getString(KEY_BOOKMARKS_JSON, null) ?: return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { obj ->
                    val url = obj.optString("url")
                    if (url.isBlank()) return@mapNotNull null
                    BrowserBookmark(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        title = obj.optString("title").ifBlank { "Bookmark" },
                        url = url,
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                }.let { withFreeIds(emptyList(), it) }
            } catch (_: Exception) {
                emptyList()
            }
        }

        private fun bookmarksToJson(entries: List<BrowserBookmark>): String = JSONArray(
            entries.map {
                JSONObject().put("id", it.id).put("title", it.title).put("url", it.url).put("createdAt", it.createdAt)
            }
        ).toString()
    }
}
