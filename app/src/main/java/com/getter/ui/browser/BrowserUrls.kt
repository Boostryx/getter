package com.getter.ui.browser

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Patterns
import android.view.textclassifier.TextClassifier
import com.getter.browser.BrowserTab
import com.getter.browser.ShieldHostRules
import com.getter.core.BrowserSearchEngine
import com.getter.core.MdmFileUtils
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

private val NUMERIC_DECIMAL_RE = Regex("""^\d+(\.\d+)+$""")
private val IPV4_ADDR_RE = Regex("""^(\d{1,3}\.){3}\d{1,3}(:\d{1,5})?(/.*)?$""")
private val LOCALHOST_ADDR_RE = Regex("""^localhost(:\d{1,5})?(/.*)?$""", RegexOption.IGNORE_CASE)
private val DOMAIN_PORT_OR_TLD_RE = Regex("""^[a-z0-9-]+(\.[a-z0-9-]+)*\.[a-z]{2,}(:\d{1,5})?([/?#].*)?$""", RegexOption.IGNORE_CASE)

internal fun isWebUrl(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.contains(' ')) return false
    if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return true
    if (BrowserTab.isNewTabUrl(trimmed)) return true
    if (LOCALHOST_ADDR_RE.matches(trimmed) || IPV4_ADDR_RE.matches(trimmed)) return true
    if (NUMERIC_DECIMAL_RE.matches(trimmed)) return false
    return DOMAIN_PORT_OR_TLD_RE.matches(trimmed) || Patterns.WEB_URL.matcher(trimmed).matches() && !trimmed.all { it.isDigit() || it == '.' }
}

internal fun buildTargetUrl(
    raw: String,
    searchEngine: BrowserSearchEngine = BrowserSearchEngine.GOOGLE
): String {
    val trimmed = raw.trim()
    if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return trimmed
    if (LOCALHOST_ADDR_RE.matches(trimmed) || IPV4_ADDR_RE.matches(trimmed)) return "http://$trimmed"
    if (isWebUrl(trimmed)) return "https://$trimmed"
    val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
    return "${searchEngine.searchUrlPrefix}$encoded"
}

internal fun parseHostName(url: String): String {
    return try {
        Uri.parse(url).host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
    } catch (_: Exception) {
        ""
    }
}

internal fun isHostWhitelisted(host: String, whitelistedHosts: Set<String>): Boolean =
    ShieldHostRules.isWhitelisted(host, whitelistedHosts)

// Links meant for another app (whatsapp:, tg:, zoommtg:, …). Web, file and in-page schemes stay in the tab.
private val inTabSchemes = setOf(
    "http", "https", "about", "data", "blob", "javascript", "file", "content",
    "chrome", "view-source", "ws", "wss", "magnet", "tel", "mailto", "sms", "geo"
)

internal fun isExternalAppScheme(url: String): Boolean {
    val colon = url.indexOf(':')
    if (colon <= 0) return false
    val scheme = url.substring(0, colon).lowercase(Locale.ROOT)
    if (!scheme.first().isLetter() || scheme.any { !(it.isLetterOrDigit() || it == '+' || it == '-' || it == '.') }) {
        return false
    }
    return scheme !in inTabSchemes
}

internal fun isHttpUrl(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

// Images Getter can save: web addresses, inline data: images and page-made blob: images.
internal fun isSavableImageUrl(url: String): Boolean =
    isHttpUrl(url) || url.startsWith("data:image/", ignoreCase = true) || url.startsWith("blob:", ignoreCase = true)

// Same page apart from the #fragment: a link like href="#" names no destination of its own.
internal fun isSameDocumentUrl(url: String, pageUrl: String): Boolean {
    if (url.isBlank() || pageUrl.isBlank()) return false
    return url.substringBefore('#').trimEnd('/').equals(pageUrl.substringBefore('#').trimEnd('/'), ignoreCase = true)
}

// True when the clipboard holds a web address. On Android 12+ this uses the system's own
// classification, so the clipboard text is not read just to decide whether to offer "Paste & Go".
internal fun clipboardLooksLikeUrl(context: Context): Boolean {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return runCatching {
        if (!clipboard.hasPrimaryClip()) return false
        val description = clipboard.primaryClipDescription ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            description.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE &&
                description.getConfidenceScore(TextClassifier.TYPE_URL) >= 0.5f
        } else {
            description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) &&
                clipboardUrlText(context) != null
        }
    }.getOrDefault(false)
}

// The clipboard text as a web address, or null when it isn't one.
internal fun clipboardUrlText(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val text = runCatching {
        clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }.getOrNull()?.trim().orEmpty()
    if (text.isEmpty() || text.length > 4_096) return null
    return text.takeIf { isWebUrl(it) && !BrowserTab.isNewTabUrl(it) }
}

internal fun formatDisplayOmnibox(activeUrl: String, fallback: String): String {
    val target = activeUrl.ifBlank { fallback }
    if (BrowserTab.isNewTabUrl(target)) return ""
    return target.removePrefix("https://").removePrefix("http://").removeSuffix("/")
}

internal fun guessMimeFromUrl(url: String): String {
    return MdmFileUtils.guessMimeTypeFromUrl(url)
}
