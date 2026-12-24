package com.getter.browser

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Base64
import java.util.Locale

// Plain-Kotlin parsers for the browser: data: links, intent:// links, and the Shield's site rules.
// No Android classes here, so they run in JVM unit tests.

/** A parsed `data:` link. The payload stays in [source]; [decodeTo] streams it out. */
class DataUri internal constructor(
    val mimeType: String,
    val charset: String?,
    val isBase64: Boolean,
    /** A `name=` or `filename=` parameter some generators add, already decoded. */
    val suggestedName: String?,
    private val source: String,
    private val payloadStart: Int
) {
    val payloadLength: Int get() = source.length - payloadStart

    /**
     * The decoded size. Exact for base64 without %-escapes (the usual case); otherwise an upper
     * bound, which is what the free-space check needs.
     */
    val estimatedSize: Long by lazy {
        if (!isBase64) return@lazy payloadLength.toLong()
        var chars = 0L
        for (i in payloadStart until source.length) {
            val c = source[i]
            if (c == '%') return@lazy payloadLength.toLong() * 3L / 4L + 3L
            if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '+' || c == '/' || c == '-' || c == '_') chars++
        }
        chars * 3L / 4L
    }

    /** Writes the decoded bytes to [out] and returns how many were written. */
    fun decodeTo(out: OutputStream): Long =
        if (isBase64) decodeBase64(out) else decodePercent(out)

    fun decodeToBytes(): ByteArray = ByteArrayOutputStream().also { decodeTo(it) }.toByteArray()

    private fun decodeBase64(out: OutputStream): Long {
        val decoder = Base64.getDecoder()
        val chunk = StringBuilder(BASE64_CHUNK_CHARS + 4)
        var written = 0L
        var i = payloadStart
        val end = source.length
        while (i < end) {
            var c = source[i]
            if (c == '%' && i + 2 < end) {
                val hi = Character.digit(source[i + 1], 16)
                val lo = Character.digit(source[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    c = ((hi shl 4) or lo).toChar()
                    i += 2
                }
            }
            i++
            val mapped = when (c) {
                in 'A'..'Z', in 'a'..'z', in '0'..'9', '+', '/' -> c
                '-' -> '+'
                '_' -> '/'
                else -> null // whitespace, '=' padding and stray characters
            } ?: continue
            chunk.append(mapped)
            if (chunk.length >= BASE64_CHUNK_CHARS) {
                val bytes = decoder.decode(chunk.toString())
                out.write(bytes)
                written += bytes.size
                chunk.setLength(0)
            }
        }
        if (chunk.isNotEmpty()) {
            val rem = chunk.length % 4
            if (rem == 1) chunk.setLength(chunk.length - 1) // a lone trailing character carries no full byte
            else if (rem != 0) repeat(4 - rem) { chunk.append('=') }
            if (chunk.isNotEmpty()) {
                val bytes = decoder.decode(chunk.toString())
                out.write(bytes)
                written += bytes.size
            }
        }
        return written
    }

    private fun decodePercent(out: OutputStream): Long {
        val bytes = PercentCodec.decodeToBytes(source, payloadStart, source.length)
        out.write(bytes)
        return bytes.size.toLong()
    }

    private companion object {
        // A multiple of 4, so every chunk but the last decodes on its own.
        const val BASE64_CHUNK_CHARS = 64 * 1024
    }
}

object DataUriParser {
    const val DEFAULT_MIME = "text/plain"
    const val FALLBACK_MIME = "application/octet-stream"
    private val mimePattern = Regex("^[a-z0-9][a-z0-9!#$&^_.+-]{0,126}/[a-z0-9][a-z0-9!#$&^_.+-]{0,126}$")

    fun isDataUri(raw: String?): Boolean = raw?.trimStart()?.startsWith("data:", ignoreCase = true) == true

    fun parse(raw: String?): DataUri? {
        if (raw == null) return null
        val source = raw.trimStart()
        if (!source.startsWith("data:", ignoreCase = true)) return null
        val comma = source.indexOf(',', 5)
        if (comma < 0) return null
        val parts = source.substring(5, comma).split(';')
        val rawMime = parts.first().trim().lowercase(Locale.ROOT)
        var isBase64 = false
        var charset: String? = null
        var name: String? = null
        for (part in parts.drop(1)) {
            val p = part.trim()
            if (p.equals("base64", ignoreCase = true)) {
                isBase64 = true
                continue
            }
            val eq = p.indexOf('=')
            if (eq <= 0) continue
            val key = p.substring(0, eq).trim().lowercase(Locale.ROOT)
            val value = PercentCodec.decodeToString(p.substring(eq + 1).trim().trim('"'))
            when (key) {
                "charset" -> charset = value.takeIf { it.isNotBlank() }
                "name", "filename" -> name = value.takeIf { it.isNotBlank() }
            }
        }
        val mime = when {
            rawMime.isEmpty() -> DEFAULT_MIME
            mimePattern.matches(rawMime) -> rawMime
            else -> FALLBACK_MIME
        }
        return DataUri(mime, charset, isBase64, name, source, comma + 1)
    }
}

