package com.getter.browser

import com.getter.core.DownloadCategory
import com.getter.core.MdmFileUtils
import com.getter.core.grabbedFileName
import com.getter.core.leadsToFile
import com.getter.core.tr
import com.getter.media.MediaSniffer
import com.getter.media.SniffedMedia
import com.getter.media.StreamKind
import java.util.Locale
import org.json.JSONArray
import org.json.JSONTokener

/** What something on a page is, in the order the list shows it. */
enum class GrabType(private val labelSource: String) {
    VIDEO("Videos"),
    MUSIC("Music"),
    DOCUMENT("Documents"),
    ARCHIVE("Archives"),
    PROGRAM("Programs"),
    FILE("Other files"),
    PICTURE("Pictures"),
    LINK("Links");

    val label: String get() = tr(labelSource)
}

enum class GrabOrder(private val labelSource: String) {
    TYPE("Type"),
    PAGE("Page order"),
    NAME("Name"),
    SIZE("Largest first");

    val label: String get() = tr(labelSource)
}

/** Something on a page that can be downloaded, or a link to another page. */
data class GrabbedItem(
    val url: String,
    val title: String,
    val type: GrabType,
    /** "MP3", or empty when the address doesn't say. */
    val extension: String = "",
    /** Comes in pieces, so its quality is picked in the video window. */
    val isStream: Boolean = false,
    val durationSec: Double = 0.0,
    val width: Int = 0,
    val height: Int = 0,
    val mimeType: String? = null,
    /** The page's player says that [title] is the song's name. */
    val isNamed: Boolean = false,
    /** Only found in the page's code, so there may be nothing at the address. */
    val isGuess: Boolean = false,
    val headers: Map<String, String> = emptyMap()
) {
    val isMedia: Boolean get() = type == GrabType.VIDEO || type == GrabType.MUSIC

    /** Tells one thing from another. Media addresses often get a new signature each time. */
    val key: String get() = if (isMedia) MediaSniffer.dedupeKey(url) else url
}

/** Makes one list of what `page_scan.js` sees on a page and what the page has loaded so far. */
object PageScan {
    private val pictureEndings = setOf("jpg", "jpeg", "png", "webp", "gif", "svg", "bmp", "avif", "ico")

