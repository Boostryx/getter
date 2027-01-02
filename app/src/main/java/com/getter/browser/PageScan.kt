package com.getter.browser

import com.getter.core.DownloadCategory
import com.getter.core.MdmFileUtils
import com.getter.core.grabbedFileName
import com.getter.core.leadsToFile
import com.getter.core.tr
import com.getter.media.MediaItem
import com.getter.media.MediaSniffer
import com.getter.media.SniffedMedia
import com.getter.media.StreamKind
import java.util.Locale
import org.json.JSONArray
import org.json.JSONTokener
import kotlin.math.abs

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
    val headers: Map<String, String> = emptyMap(),
    /** The qualities of a stream or of a video that the site names, once they are known. */
    val media: MediaItem? = null,
    val pictureUrl: String? = null,
    /** Tells it from others with the same address. */
    val id: String? = null
) {
    /** The page loaded it, so it is most likely what the user came for. */
    val isPlayed: Boolean get() = isStream || headers.isNotEmpty()

    /** Its qualities are still being read. */
    val isReading: Boolean get() = isStream && media == null

    val isMedia: Boolean get() = type == GrabType.VIDEO || type == GrabType.MUSIC

    /** Tells one thing from another. Media addresses often get a new signature each time. */
    val key: String get() = id ?: if (isMedia) MediaSniffer.dedupeKey(url) else url
}

/** What is known of a player whose button was tapped. [address] is empty when it plays a stream. */
class TappedMedia(val address: String, val durationSec: Double)

/** Makes one list of what `page_scan.js` sees on a page and what the page has loaded so far. */
object PageScan {
    private val pictureEndings = setOf("jpg", "jpeg", "png", "webp", "gif", "svg", "bmp", "avif", "ico")
    private val codeAndFeeds = setOf("js", "css", "xml", "rss", "atom")
    private val siteEndings = setOf("com", "net", "org", "info", "app", "dev", "social", "online", "site", "xyz", "club", "live", "cloud", "space", "blog", "tube")
    private val shortFileEndings = setOf("7z", "gz", "xz", "db", "md", "ps", "py", "sh", "so", "rm", "ai", "ts", "nb", "pk")

