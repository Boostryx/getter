package com.getter.core

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers why a transfer was paused automatically (offline, Wi-Fi only, data cap, time limit, process death)
 * and keeps it across process death. Without this an OEM task killer turned every auto-pause into what looks
 * like a pause by the user, and those transfers never resumed.
 *
 * A pause by the user removes the entry, so user-paused transfers are never in here.
 */
internal class PersistentReasonMap<R : Enum<R>>(
    private val prefsName: String,
    private val key: String,
    private val parse: (String) -> R?
) {
    private val map = ConcurrentHashMap<String, R>()

    @Volatile
    private var prefs: SharedPreferences? = null

    /** Loads the saved reasons. Entries already set in memory win over saved ones. */
    fun attach(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            runCatching {
                p.getStringSet(key, emptySet()).orEmpty().forEach { entry ->
                    val id = entry.substringBeforeLast('|', "")
                    val reason = parse(entry.substringAfterLast('|'))
                    if (id.isNotEmpty() && reason != null) map.putIfAbsent(id, reason)
                }
            }
            prefs = p
        }
    }

    operator fun get(id: String): R? = map[id]

    operator fun set(id: String, reason: R) {
        if (map.put(id, reason) != reason) persist()
    }

    fun remove(id: String): R? {
        val previous = map.remove(id)
        if (previous != null) persist()
        return previous
    }

    fun clear() {
        if (map.isEmpty()) return
        map.clear()
        persist()
    }

    /** Drops entries whose transfer no longer exists or is no longer paused. */
    fun retainOnly(ids: Set<String>) {
        val changed = map.keys.removeAll { it !in ids }
        if (changed) persist()
    }

    fun snapshot(): Map<String, R> = HashMap(map)

    private fun persist() {
        val p = prefs ?: return
        synchronized(this) {
            val encoded = map.entries.mapTo(HashSet()) { "${it.key}|${it.value.name}" }
            runCatching { p.edit().putStringSet(key, encoded).apply() }
        }
    }
}
