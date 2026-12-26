package com.getter.search

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** The last few searches, kept only on this phone. */
object RecentSearches {
    private const val PREFS_NAME = "getter_search"
    private const val KEY = "recent"
    private const val MAX = 8

    private val _items = MutableStateFlow<List<String>>(emptyList())
    val items: StateFlow<List<String>> = _items.asStateFlow()
    private var loaded = false

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = prefs(context).getString(KEY, null) ?: return
        _items.value = runCatching { JSONArray(saved).strings() }.getOrDefault(emptyList())
    }

    @Synchronized
    fun add(context: Context, query: String) {
        load(context)
        save(context, withNewest(_items.value, query))
    }

    @Synchronized
    fun clear(context: Context) {
        load(context)
        save(context, emptyList())
    }

    internal fun withNewest(items: List<String>, query: String): List<String> =
        (listOf(query) + items.filterNot { it.equals(query, ignoreCase = true) }).take(MAX)

    private fun save(context: Context, items: List<String>) {
        _items.value = items
        prefs(context).edit().putString(KEY, JSONArray(items).toString()).apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
