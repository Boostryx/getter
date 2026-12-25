package com.getter.core

import android.net.Uri
import android.webkit.MimeTypeMap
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
    for (ch in stem) {
        val b = ch.toString().toByteArray(Charsets.UTF_8).size
        if (used + b > maxStemBytes) break
        sb.append(ch)
        used += b
    }
    return (sb.toString().trim('_', '.') + ext).ifBlank { stripped.take(64) }
}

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

/** "video/mp4" -> "mp4"; null for unknown or generic types. */
private fun extensionForMime(mime: String?): String? {
    val clean = mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        ?.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: return null
    return runCatching { MimeTypeMap.getSingleton().getExtensionFromMimeType(clean) }.getOrNull()
        ?.takeIf { it.isNotBlank() }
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

internal fun taskMatchesNormalizedUrl(task: DownloadTask, normalizedCandidate: String): Boolean {
    if (normalizedCandidate.isBlank()) return false
    return normalizeComparableUrl(task.url) == normalizedCandidate
}