    /** "github.com/video-dev/hls.js" is the page of a project, and "site.org/@name@other.de" the one of a person. */
    private fun isPageEnding(ending: String): Boolean =
        ending in codeAndFeeds || ending in siteEndings || (ending.length == 2 && ending.all { it.isLetter() } && ending !in shortFileEndings)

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
        val isFile = leadsToFile(url) && !(kind == "link" && isPageEnding(name.substringAfterLast('.').lowercase(Locale.ROOT)))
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
            title = if (title.isBlank() || (extension.isNotEmpty() && isOnlyALabel(title))) grabbedFileName("", url) else title,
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
     * What the page [loaded] goes first, because it was really played, with the newest at the top. [streams] are made
     * by [PageStreams].
     */
    fun merge(scanned: List<GrabbedItem>, loaded: List<SniffedMedia>, streams: List<GrabbedItem> = emptyList(), pageTitle: String = ""): List<GrabbedItem> {
        val items = LinkedHashMap<String, GrabbedItem>()
        streams.associateByTo(items) { it.key }
        for (media in loaded.asReversed()) {
            if (media.kind != StreamKind.PROGRESSIVE) continue
            val isSound = media.mimeType?.startsWith("audio/", ignoreCase = true) == true
            val item = itemOf(media.url, "", if (isSound) "audio" else "video", media.durationSec) ?: continue
            // An address without a name says nothing, but the page's title does.
            val title = media.name.ifBlank { if (item.extension.isEmpty()) media.pageTitle.ifBlank { item.title } else item.title }
            items[item.key] = item.copy(title = title, isNamed = media.name.isNotBlank(), mimeType = media.mimeType, headers = media.headers, pictureUrl = media.song?.coverUrl)
        }
        for (item in scanned) {
            // One whose name hid that it is a stream is among them already.
            if (item.isStream || items[item.key]?.isStream == true) continue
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
        return withoutCopies(named(titled(items.values.toList(), pageTitle)))
    }

    private val lengthOrSize = Regex("[\\d:.,\\s]+(?:[kmg]i?b)?", RegexOption.IGNORE_CASE)
    private val buttonWords = Regex(
        "(?:(?:log ?in|sign in|sign up|click|tap) (?:to|here to) )?(?:free |direct )?(?:download|play|listen|open|save|get|click here|here|link|share url|(?:video|audio|media) player)" +
            "(?: (?:now|here|this|the|for free|free|files?|track|song|audio|video|mp3|mp4|wav|flac|ogg|zip|pdf|apk|hd|link|\\d+p?|kbps))*[:.!]*",
        RegexOption.IGNORE_CASE
    )

    /** "Download 1 file" and "02:14" are written next to files, but say nothing about them. */
    internal fun isOnlyALabel(title: String): Boolean = title.trim().let { lengthOrSize.matches(it) || buttonWords.matches(it) }

    private val technicalWords = Regex("(?i)hls|dash|video|audio|stream|master|index|playlist|source|media|file|play|high|medium|low|avc|vp9|av1|h26[45]|hevc|aac|res|mp4|webm|hd|sd|[a-f0-9]{8,}|[^a-z]+")

    /** "m2-res_480p.mp4" or "a81fc2d09b.mp4". */
    private fun isTechnicalName(title: String): Boolean =
        technicalWords.replace(title.substringBeforeLast('.'), " ").split(' ').none { it.length > 2 }

    private val quality = Regex("(?<![0-9])([0-9]{3,4}p)(?![a-z0-9])", RegexOption.IGNORE_CASE)

    /** "480p", when the address says it. */
    fun qualityIn(url: String): String? = quality.findAll(url.substringBefore('?')).lastOrNull()?.groupValues?.get(1)?.lowercase(Locale.ROOT)

    /** One video is often there as a file for each quality, which only say that. They get the title of the page. */
    private fun titled(items: List<GrabbedItem>, pageTitle: String): List<GrabbedItem> {
        if (pageTitle.isBlank()) return items
        val nameless = items.filter { it.type == GrabType.VIDEO && !it.isStream && !it.isNamed && isTechnicalName(it.title) }
        // Otherwise they are different videos, and the page is about none of them.
        if (nameless.distinctBy { it.url.substringBefore('?').substringBeforeLast('/') }.size != 1) return items
        return items.map { if (it in nameless) it.copy(title = pageTitle, isNamed = true) else it }
    }

    /**
     * Many files that are called the same, in whatever language, are told apart by their own names. Two are mostly the
     * same song in two sizes, and there is no use in names that are the same as well, like "stream.mp3".
     */
    private fun named(items: List<GrabbedItem>): List<GrabbedItem> {
        fun canRename(item: GrabbedItem) = item.extension.isNotEmpty() && !item.isNamed && !item.isStream && item.type != GrabType.PICTURE && item.type != GrabType.LINK
        val often = items.filter(::canRename).groupBy { it.title }
            .filterValues { same -> same.size > 2 && same.distinctBy { grabbedFileName("", it.url) }.size == same.size }.keys
        return items.map { if (it.title in often && canRename(it)) it.copy(title = grabbedFileName("", it.url)) else it }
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
        item.isGuess && (code == 404 || code == 410 || code == 400 || notMedia.any { mimeType?.startsWith(it, ignoreCase = true) == true })

    private val notMedia = listOf("text/html", "text/markdown", "application/json", "image/")

    /** The server's [mimeType] tells what an address without a file name leads to. */
    fun withType(item: GrabbedItem, mimeType: String?): GrabbedItem {
        val type = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (item.type == GrabType.LINK || item.isStream) return item
        // "song.flac" can also be the address of a page that wants a login first.
        if (type == "text/html" && item.headers.isEmpty()) return item.copy(type = GrabType.LINK, extension = "")
        if (item.extension.isNotEmpty()) return item
        val kind = when {
            type.startsWith("audio/") -> GrabType.MUSIC
            type.startsWith("video/") -> GrabType.VIDEO
            type.startsWith("image/") -> GrabType.PICTURE
            else -> return item
        }
        return item.copy(type = kind, mimeType = type, extension = WebFileNames.extensionForMime(type).orEmpty().uppercase(Locale.ROOT))
    }

    /**
     * Which of [items] the player has whose button was tapped. Players of streams have no address of their own, but
     * hardly two videos of a page are equally long.
     */
    fun tapped(items: List<GrabbedItem>, media: TappedMedia): GrabbedItem? {
        if (media.address.isNotEmpty()) {
            val key = MediaSniffer.dedupeKey(media.address)
            items.firstOrNull { MediaSniffer.dedupeKey(it.url) == key }?.let { return it }
        }
        val played = items.filter { it.isPlayed && it.isMedia }
        return played.filter { it.durationSec > 0 && media.durationSec > 0 && abs(it.durationSec - media.durationSec) < 2 }
            .minByOrNull { abs(it.durationSec - media.durationSec) }
            ?: played.singleOrNull()?.takeIf { it.durationSec <= 0 || media.durationSec <= 0 }
    }

    /** [sizes] are by [GrabbedItem.key], as far as they are known. */
    fun sorted(items: List<GrabbedItem>, order: GrabOrder, sizes: Map<String, Long>): List<GrabbedItem> = when (order) {
        GrabOrder.PAGE -> items
        GrabOrder.TYPE -> items.sortedWith(compareBy({ !it.isPlayed }, { it.type }))
        GrabOrder.NAME -> items.sortedBy { it.title.lowercase(Locale.getDefault()) }
        GrabOrder.SIZE -> items.sortedWith(compareBy({ it.type == GrabType.LINK }, { -(sizes[it.key] ?: -1L) }))
    }
}