/** File names for links that carry no server name (data: and blob:). */
object WebFileNames {
    private val extensionByMime = mapOf(
        "text/plain" to "txt",
        "text/html" to "html",
        "text/css" to "css",
        "text/csv" to "csv",
        "text/calendar" to "ics",
        "text/vcard" to "vcf",
        "text/x-vcard" to "vcf",
        "text/javascript" to "js",
        "text/markdown" to "md",
        "text/xml" to "xml",
        "application/xml" to "xml",
        "application/json" to "json",
        "application/pdf" to "pdf",
        "application/zip" to "zip",
        "application/x-zip-compressed" to "zip",
        "application/gzip" to "gz",
        "application/x-7z-compressed" to "7z",
        "application/vnd.rar" to "rar",
        "application/x-rar-compressed" to "rar",
        "application/x-tar" to "tar",
        "application/epub+zip" to "epub",
        "application/rtf" to "rtf",
        "application/msword" to "doc",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.ms-excel" to "xls",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.ms-powerpoint" to "ppt",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "application/vnd.android.package-archive" to "apk",
        "application/x-bittorrent" to "torrent",
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/jpg" to "jpg",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "image/svg+xml" to "svg",
        "image/bmp" to "bmp",
        "image/x-icon" to "ico",
        "image/vnd.microsoft.icon" to "ico",
        "image/avif" to "avif",
        "image/heic" to "heic",
        "audio/mpeg" to "mp3",
        "audio/mp4" to "m4a",
        "audio/aac" to "aac",
        "audio/ogg" to "ogg",
        "audio/wav" to "wav",
        "audio/x-wav" to "wav",
        "audio/webm" to "weba",
        "audio/flac" to "flac",
        "video/mp4" to "mp4",
        "video/webm" to "webm",
        "video/ogg" to "ogv",
        "video/quicktime" to "mov",
        "video/x-matroska" to "mkv",
        "video/mp2t" to "ts",
        "font/woff" to "woff",
        "font/woff2" to "woff2",
        "font/ttf" to "ttf",
        "font/otf" to "otf"
    )

    fun extensionForMime(mimeType: String?): String? =
        mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)?.let { extensionByMime[it] }

    /**
     * Picks a safe file name: the page's own name if it gave one, else [fallbackStem]; adds an
     * extension from [mimeType] when the name has none.
     */
    fun chooseName(vararg candidates: String?, mimeType: String?, fallbackStem: String = "download"): String {
        val picked = candidates.firstNotNullOfOrNull { sanitize(it).takeIf { s -> s.isNotEmpty() } }
            ?: fallbackStem
        val ext = extensionForMime(mimeType)
        val hasExt = picked.substringAfterLast('.', "").let { it.isNotEmpty() && it.length <= 10 && it != picked }
        return when {
            hasExt -> picked
            ext != null -> "$picked.$ext"
            else -> "$picked.bin"
        }
    }

    fun sanitize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val lastSegment = raw.replace('\\', '/').substringAfterLast('/')
        val cleaned = lastSegment
            .replace(Regex("[\\u0000-\\u001F\\u007F\\u202A-\\u202E\\u2066-\\u2069]"), "")
            .replace(Regex("[:*?\"<>|]"), "_")
            .trim(' ', '.')
        return if (cleaned.length <= 180) cleaned else {
            val ext = cleaned.substringAfterLast('.', "").takeIf { it.length in 1..10 }
            val stem = cleaned.take(170)
            if (ext != null) "$stem.$ext" else stem
        }
    }
}

/** What an `intent://` link asks for, read the way Chrome reads it. */
data class IntentUrlInfo(
    val scheme: String?,
    val packageName: String?,
    val action: String?,
    val fallbackUrl: String?,
    /** The link with `intent:` replaced by its scheme, e.g. `whatsapp://send?text=hi`. */
    val dataUrl: String?
)

object IntentUrlParser {
    private const val PLAY_STORE_PACKAGE = "com.android.vending"

    fun isIntentUrl(raw: String?): Boolean = raw?.trimStart()?.startsWith("intent:", ignoreCase = true) == true

