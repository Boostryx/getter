package com.getter.browser

import com.getter.core.BrowserSearchEngine
import com.getter.core.NetworkConnectionFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.nio.charset.Charset
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

// Pure helpers behind the browser's address bar, toolbars and tab list. Kept free of Android UI
// classes so they can be unit tested on the JVM.

/** Live search suggestions for the address bar. */
object SearchSuggestions {
    const val DEBOUNCE_MS = 250L
    const val MAX_RESULTS = 6
    private const val MAX_QUERY_CHARS = 200
    private const val MAX_SUGGESTION_CHARS = 200
    private const val MAX_BODY_BYTES = 64 * 1024
    private const val TIMEOUT_MS = 3_000

    fun suggestUrl(engine: BrowserSearchEngine, query: String): String {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        return when (engine) {
            BrowserSearchEngine.GOOGLE -> "https://suggestqueries.google.com/complete/search?client=firefox&oe=utf-8&q=$q"
            BrowserSearchEngine.DUCKDUCKGO -> "https://duckduckgo.com/ac/?type=list&q=$q"
            BrowserSearchEngine.BRAVE -> "https://search.brave.com/api/suggest?q=$q"
            BrowserSearchEngine.BING -> "https://api.bing.com/osjson.aspx?query=$q"
        }
    }

    /**
     * Whether the typed text may be sent to the search engine. Never from Incognito tabs, never for
     * something that looks like an address (it may be private), and only when the user left it on.
     */
    fun shouldFetch(query: String, isIncognito: Boolean, enabled: Boolean, looksLikeUrl: Boolean): Boolean {
        val q = query.trim()
        return enabled && !isIncognito && !looksLikeUrl && q.isNotEmpty() && q.length <= MAX_QUERY_CHARS
    }

    /**
     * Reads the two reply formats in use: OpenSearch `["query", ["s1", "s2", ...], ...]`
     * (Google, Bing, Brave, DuckDuckGo with type=list) and DuckDuckGo's `[{"phrase": "s1"}, ...]`.
     * Drops blanks, the query itself, repeats and oversized entries.
     */
    fun parse(json: String, query: String, limit: Int = MAX_RESULTS): List<String> {
        val raw = mutableListOf<String>()
        try {
            val root = JSONArray(json.trim())
            val second = if (root.length() >= 2) root.opt(1) else null
            if (second is JSONArray) {
                for (i in 0 until second.length()) {
                    (second.opt(i) as? String)?.let { raw.add(it) }
                }
            } else {
                for (i in 0 until root.length()) {
                    when (val item = root.opt(i)) {
                        is JSONObject -> item.optString("phrase").takeIf { it.isNotBlank() }?.let { raw.add(it) }
                        else -> Unit
                    }
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }
        val typed = query.trim().lowercase(Locale.ROOT)
        val seen = HashSet<String>()
        val out = ArrayList<String>()
        for (candidate in raw) {
            val clean = candidate.trim()
            if (clean.isEmpty() || clean.length > MAX_SUGGESTION_CHARS) continue
            if (clean.any { it.isISOControl() }) continue
            val key = clean.lowercase(Locale.ROOT)
            if (key == typed || !seen.add(key)) continue
            out.add(clean)
            if (out.size >= limit) break
        }
        return out
    }

    /** Blocking network fetch through Getter's DNS-over-HTTPS / proxy aware connection factory. */
    fun fetch(engine: BrowserSearchEngine, query: String): List<String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = NetworkConnectionFactory.openConnection(suggestUrl(engine, query)).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("Accept", "application/json, text/javascript, */*;q=0.1")
            }
            if (conn.responseCode !in 200..299) return emptyList()
            val charset = conn.contentType
                ?.substringAfter("charset=", "")
                ?.substringBefore(';')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { runCatching { Charset.forName(it) }.getOrNull() }
                ?: Charsets.UTF_8
            val body = conn.inputStream.use { input ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(8 * 1024)
                while (buffer.size() < MAX_BODY_BYTES) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    buffer.write(chunk, 0, read)
                }
                buffer.toString(charset.name())
            }
            parse(body, query)
        } catch (_: Exception) {
            emptyList()
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}

