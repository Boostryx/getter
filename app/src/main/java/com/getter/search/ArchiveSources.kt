package com.getter.search

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Books anyone may read in full. Open Library lists them; the files are on archive.org. */
internal object OpenLibrarySource {
    suspend fun search(query: String): List<SearchResult> {
        val q = encodeQuery("$query ebook_access:public")
        val fields = "key,title,author_name,first_publish_year,cover_i,ia"
        return parseSearch(SearchHttp.get("https://openlibrary.org/search.json?q=$q&limit=30&fields=$fields"))
    }

    internal fun parseSearch(json: String): List<SearchResult> =
        JSONObject(json).optJSONArray("docs").objects().mapNotNull { doc ->
            val key = doc.text("key") ?: return@mapNotNull null
            val copies = doc.optJSONArray("ia").strings()
            if (copies.isEmpty()) return@mapNotNull null
            SearchResult(
                source = SearchSourceId.OPEN_LIBRARY,
                sourceKey = key.substringAfterLast('/'),
                title = doc.text("title") ?: return@mapNotNull null,
                subtitle = doc.optJSONArray("author_name").strings().firstOrNull().orEmpty(),
                imageUrl = doc.optLong("cover_i").takeIf { it > 0 }?.let { "https://covers.openlibrary.org/b/id/$it-M.jpg" }
                    ?: ArchiveOrg.imageUrl(copies.first()),
                pageUrl = "https://openlibrary.org$key",
                year = doc.optInt("first_publish_year").takeIf { it > 0 },
                freeMark = FreeMark.FREE_TO_READ,
                archiveIds = copies.sortedBy { ArchiveOrg.looksLent(it) }
            )
        }
}

internal object ArchiveBooksSource {
    suspend fun search(query: String): List<SearchResult> {
        // Lent and print-disabled books can't be downloaded; court papers drown out everything else.
        val q = "${ArchiveOrg.titleQuery(query)} AND mediatype:texts AND NOT collection:(inlibrary OR printdisabled OR usfederalcourts)"
        return ArchiveOrg.parseSearch(SearchHttp.get(ArchiveOrg.searchUrl(q)), SearchSourceId.ARCHIVE_BOOKS)
    }
}

internal object ArchiveVideosSource {
    suspend fun search(query: String): List<SearchResult> {
        // Copies of YouTube and Twitch videos are left out: YouTube itself is searched too.
        val q = "${ArchiveOrg.titleQuery(query)} AND mediatype:movies AND NOT identifier:(youtube-* OR twitch-*)"
        return ArchiveOrg.parseSearch(SearchHttp.get(ArchiveOrg.searchUrl(q)), SearchSourceId.ARCHIVE_VIDEOS)
    }
}

internal object ArchiveMusicSource {
    // Whole collections that someone put in one item. Nobody downloads those from a phone.
    private const val LARGEST = 20_000_000_000L

    suspend fun search(query: String): List<SearchResult> {
        // Much of the music there was uploaded without permission, so only what says it may be shared is shown.
        val q = "${ArchiveOrg.titleOrMakerQuery(query)} AND mediatype:audio AND ${ArchiveOrg.FREE_LICENCE} AND item_size:[1 TO $LARGEST]"
        return ArchiveOrg.parseSearch(SearchHttp.get(ArchiveOrg.searchUrl(q)), SearchSourceId.ARCHIVE_MUSIC)
    }
}

/** What the archive.org sources share: the search, the licence check and the list of files. */
internal object ArchiveOrg {
    private const val LAST_PUBLIC_DOMAIN_YEAR = 1930
    private const val MAX_FILES = 60

    /** Also covers what is no longer in copyright, which has an address there too. */
    const val FREE_LICENCE = "licenseurl:*creativecommons.org*"

    fun imageUrl(id: String): String = "https://archive.org/services/img/${encodePath(id)}"

    /** Scans with "0000" in the name are mostly lent out, not free to download, so they're tried last. */
    fun looksLent(id: String): Boolean = "0000" in id

    /** Every word must be in the title. Characters with a meaning in the search language are dropped. */
    fun titleQuery(query: String): String {
        val words = wordsOf(query)
        return if (words.isEmpty()) "title:(\"\")" else "title:(${words.joinToString(" AND ")})"
    }

    /** Music is looked for by its artist as often as by its name. */
    fun titleOrMakerQuery(query: String): String {
        val words = wordsOf(query)
        return if (words.isEmpty()) titleQuery(query) else words.joinToString(" AND ") { "(title:$it OR creator:$it)" }
    }

