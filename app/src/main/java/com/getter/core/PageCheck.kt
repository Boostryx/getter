package com.getter.core

import java.io.BufferedInputStream
import java.util.Locale

/**
 * Tells a web page from a file. Some servers call every file "text/html", and others send a page where a
 * file should be, so how the answer begins counts more than what the server calls it.
 */
internal object PageCheck {
    const val HEAD_BYTES = 512

    private enum class Content { PAGE, FILE, UNCLEAR }

    // Servers call these "text/html" by mistake, and nothing in them shows that they are files.
    private val textFiles = setOf(
        "txt", "srt", "vtt", "ass", "ssa", "sub", "lrc", "csv", "tsv", "json", "log", "md", "nfo", "ini", "cfg", "conf",
        "yaml", "yml", "toml", "sql", "sh", "bat", "ps1", "py", "java", "kt", "c", "h", "cpp", "m3u", "m3u8", "cue", "pem"
    )
    // Not "doc" or "xls": some sites make those out of a page on purpose.
    private val neverPages = setOf(
        "pdf", "epub", "docx", "xlsx", "pptx", "zip", "rar", "7z", "gz", "tgz", "xz", "bz2", "tar", "iso", "img", "apk", "apks", "xapk", "apkm",
        "exe", "msi", "dmg", "deb", "rpm", "jar", "mp4", "mkv", "webm", "avi", "mov", "m4v", "mp3", "m4a", "flac", "ogg", "opus", "wav", "aac",
        "jpg", "jpeg", "png", "gif", "webp", "torrent"
    )
    private val fileStarts = listOf("%PDF-", "{\\rtf", "WEBVTT", "#EXTM3U", "#!/")
    private val pageStarts = listOf("<!doctype html", "<html", "<head", "<body", "<script")
    private val checkPages = listOf("just a moment...", "attention required! | cloudflare", "cf-browser-verification")
    // What servers say when they don't know.
    private val vagueTypes = setOf("", "application/octet-stream", "binary/octet-stream", "application/unknown")

    fun saysPage(contentType: String?): Boolean = typeOf(contentType) in setOf("text/html", "application/xhtml+xml")

    /**
     * [head] is the beginning of a successful answer, or empty if it couldn't be read. [fileName] is the name
     * the server gives the file, which it only does for something that is meant to be saved.
     */
    fun isPage(url: String, contentType: String?, contentEncoding: String?, fileName: String?, head: ByteArray): Boolean {
        val isPacked = !contentEncoding.isNullOrBlank() && !contentEncoding.trim().equals("identity", ignoreCase = true)
        // Whatever the server calls it, a PDF or a ZIP never begins like a page. Mostly it is a page to sign in.
        if (!isPacked && endingOf(fileName?.ifBlank { null } ?: url) in neverPages && startsLikePage(head)) return true
        if (!fileName.isNullOrBlank()) return false
        return when (if (isPacked) Content.UNCLEAR else contentOf(head)) {
            Content.FILE -> false
            Content.PAGE -> saysPage(contentType) || typeOf(contentType) in vagueTypes
            Content.UNCLEAR -> saysPage(contentType) && !(isTextFile(url) && head.isNotEmpty() && !hasPageTags(head))
        }
    }

    fun startsLikePage(head: ByteArray): Boolean = contentOf(head) == Content.PAGE

    /** Reads the beginning without using it up. */
    fun peek(input: BufferedInputStream): ByteArray {
        val head = ByteArray(HEAD_BYTES)
        var size = 0
        input.mark(HEAD_BYTES)
        while (size < head.size) {
            val n = input.read(head, size, head.size - size)
            if (n <= 0) break
            size += n
        }
        input.reset()
        return head.copyOf(size)
    }

    private fun contentOf(head: ByteArray): Content {
        if (head.isEmpty()) return Content.UNCLEAR
        // Text in UTF-16 is full of zeros, like a file.
        val isWideText = head.size >= 2 && (head[0].toInt() and 0xFF) + (head[1].toInt() and 0xFF) == 0xFF + 0xFE
        if (!isWideText && head.any { it in 0..8 || it in 14..26 }) return Content.FILE
        val text = String(head, Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
        if (fileStarts.any { text.startsWith(it) }) return Content.FILE
        val lower = text.lowercase(Locale.ROOT)
        return if (pageStarts.any { lower.startsWith(it) } || checkPages.any { it in lower }) Content.PAGE else Content.UNCLEAR
    }

    // Subtitles have tags too, such as <i>.
    private fun hasPageTags(head: ByteArray): Boolean {
        val lower = String(head, Charsets.UTF_8).lowercase(Locale.ROOT)
        return listOf("<html", "<head", "<body", "<div", "<title", "<meta").any { it in lower }
    }

    private fun isTextFile(url: String): Boolean = endingOf(url) in textFiles

    private fun endingOf(url: String): String =
        url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)

    private fun typeOf(contentType: String?): String = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
}
