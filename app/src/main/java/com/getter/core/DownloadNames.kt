package com.getter.core

import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import com.getter.browser.WebFileNames
import com.getter.media.MediaDownloadMode
import java.util.Locale

internal fun sanitizeFileName(rawName: String): String {
    val stripped = rawName
        .replace(Regex("[\u0000-\u001F\u007F\u202A-\u202E\u2066-\u2069]"), "")
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .replace(Regex("\\s+"), "_")
        .trim('_', '.', ' ')
    if (stripped.isEmpty()) return ""

    if (stripped.toByteArray(Charsets.UTF_8).size <= 210) return stripped
    val dotIdx = stripped.lastIndexOf('.')
    val ext = if (dotIdx > 0 && stripped.length - dotIdx <= 12) stripped.substring(dotIdx) else ""
    val stem = if (ext.isNotEmpty()) stripped.substring(0, dotIdx) else stripped
    val extBytes = ext.toByteArray(Charsets.UTF_8).size
    val maxStemBytes = (210 - extBytes).coerceAtLeast(16)
    val sb = StringBuilder()
    var used = 0
    // Whole characters: an emoji is two chars, and half of one would count as a single byte.
    var i = 0
    while (i < stem.length) {
        val ch = String(Character.toChars(stem.codePointAt(i)))
        val b = ch.toByteArray(Charsets.UTF_8).size
        if (used + b > maxStemBytes) break
        sb.append(ch)
        used += b
        i += ch.length
    }
    return (sb.toString().trim('_', '.') + ext).ifBlank { stripped.take(64) }
}

internal fun isWebPageName(name: String): Boolean =
    name.endsWith(".html", ignoreCase = true) || name.endsWith(".htm", ignoreCase = true)

/**
 * Whether [task] has a name the user gave it, judged by the name alone (what was typed is only
 * remembered while the app runs): it isn't the one its address gives.
 */
internal fun looksNamedByUser(task: DownloadTask): Boolean =
    !task.title.startsWith("getter_download_") &&
        !task.title.equals(resolveCleanFileName(task.url, null), ignoreCase = true)

private fun decodePercentSequencesSafe(raw: String): String {
    val out = StringBuilder(raw.length)
    var i = 0
    while (i < raw.length) {
        val ch = raw[i]
        if (ch == '%' && i + 2 < raw.length) {
            val hex = raw.substring(i + 1, i + 3)
            val code = hex.toIntOrNull(16)
            if (code != null) {
                val bytes = mutableListOf(code.toByte())
                var j = i + 3
                while (j + 2 < raw.length && raw[j] == '%') {
                    val nextCode = raw.substring(j + 1, j + 3).toIntOrNull(16) ?: break
                    bytes.add(nextCode.toByte())
                    j += 3
                }
                out.append(String(bytes.toByteArray(), Charsets.UTF_8))
                i = j
                continue
            }
        }
        out.append(ch)
        i++
    }
    return out.toString()
}

internal fun resolveCleanFileName(url: String, customTitle: String?, mimeHint: String? = null): String {
    val rawCandidate = customTitle?.takeIf { it.isNotBlank() } ?: run {
        val pathPart = url.substringBefore("?").substringBefore("#")
        val decoded = runCatching { decodePercentSequencesSafe(pathPart) }.getOrDefault(pathPart)
        decoded.substringAfterLast("/").ifBlank { "getter_download_${System.currentTimeMillis()}.bin" }
    }

    val sanitized = sanitizeFileName(rawCandidate)
        .ifBlank { "getter_download_${System.currentTimeMillis()}.bin" }

    return if (sanitized.contains(".")) {
        sanitized
    } else {
        val ext = MdmFileUtils.extractMatchedMdmExtension(url) ?: extensionForMime(mimeHint) ?: "bin"
        "$sanitized.$ext"
    }
}

/** What servers say when they don't know, or only know the container ("application/zip" for an app). */
private val VAGUE_TYPES = setOf(
    "", "application/octet-stream", "binary/octet-stream", "application/binary", "application/x-binary", "application/unknown",
    "application/download", "application/x-download", "application/force-download", "text/plain", "application/zip"
)

