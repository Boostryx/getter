package com.getter.core

import android.content.Context
import com.getter.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One recent supporter. [name] is null when they chose not to show it. Amounts are never part of the feed. */
data class Supporter(val id: String, val name: String?, val day: LocalDate?)

/**
 * The recent supporters list shown in the Support Getter dialog.
 *
 * Read from the feed at [BuildConfig.SUPPORTERS_FEED_URL] (see tools/supporters-worker), only when the
 * dialog opens and at most every [REFRESH_MS]. Nothing about the user or device is sent.
 */
object SupportersFeed {
    const val MAX_SHOWN = 5
    private const val NAME_MAX = 30
    private const val MAX_BYTES = 64 * 1024
    private const val REFRESH_MS = 15 * 60 * 1000L
    private const val PREFS = "getter_supporters"
    private const val KEY_JSON = "feed_json"
    private const val KEY_FETCHED_AT = "fetched_at"
    private const val KEY_URL = "feed_url"

    private val _supporters = MutableStateFlow<List<Supporter>?>(null)
    /** null until something has been loaded (from cache or the network). */
    val supporters: StateFlow<List<Supporter>?> = _supporters.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val lock = Mutex()

    fun isConfigured(): Boolean = BuildConfig.SUPPORTERS_FEED_URL.isNotBlank()

    /** Shows the cached list at once, then fetches a fresh one if the cache is old. Never throws. */
    suspend fun refresh(context: Context, force: Boolean = false) {
        if (!isConfigured()) return
        val url = BuildConfig.SUPPORTERS_FEED_URL.trim()
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // A cache saved from a different feed address is never shown.
        val cacheMatches = prefs.getString(KEY_URL, null) == url
        if (_supporters.value == null && cacheMatches) {
            prefs.getString(KEY_JSON, null)?.let { cached -> _supporters.value = runCatching { parse(cached) }.getOrNull() }
        }
        if (!lock.tryLock()) return
        try {
            val age = System.currentTimeMillis() - prefs.getLong(KEY_FETCHED_AT, 0L)
            if (!force && cacheMatches && _supporters.value != null && age in 0 until REFRESH_MS) return
            _loading.value = true
            val body = withContext(Dispatchers.IO) { runCatching { download(url) }.getOrNull() }
            val list = body?.let { runCatching { parse(it) }.getOrNull() }
            if (list != null) {
                _supporters.value = list
                prefs.edit()
                    .putString(KEY_JSON, body)
                    .putString(KEY_URL, url)
                    .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
                    .apply()
            }
        } finally {
            _loading.value = false
            lock.unlock()
        }
    }

    private fun download(url: String): String {
        val conn = NetworkConnectionFactory.openConnection(url).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            useCaches = false
        }
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            val bytes = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) throw IllegalStateException("Feed too large")
                }
                out.toByteArray()
            }
            return String(bytes, Charsets.UTF_8)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    /** Reads the feed's "recent" list; anything odd in it is skipped rather than shown. */
    fun parse(json: String): List<Supporter> {
        val recent = JSONObject(json).optJSONArray("recent") ?: return emptyList()
        val out = ArrayList<Supporter>()
        for (i in 0 until recent.length()) {
            val o = recent.optJSONObject(i) ?: continue
            val name = if (o.isNull("name")) null else cleanName(o.optString("name"))
            val day = runCatching { LocalDate.parse(o.optString("day")) }.getOrNull()
            out += Supporter(id = o.optString("id").ifBlank { "#$i" }, name = name, day = day)
            if (out.size == MAX_SHOWN) break
        }
        return out
    }

    /** Second line of defence after the server: no control or direction characters, no overlong names. */
    fun cleanName(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val noControls = StringBuilder()
        raw.codePoints().forEach { cp ->
            val drop = Character.isISOControl(cp) || when (Character.getType(cp).toByte()) {
                Character.FORMAT, Character.PRIVATE_USE, Character.SURROGATE, Character.UNASSIGNED -> true
                else -> false
            }
            if (!drop) noControls.appendCodePoint(cp)
        }
        val s = noControls.replace(Regex("\\s+"), " ").trim()
        if (s.none { it.isLetterOrDigit() }) return null
        val cps = s.codePointCount(0, s.length)
        return if (cps <= NAME_MAX) s else s.substring(0, s.offsetByCodePoints(0, NAME_MAX)).trim()
    }

    /** Whole days between [day] and [today]; never negative. */
    fun daysAgo(day: LocalDate, today: LocalDate = LocalDate.now()): Long =
        ChronoUnit.DAYS.between(day, today).coerceAtLeast(0)
}