    /** [raw] is the answer of evaluateJavascript: the list as a JSON text, in quotes. */
    fun parse(raw: String?): List<GrabbedItem> {
        val text = runCatching { JSONTokener(raw.orEmpty()).nextValue() as? String }.getOrNull() ?: return emptyList()
        val list = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val o = list.optJSONObject(i) ?: return@mapNotNull null
            itemOf(
                url = o.optString("u"),
                title = o.optString("t").trim(),
                kind = o.optString("k"),
                durationSec = o.optDouble("d", 0.0),
                width = o.optInt("w"),
                height = o.optInt("h")
            )
        }
    }

    internal fun itemOf(url: String, title: String, kind: String, durationSec: Double = 0.0, width: Int = 0, height: Int = 0): GrabbedItem? {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
        val stream = MediaSniffer.classify(url, null)
        val isStream = stream == StreamKind.HLS || stream == StreamKind.DASH
        // Only seen in the page's code or among its requests, so it may be a piece of a stream.
        if ((kind == "text" || kind == "data") && stream == null) return null
        val name = grabbedFileName(title, url)
        val isFile = leadsToFile(url)
        val extension = if (isFile) name.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { it.length <= 5 }.orEmpty() else ""
        val type = when {
            isStream -> GrabType.VIDEO
            kind == "image" || extension in pictureEndings -> GrabType.PICTURE
            else -> when (MdmFileUtils.classifyCategory(if (isFile) name else "", url)) {
                DownloadCategory.VIDEO -> GrabType.VIDEO
                DownloadCategory.MUSIC -> GrabType.MUSIC
                DownloadCategory.DOCUMENTS -> GrabType.DOCUMENT
                DownloadCategory.COMPRESSED -> GrabType.ARCHIVE
                DownloadCategory.PROGRAMS -> GrabType.PROGRAM
                DownloadCategory.GENERAL -> when {
                    kind == "video" || kind == "text" || kind == "data" -> GrabType.VIDEO
                    kind == "audio" || kind == "sound" -> GrabType.MUSIC
                    kind == "file" || isFile -> GrabType.FILE
                    else -> GrabType.LINK
                }
            }
        }
        return GrabbedItem(
            url = url,
            title = title.ifBlank { name },
            type = type,
            extension = extension.uppercase(Locale.ROOT),
            isStream = isStream,
            durationSec = durationSec.takeIf { it.isFinite() && it > 0 } ?: 0.0,
            width = width,
            height = height,
            isNamed = title.isNotBlank() && (kind == "data" || kind == "sound"),
            isGuess = kind == "text" || kind == "data" || kind == "sound"
        )
    }

    /**
     * What the page [loaded] goes first, because it was really played. Streams that the page loaded are left out:
     * one video has many of them, and the video window puts them together.
     */
    fun merge(scanned: List<GrabbedItem>, loaded: List<SniffedMedia>): List<GrabbedItem> {
        val streams = loaded.filter { it.kind != StreamKind.PROGRESSIVE }.mapTo(HashSet()) { it.key }
        val items = LinkedHashMap<String, GrabbedItem>()
        for (media in loaded) {
            if (media.kind != StreamKind.PROGRESSIVE) continue
            val isSound = media.mimeType?.startsWith("audio/", ignoreCase = true) == true
            val item = itemOf(media.url, "", if (isSound) "audio" else "video", media.durationSec) ?: continue
            // An address without a name says nothing, but the page's title does.
            val title = media.name.ifBlank { if (item.extension.isEmpty()) media.pageTitle.ifBlank { item.title } else item.title }
            items[item.key] = item.copy(title = title, isNamed = media.name.isNotBlank(), mimeType = media.mimeType, headers = media.headers)
        }
        for (item in scanned) {
            if (item.isStream && item.key in streams) continue
            val known = items[item.key]
            items[item.key] = when {
                known == null -> item
                // The page knows the name, the player the rest.
                known.headers.isNotEmpty() || known.mimeType != null -> known.copy(
                    title = known.title.takeIf { known.isNamed } ?: item.title.takeIf { it != grabbedFileName("", item.url) && (known.extension.isNotEmpty() || it != known.url) } ?: known.title,
                    durationSec = maxOf(known.durationSec, item.durationSec),
                    width = item.width,
                    height = item.height
                )
                else -> known
            }
        }
        return withoutCopies(items.values.toList())
    }

    /** Lists of songs often have several addresses for each: to play it, to download it. One with a file name is best. */
    private fun withoutCopies(items: List<GrabbedItem>): List<GrabbedItem> {
        fun nameOf(item: GrabbedItem) = item.title.trim().lowercase(Locale.ROOT).takeIf { item.isNamed && item.type == GrabType.MUSIC }
        val best = items.groupBy(::nameOf).filterKeys { it != null }
            .mapValues { (_, same) -> same.firstOrNull { !it.isGuess } ?: same.firstOrNull { it.extension.isNotEmpty() } ?: same.first() }
        return items.filter { item -> nameOf(item)?.let { best[it] === item } ?: true }
    }

    /** Whether the answer to a request for [item] shows that there is no such file. */
    fun isGone(item: GrabbedItem, code: Int, mimeType: String?): Boolean =
        item.isGuess && (code == 404 || code == 410 || code == 400 || mimeType?.contains("text/html", ignoreCase = true) == true)

    /** The server's [mimeType] tells what an address without a file name leads to. */
    fun withType(item: GrabbedItem, mimeType: String?): GrabbedItem {
        val type = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (item.extension.isNotEmpty() || item.type == GrabType.LINK || item.isStream) return item
        val kind = when {
            type.startsWith("audio/") -> GrabType.MUSIC
            type.startsWith("video/") -> GrabType.VIDEO
            type.startsWith("image/") -> GrabType.PICTURE
            else -> return item
        }
        return item.copy(type = kind, mimeType = type, extension = WebFileNames.extensionForMime(type).orEmpty().uppercase(Locale.ROOT))
    }

    /** [sizes] are by [GrabbedItem.key], as far as they are known. */
    fun sorted(items: List<GrabbedItem>, order: GrabOrder, sizes: Map<String, Long>): List<GrabbedItem> = when (order) {
        GrabOrder.PAGE -> items
        GrabOrder.TYPE -> items.sortedBy { it.type }
        GrabOrder.NAME -> items.sortedBy { it.title.lowercase(Locale.getDefault()) }
        GrabOrder.SIZE -> items.sortedWith(compareBy({ it.type == GrabType.LINK }, { -(sizes[it.key] ?: -1L) }))
    }
}