    private fun wordsOf(query: String): List<String> =
        query.split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotBlank() }.map { it.lowercase(Locale.ROOT) }

    fun searchUrl(q: String): String {
        val fields = listOf("identifier", "title", "creator", "year", "licenseurl", "possible-copyright-status", "runtime", "mediatype", "item_size")
            .joinToString("") { "&fl%5B%5D=$it" }
        return "https://archive.org/advancedsearch.php?output=json&rows=40&sort%5B%5D=downloads+desc$fields&q=${encodeQuery(q)}"
    }

    fun parseSearch(json: String, source: SearchSourceId): List<SearchResult> =
        JSONObject(json).optJSONObject("response")?.optJSONArray("docs").objects().mapNotNull { doc ->
            val id = doc.text("identifier") ?: return@mapNotNull null
            val year = doc.text("year")?.toIntOrNull()
            SearchResult(
                source = source,
                sourceKey = id,
                title = doc.firstText("title") ?: return@mapNotNull null,
                subtitle = doc.firstText("creator").orEmpty(),
                imageUrl = imageUrl(id),
                pageUrl = "https://archive.org/details/${encodePath(id)}",
                year = year,
                durationSeconds = doc.firstText("runtime")?.let(::secondsOf),
                freeMark = freeMark(doc.firstText("licenseurl"), doc.firstText("possible-copyright-status")),
                isOld = year != null && year <= LAST_PUBLIC_DOMAIN_YEAR,
                archiveIds = listOf(id),
                contents = contentsOf(doc.text("mediatype")),
                sizeBytes = doc.optLong("item_size", -1L)
            )
        }

    private fun contentsOf(mediaType: String?): SearchCategory? = when (mediaType) {
        "texts" -> SearchCategory.BOOKS
        "movies" -> SearchCategory.VIDEOS
        "audio", "etree" -> SearchCategory.MUSIC
        "image" -> SearchCategory.PICTURES
        "software" -> SearchCategory.APPS
        else -> null
    }

    private fun freeMark(licence: String?, copyrightStatus: String?): FreeMark? = when {
        copyrightStatus == "NOT_IN_COPYRIGHT" -> FreeMark.NOT_IN_COPYRIGHT
        licence == null -> null
        "publicdomain" in licence || "government-works" in licence -> FreeMark.NOT_IN_COPYRIGHT
        // Every Creative Commons licence allows passing the work on.
        "creativecommons.org" in licence -> FreeMark.FREE_TO_SHARE
        else -> null
    }

    /** "1:02:03", "9:56" or "00:09:56.5"; null for anything else. */
    fun secondsOf(runtime: String): Int? {
        val parts = runtime.trim().substringBefore('.').split(':')
        if (parts.size !in 2..3) return null
        val numbers = parts.map { it.toIntOrNull() ?: return null }
        return numbers.fold(0) { total, part -> total * 60 + part }.takeIf { it > 0 }
    }

    /** The first copy that can be downloaded. */
    suspend fun files(result: SearchResult): List<SearchFile> {
        var failure: SearchException? = null
        for (id in result.archiveIds.take(4)) {
            try {
                val files = parseFiles(SearchHttp.get("https://archive.org/metadata/${encodePath(id)}"), id, result)
                if (files.isNotEmpty()) return files
            } catch (e: SearchException) {
                failure = e
            }
        }
        failure?.let { throw it }
        return emptyList()
    }

    fun parseFiles(json: String, id: String, result: SearchResult): List<SearchFile> {
        val item = JSONObject(json)
        if (item.optJSONObject("metadata")?.optString("access-restricted-item") == "true") return emptyList()
        val files = item.optJSONArray("files").objects().filterNot { it.optString("private") == "true" }
        return when (result.category) {
            SearchCategory.BOOKS -> bookFiles(files, id, result)
            SearchCategory.MUSIC -> audioFiles(files, id, result)
            else -> videoFiles(files, id, result)
        }
    }

    private val bookFormats = listOf("epub", "pdf", "mobi", "azw3", "fb2", "cbz", "cbr", "djvu")

    private fun bookFiles(files: List<JSONObject>, id: String, result: SearchResult): List<SearchFile> {
        val books = files.mapNotNull { file ->
            val name = file.text("name") ?: return@mapNotNull null
            val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            // "encrypted" files open only in a lending app, and "_bw" and "_text" are lesser copies of the same PDF.
            if (extension !in bookFormats || file.optString("format").contains("encrypted", true)) return@mapNotNull null
            if (extension == "pdf" && (name.endsWith("_bw.pdf") || name.endsWith("_text.pdf")) && files.count { it.optString("name").endsWith(".pdf") } > 1) return@mapNotNull null
            Triple(extension, name, file)
        }.sortedWith(compareBy({ bookFormats.indexOf(it.first) }, { it.second }))
        // One book in several formats takes the book's name; a set of books keeps each file's own.
        val oneBook = books.groupBy { it.first }.values.all { it.size == 1 }
        return books.take(MAX_FILES).map { (extension, name, file) ->
            searchFile(
                id, name, file, result,
                label = extension.uppercase(Locale.ROOT),
                detail = if (oneBook) "" else baseName(name),
                saveAs = if (oneBook) "${result.title}.$extension" else name.substringAfterLast('/')
            )
        }
    }

    private val videoExtensions = setOf("mp4", "mkv", "webm", "avi", "mov", "ogv", "mpg", "mpeg", "m4v")

    private fun videoFiles(files: List<JSONObject>, id: String, result: SearchResult): List<SearchFile> {
        val videos = files.mapNotNull { file ->
            val name = file.text("name") ?: return@mapNotNull null
            val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (extension in videoExtensions) Triple(extension, name, file) else null
        }
        // Copies archive.org made of one upload name it in "original". That can also be a torrent the upload came from.
        val uploads = videos.map { it.second }.toSet()
        val groups = videos.groupBy { (_, name, file) -> (file.text("original")?.takeIf { it in uploads } ?: name).substringBeforeLast('.') }
        val oneVideo = groups.size <= 1
        return groups.entries.sortedBy { it.key }.flatMap { (_, copies) ->
            // MP4 plays everywhere, so it comes first; then the sharpest.
            copies.sortedWith(compareBy({ it.first != "mp4" }, { -it.third.optString("height").toIntOr(0) }, { -it.third.sizeBytes() }))
        }.take(MAX_FILES).map { (extension, name, file) ->
            val height = file.optString("height").toIntOr(0)
            searchFile(
                id, name, file, result,
                label = if (height > 0) "${height}p ${extension.uppercase(Locale.ROOT)}" else extension.uppercase(Locale.ROOT),
                detail = if (oneVideo) "" else baseName(name),
                saveAs = if (oneVideo) "${result.title}.$extension" else name.substringAfterLast('/')
            )
        }
    }

    // Best for a phone first.
    private val audioFormats = listOf("mp3", "m4a", "ogg", "oga", "opus", "aac", "flac", "wav")

    /** One file for each track, and all of them in one ZIP when there are several. */
    private fun audioFiles(files: List<JSONObject>, id: String, result: SearchResult): List<SearchFile> {
        val sounds = files.mapNotNull { file ->
            val name = file.text("name") ?: return@mapNotNull null
            val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (extension in audioFormats) Triple(extension, name, file) else null
        }
        val uploads = sounds.map { it.second }.toSet()
        val tracks = sounds.groupBy { (_, name, file) -> (file.text("original")?.takeIf { it in uploads } ?: name).substringBeforeLast('.') }
            .map { (_, copies) -> copies.sortedWith(compareBy({ audioFormats.indexOf(it.first) }, { -it.third.sizeBytes() })).first() }
            // "3/12" or "3"
            .sortedWith(compareBy({ it.third.optString("track").substringBefore('/').toIntOr(Int.MAX_VALUE) }, { it.second }))
        val single = tracks.size == 1
        val perTrack = tracks.take(MAX_FILES).map { (extension, name, file) ->
            searchFile(
                id, name, file, result,
                label = if (single) extension.uppercase(Locale.ROOT) else file.text("title") ?: baseName(name),
                detail = if (single) "" else extension.uppercase(Locale.ROOT),
                saveAs = if (single) "${result.title}.$extension" else name.substringAfterLast('/')
            )
        }
        val format = tracks.map { it.third.optString("format") }.distinct().singleOrNull()?.ifEmpty { null }
        if (single || format == null) return perTrack
        val zip = SearchFile(
            url = "https://archive.org/compress/${encodePath(id)}/formats=${encodePath(format)}&file=/${encodePath(id)}.zip",
            fileName = "${result.title}.zip",
            label = "ZIP",
            sizeBytes = tracks.sumOf { it.third.sizeBytes().coerceAtLeast(0) }.takeIf { it > 0 } ?: -1L,
            imageUrl = result.imageUrl,
            pageUrl = "https://archive.org/details/${encodePath(id)}",
            tracks = tracks.size
        )
        return listOf(zip) + perTrack
    }

    private fun searchFile(id: String, name: String, file: JSONObject, result: SearchResult, label: String, detail: String, saveAs: String) =
        SearchFile(
            url = "https://archive.org/download/${encodePath(id)}/${name.split('/').joinToString("/") { encodePath(it) }}",
            fileName = saveAs,
            label = label,
            detail = detail,
            sizeBytes = file.sizeBytes(),
            imageUrl = result.imageUrl,
            pageUrl = "https://archive.org/details/${encodePath(id)}"
        )

    private fun baseName(path: String): String = path.substringAfterLast('/').substringBeforeLast('.')
    private fun JSONObject.sizeBytes(): Long = optString("size").toLongOrNull() ?: -1L
    private fun String.toIntOr(other: Int): Int = toIntOrNull() ?: other
}

internal fun JSONArray?.objects(): List<JSONObject> = this?.let { array -> (0 until array.length()).mapNotNull { array.optJSONObject(it) } }.orEmpty()

internal fun JSONArray?.strings(): List<String> =
    this?.let { array -> (0 until array.length()).map { array.optString(it) } }.orEmpty().filter { it.isNotBlank() && it != "null" }

/** The text at [key], or null when it's missing, empty or null. */
internal fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).trim().ifEmpty { null }

/** archive.org gives a single value or a list, depending on the item. */
internal fun JSONObject.firstText(key: String): String? = optJSONArray(key)?.strings()?.firstOrNull() ?: if (optJSONArray(key) != null) null else text(key)