/** Programs on the server, which send some other kind of file. */
private val SCRIPT_ENDINGS = setOf("php", "asp", "aspx", "jsp", "jspx", "cfm", "cgi", "do", "action")

/**
 * The name a download from a web page should have. Android's own guess changes endings it doesn't know
 * ("film.srt" becomes "film.bin"), so the name the server or the address gives goes first when it has one.
 */
internal fun browserFileName(url: String, disposition: String?, mime: String?): String =
    nameWithItsEnding(url, disposition, mime) ?: URLUtil.guessFileName(url, disposition, mime)

/** Null when neither the server nor the address names a file with an ending that can be trusted. */
internal fun nameWithItsEnding(url: String, disposition: String?, mime: String?): String? {
    val given = MdmFileUtils.parseContentDispositionFileName(disposition)
    if (given != null) return given.takeIf { fileEnding(it) != null }
    val path = url.substringBefore('?').substringBefore('#').substringAfter("://", "").substringAfter('/', "")
    val name = runCatching { decodePercentSequencesSafe(path) }.getOrDefault(path).substringAfterLast('/')
    if (fileEnding(name) == null) return null
    val isVague = mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty() in VAGUE_TYPES
    return name.takeIf { isVague || MdmFileUtils.extractMatchedMdmExtension(url) != null }
}

/** The file behind a link on a page. The address says it best: the text can be anything, like "Watch now. Part 1". */
internal fun grabbedFileName(linkText: String, url: String): String =
    nameWithItsEnding(url, null, null)?.takeUnless { isWebPageName(it) }
        ?: linkText.ifBlank { url }

/** Whether a link on a page leads to a file, as far as its address shows, and not to another page. */
internal fun leadsToFile(url: String): Boolean =
    nameWithItsEnding(url, null, null)?.let { !isWebPageName(it) } ?: false

/** "srt", "7z" or "001", but not the "2" of "version-1.2" or the "php" of "get.php". */
private fun fileEnding(name: String): String? {
    val ending = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (name.length <= ending.length + 1 || ending.length !in 1..8 || !ending.all { it in 'a'..'z' || it in '0'..'9' }) return null
    if (ending.none { it.isLetter() } && ending.length != 3) return null
    return ending.takeUnless { it in SCRIPT_ENDINGS }
}

/** "video/mp4" -> "mp4"; null for unknown or generic types. */
private fun extensionForMime(mime: String?): String? {
    val clean = mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        ?.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: return null
    return WebFileNames.extensionForMime(clean)
        ?: runCatching { MimeTypeMap.getSingleton().getExtensionFromMimeType(clean) }.getOrNull()?.takeIf { it.isNotBlank() }
}

/**
 * A name that ended up as "something.bin" only because the address had no extension: once the
 * server says what the file is, give it the right one ("something.mp4"). Null when nothing changes.
 */
internal fun nameWithServerExtension(title: String, mime: String?): String? {
    if (!title.endsWith(".bin", ignoreCase = true)) return null
    val ext = extensionForMime(mime) ?: return null
    if (ext.equals("bin", ignoreCase = true)) return null
    return title.dropLast(4) + "." + ext
}

internal fun inferMimeType(fileName: String, url: String): String {
    val ext = fileName.substringAfterLast(".", "").lowercase(Locale.ROOT)
    val fromExt = if (ext.isNotEmpty()) {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: MdmFileUtils.guessMimeTypeFromExtension(ext)
    } else {
        null
    }
    if (!fromExt.isNullOrBlank() && fromExt != "application/octet-stream") return fromExt
    return MdmFileUtils.guessMimeTypeFromUrl(url)
}

/** Keeps spaces and Unicode, but no path separators, reserved characters or "."/"..", so it stays in its folder. */
internal fun cleanRenameTitle(raw: String): String? {
    val cleaned = raw
        .replace(Regex("[\u0000-\u001F\u007F\u202A-\u202E\u2066-\u2069]"), "")
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .trim()
        // No leading dot (a hidden file, which Android also renames to "_.name") and no trailing dot.
        .trim('.')
        .trim()
    if (cleaned.isBlank()) return null
    if (cleaned.toByteArray(Charsets.UTF_8).size > 240) return null
    return cleaned
}