/**
 * Decides when scrolling a page should hide or bring back the browser's bars.
 * Only a finger counts, with the glide after it: pages also scroll on their own. Nothing changes while the finger is
 * still on the page, small movements never change anything, and a change of direction starts counting again.
 */
class ScrollCollapseTracker(
    private val hideAfterPx: Float,
    private val showAfterPx: Float,
    private val glideGapMs: Long = 200L
) {
    /** What is below the visible part of the page. */
    enum class Below {
        ROOM,

        /** The page ends too soon to fill the place of the bars. */
        NO_ROOM,

        /** The page is scrolled to its end, and the bars cover it. */
        COVERED_END
    }

    var collapsed: Boolean = false
        private set
    private var wanted = false
    private var accumulated = 0f
    private var below = Below.ROOM
    private var isTouched = false
    private var isZooming = false
    private var hasScrolled = false
    private var glidesUntilMs = 0L

    fun onFingerDown() {
        isTouched = true
        isZooming = false
        hasScrolled = false
        accumulated = 0f
        wanted = collapsed
    }

    fun onSecondFinger() {
        isZooming = true
        wanted = collapsed
    }

    /** Returns true when [collapsed] changed. */
    fun onFingerUp(nowMs: Long): Boolean {
        isTouched = false
        glidesUntilMs = if (hasScrolled && !isZooming) nowMs + glideGapMs else 0L
        return settle()
    }

    /**
     * @param dy scroll change in pixels, positive when the page moves further down.
     * @param atTop the page cannot scroll further up.
     * @return true when [collapsed] changed.
     */
    fun onScroll(dy: Int, atTop: Boolean, below: Below, nowMs: Long): Boolean {
        this.below = below
        if (atTop || below == Below.COVERED_END) {
            accumulated = 0f
            wanted = !atTop
            return settle()
        }
        if (dy == 0 || isZooming || (!isTouched && nowMs >= glidesUntilMs)) return false
        if (isTouched) hasScrolled = true else glidesUntilMs = nowMs + glideGapMs
        if (accumulated != 0f && (dy > 0) != (accumulated > 0f)) accumulated = 0f
        accumulated += dy
        if (accumulated >= hideAfterPx) wanted = true
        if (-accumulated >= showAfterPx) wanted = false
        return settle()
    }

    /** Brings the bars back (page change, tab switch, ...). */
    fun reset() {
        isTouched = false
        glidesUntilMs = 0L
        accumulated = 0f
        wanted = false
        collapsed = false
    }

    private fun settle(): Boolean {
        if (isTouched || wanted == collapsed || (wanted && below == Below.NO_ROOM)) return false
        collapsed = wanted
        accumulated = 0f
        return true
    }
}

/** The form bookmarks are compared in: lower-case scheme and host, no default port, no "/" path, no #fragment. */
object BookmarkUrls {
    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val scheme = when {
            lower.startsWith("http://") -> "http"
            lower.startsWith("https://") -> "https"
            else -> return null
        }
        val fallback = lower.trimEnd('/')
        val rest = trimmed.substring(scheme.length + 3)
        val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
        val authority = rest.substring(0, authorityEnd).substringAfterLast('@')
        val hostPart: String
        val portPart: String
        if (authority.startsWith("[")) {
            val close = authority.indexOf(']')
            if (close < 0) return fallback
            hostPart = authority.substring(0, close + 1)
            portPart = authority.substring(close + 1).removePrefix(":")
        } else {
            val colon = authority.lastIndexOf(':')
            hostPart = if (colon >= 0) authority.substring(0, colon) else authority
            portPart = if (colon >= 0) authority.substring(colon + 1) else ""
        }
        val host = hostPart.lowercase(Locale.ROOT)
        if (host.isEmpty()) return fallback
        val port = portPart.toIntOrNull() ?: -1
        val defaultPort = (scheme == "http" && port == 80) || (scheme == "https" && port == 443)
        val portSuffix = if (port > 0 && !defaultPort) ":$port" else ""
        val withoutFragment = rest.substring(authorityEnd).substringBefore('#')
        val path = withoutFragment.substringBefore('?')
        val query = if (withoutFragment.contains('?')) withoutFragment.substringAfter('?') else ""
        val normPath = if (path.isEmpty() || path == "/") "" else path
        val querySuffix = if (query.isNotEmpty()) "?$query" else ""
        return "$scheme://$host$portSuffix$normPath$querySuffix"
    }
}