    fun parse(raw: String?): IntentUrlInfo? {
        if (raw == null) return null
        val url = raw.trim()
        if (!url.startsWith("intent:", ignoreCase = true)) return null
        val marker = url.indexOf("#Intent;")
        val body = if (marker >= 0) url.substring(7, marker) else url.substring(7)
        var scheme: String? = null
        var pkg: String? = null
        var action: String? = null
        var fallback: String? = null
        if (marker >= 0) {
            val fields = url.substring(marker + 8).substringBefore(";end").split(';')
            for (field in fields) {
                val eq = field.indexOf('=')
                if (eq <= 0) continue
                val key = field.substring(0, eq)
                val value = PercentCodec.decodeToString(field.substring(eq + 1))
                when (key) {
                    "scheme" -> scheme = value.trim().lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }
                    "package" -> pkg = value.trim().takeIf { it.isNotEmpty() }
                    "action" -> action = value.trim().takeIf { it.isNotEmpty() }
                    "S.browser_fallback_url" -> fallback = value.trim().takeIf { it.isNotEmpty() }
                }
            }
        }
        val dataUrl = scheme?.let { s -> if (body.isNotEmpty()) "$s:$body" else null }
        return IntentUrlInfo(scheme, pkg, action, fallback, dataUrl)
    }

    /** The fallback page, if it is a plain web address the tab may load. */
    fun safeFallbackUrl(info: IntentUrlInfo?): String? {
        val candidate = info?.fallbackUrl?.trim() ?: return null
        if (!candidate.startsWith("http://", ignoreCase = true) && !candidate.startsWith("https://", ignoreCase = true)) {
            return null
        }
        if (candidate.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return null
        if (ShieldHostRules.hostOf(candidate).isEmpty()) return null
        return candidate
    }

    fun isPlayStoreTarget(info: IntentUrlInfo?): Boolean =
        info != null && (info.scheme == "market" || info.packageName == PLAY_STORE_PACKAGE)
}

/** Which sites the Shield (and so its ad-hiding CSS) applies to. */
object ShieldHostRules {
    fun hostOf(url: String?): String {
        val raw = url?.trim().orEmpty()
        val schemeEnd = raw.indexOf("://")
        if (schemeEnd <= 0) return ""
        var authority = raw.substring(schemeEnd + 3).substringBefore('/').substringBefore('?').substringBefore('#')
        authority = authority.substringAfterLast('@')
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']').removePrefix("[")
        } else {
            authority.substringBefore(':')
        }
        return host.trim().trimEnd('.').lowercase(Locale.ROOT)
    }

    fun isWhitelisted(host: String, whitelistedHosts: Set<String>): Boolean {
        if (host.isBlank() || whitelistedHosts.isEmpty()) return false
        val normalized = host.lowercase(Locale.ROOT).removePrefix("www.")
        return whitelistedHosts.any { entry ->
            val cleanEntry = entry.trim().lowercase(Locale.ROOT).removePrefix("www.")
            cleanEntry.isNotEmpty() && (normalized == cleanEntry || normalized.endsWith(".$cleanEntry"))
        }
    }

    /** The cosmetic (ad and cookie-banner) CSS applies to web pages while the Shield is on for their site. */
    fun isCosmeticFilterActive(shieldEnabled: Boolean, pageUrl: String?, whitelistedHosts: Set<String>): Boolean {
        if (!shieldEnabled) return false
        val url = pageUrl?.trim().orEmpty()
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return false
        val host = hostOf(url)
        if (host.isEmpty()) return false
        return !isWhitelisted(host, whitelistedHosts)
    }
}

/** Turns the cosmetic rule list (assets/filters/cosmetic_rules.txt) into a stylesheet. */
object CosmeticRules {
    private const val HIDE = "{display:none!important;}"

    fun toCss(ruleList: String): String = buildString {
        ruleList.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("!") }
            .forEach { line ->
                // Each selector gets its own rule: one a browser rejects must not drop the others.
                if (line.contains('{')) append(line) else append(line).append(HIDE)
                append('\n')
            }
    }
}

internal object PercentCodec {
    /** Decodes %XX escapes; other characters are kept as UTF-8. A '+' stays a '+'. */
    fun decodeToBytes(source: String, start: Int = 0, end: Int = source.length): ByteArray {
        val out = ByteArrayOutputStream(maxOf(16, end - start))
        var i = start
        while (i < end) {
            val c = source[i]
            if (c == '%' && i + 2 < end) {
                val hi = Character.digit(source[i + 1], 16)
                val lo = Character.digit(source[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            if (c.code < 0x80) {
                out.write(c.code)
                i++
            } else {
                val cpEnd = if (Character.isHighSurrogate(c) && i + 1 < end) i + 2 else i + 1
                out.write(source.substring(i, cpEnd).toByteArray(Charsets.UTF_8))
                i = cpEnd
            }
        }
        return out.toByteArray()
    }

    fun decodeToString(source: String): String =
        if (source.indexOf('%') < 0) source else String(decodeToBytes(source), Charsets.UTF_8)
}