internal fun cleanMediaTitle(raw: String): String {
    val cleaned = raw
        // First, so that words on two lines don't become one.
        .replace(Regex("\\s+"), " ")
        .replace(Regex("[\\u0000-\\u001F\\u007F\\u202A-\\u202E\\u2066-\\u2069]"), "")
        .replace(Regex("[\\\\/:*?\"<>|]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim(' ', '.', '-')
    var out = if (cleaned.length <= 120) cleaned else cleaned.take(120).trimEnd(' ', '.', '-')
    while (out.toByteArray(Charsets.UTF_8).size > 180 && out.isNotEmpty()) {
        out = out.dropLast(1)
        if (out.isNotEmpty() && Character.isHighSurrogate(out.last())) out = out.dropLast(1)
    }
    return out.trimEnd(' ', '.', '-')
}

internal fun normalizeComparableUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim().substringBefore("#").trim()
    if (trimmed.isBlank()) return ""
    val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed.lowercase(Locale.ROOT)
    val rawHost = parsed.host?.lowercase(Locale.ROOT).orEmpty()
    if (rawHost.isBlank()) return trimmed.lowercase(Locale.ROOT)

    val scheme = parsed.scheme?.lowercase(Locale.ROOT)?.ifBlank { "https" } ?: "https"
    val normalizedHost = rawHost.removePrefix("www.").removePrefix("m.")
    val rawPath = parsed.encodedPath.orEmpty()
    val normalizedPath = if (rawPath.length > 1) rawPath.trimEnd('/') else rawPath
    val ignoredParams = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "fbclid", "gclid", "si", "feature", "pp", "t", "ref_src", "ref_url", "igshid", "igsh", "s"
    )
    val queryPart = runCatching {
        parsed.queryParameterNames
            .filter { it.lowercase(Locale.ROOT) !in ignoredParams }
            .sorted()
            .flatMap { name ->
                parsed.getQueryParameters(name).map { value -> "$name=$value" }
            }
            .joinToString("&")
    }.getOrDefault("")

    return buildString {
        append(scheme).append("://").append(normalizedHost).append(normalizedPath)
        if (queryPart.isNotEmpty()) append('?').append(queryPart)
    }
}

/**
 * Whether a download started in the browser is really the renewed link of [task], which then goes on
 * with it. The file must have the same name and come from the same place: for an expired link that is
 * the same site, for anything else the same address with only its "?..." part changed.
 */
internal fun isRenewedLinkOf(task: DownloadTask, fileName: String, newUrl: String, newReferer: String?): Boolean {
    if (MediaDownloadMode.isMedia(task.downloadMode)) return false
    if (!task.title.equals(fileName, ignoreCase = true)) return false
    val old = addressParts(task.url) ?: return false
    val new = addressParts(newUrl) ?: return false
    return when (task.status) {
        DownloadStatus.NEEDS_REFRESH -> {
            val oldPage = addressParts(task.refererUrl.orEmpty())?.first
            old.first == new.first || (oldPage != null && oldPage == addressParts(newReferer.orEmpty())?.first)
        }
        DownloadStatus.PAUSED, DownloadStatus.FAILED -> old == new
        else -> false
    }
}

/** Host without "www." and path, or null when [url] isn't a web address. */
private fun addressParts(url: String): Pair<String, String>? {
    val afterScheme = url.trim().substringAfter("://", "").ifBlank { return null }
    val bare = afterScheme.substringBefore('#').substringBefore('?')
    val host = bare.substringBefore('/').substringAfterLast('@').lowercase(Locale.ROOT).removePrefix("www.")
    if (host.isBlank()) return null
    return host to bare.substringAfter('/', "").trimEnd('/')
}

internal fun taskMatchesNormalizedUrl(task: DownloadTask, normalizedCandidate: String): Boolean {
    if (normalizedCandidate.isBlank()) return false
    return normalizeComparableUrl(task.url) == normalizedCandidate
}