/** What "Undo" needs to put a closed tab back where it was. */
data class ClosedTabSnapshot(
    val tab: BrowserTab,
    val index: Int,
    val wasActive: Boolean,
    // The blank tab created because the closed one was the last; Undo removes it again if still unused.
    val replacementTabId: String?
)

/** List operations behind closing and restoring tabs. */
object TabListOps {
    data class Result(val tabs: List<BrowserTab>, val activeTab: BrowserTab)

    fun close(
        tabs: List<BrowserTab>,
        activeTab: BrowserTab,
        tabId: String,
        newBlankTab: () -> BrowserTab
    ): Pair<Result, ClosedTabSnapshot>? {
        val index = tabs.indexOfFirst { it.id == tabId }
        if (index == -1) return null
        val closing = tabs[index]
        val remaining = tabs.filterNot { it.id == tabId }
        val wasActive = activeTab.id == tabId
        if (remaining.isEmpty()) {
            val replacement = newBlankTab()
            return Result(listOf(replacement), replacement) to
                ClosedTabSnapshot(closing, index, wasActive, replacement.id)
        }
        val nextActive = if (wasActive) {
            closing.parentTabId?.let { pid -> remaining.firstOrNull { it.id == pid } }
                ?: remaining[index.coerceAtMost(remaining.lastIndex)]
        } else {
            remaining.firstOrNull { it.id == activeTab.id } ?: activeTab
        }
        return Result(remaining, nextActive) to ClosedTabSnapshot(closing, index, wasActive, null)
    }

    fun restore(tabs: List<BrowserTab>, activeTab: BrowserTab, snapshot: ClosedTabSnapshot): Result? {
        if (tabs.any { it.id == snapshot.tab.id }) return null
        val replacement = snapshot.replacementTabId?.let { rid ->
            tabs.firstOrNull { it.id == rid && BrowserTab.isNewTabUrl(it.url) }
        }
        val base = if (replacement != null) tabs.filterNot { it.id == replacement.id } else tabs
        val restored = snapshot.tab.copy(canGoBack = false, canGoForward = false)
        val insertAt = snapshot.index.coerceIn(0, base.size)
        val updated = base.toMutableList().apply { add(insertAt, restored) }
        val activeGone = updated.none { it.id == activeTab.id }
        val nextActive = if (snapshot.wasActive || activeGone) restored else activeTab
        return Result(updated, nextActive)
    }
}

/**
 * Secret shared between Getter's injected page scripts and the OPDHost bridge. The scripts keep it in
 * a closure taken before any page script runs; calls that change app state (popup approvals and
 * reports, link capture, media reports) are refused without it, so a page or ad frame can't make them.
 */
object BridgeToken {
    const val PLACEHOLDER = "__OPD_BRIDGE_TOKEN__"

    fun newToken(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** Puts [token] into a script that carries the placeholder. */
    fun inject(script: String, token: String): String = script.replace(PLACEHOLDER, token)

    /** Constant-time comparison, so the token can't be guessed a character at a time. */
    fun matches(expected: String, given: String?): Boolean {
        if (given == null || expected.isEmpty()) return false
        return MessageDigest.isEqual(expected.toByteArray(Charsets.UTF_8), given.toByteArray(Charsets.UTF_8))
    }
}
