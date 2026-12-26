package com.getter.search

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Pictures and sounds from Wikimedia Commons, Wikipedia's library. Everything there may be used and shared. */
internal object CommonsSource {
    // One of the widths Wikimedia keeps ready. Others are refused.
    private const val PREVIEW_WIDTH = 500
    private const val SCREEN_WIDTH = 1920
    private val RETRY_AFTER_MS = listOf(1_500L, 3_000L)

    // Two questions at once make their search say it's busy.
    private val oneAtATime = Mutex()

    private val shownByPhones = setOf("jpg", "jpeg", "png", "gif", "webp")

    suspend fun pictures(query: String): List<SearchResult> = parsePictures(ask("filetype:bitmap|drawing $query", 40))

    suspend fun sounds(query: String): List<SearchResult> = parseSounds(ask("filetype:audio $query", 50))

    // Everything about a file in the one request: Wikimedia allows few of them each minute.
    private suspend fun ask(search: String, count: Int): String = oneAtATime.withLock {
        val url = "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2" +
            "&generator=search&gsrnamespace=6&gsrlimit=$count&gsrsearch=${encodeQuery(search)}" +
            "&prop=imageinfo&iiprop=${encodeQuery("url|size|mime|extmetadata")}&iiurlwidth=$PREVIEW_WIDTH" +
            "&iiextmetadatafilter=${encodeQuery("LicenseShortName|Artist")}"
        for (wait in RETRY_AFTER_MS) {
            val answer = SearchHttp.get(url)
            if (!isBusy(answer)) return answer
            delay(wait)
        }
        SearchHttp.get(url).also { if (isBusy(it)) throw SearchException(SearchProblem.BUSY) }
    }

    /** Their search says so in the answer, not with an error code. */
    internal fun isBusy(json: String): Boolean = JSONObject(json).optJSONObject("error")?.optString("code").orEmpty().contains("busy")

    private class Found(val name: String, val info: JSONObject) {
        val extension = name.substringAfterLast('.', "").lowercase()
        val title = name.substringBeforeLast('.').replace('_', ' ').trim()
        val url = info.text("url")?.substringBefore('?')
        val preview = info.text("thumburl")?.substringBefore('?')
        val page = info.text("descriptionurl") ?: "https://commons.wikimedia.org/wiki/File:${encodePath(name.replace(' ', '_'))}"
        private val about = info.optJSONObject("extmetadata")
        val maker = plainText(about?.optJSONObject("Artist")?.text("value")).takeUnless { it.startsWith("Unknown", ignoreCase = true) }.orEmpty()
        val freeMark = about?.optJSONObject("LicenseShortName")?.text("value").orEmpty().let {
            if (it.startsWith("Public domain", ignoreCase = true) || it.startsWith("CC0") || it.startsWith("PD")) FreeMark.NOT_IN_COPYRIGHT else FreeMark.FREE_TO_SHARE
        }
    }

    private fun found(json: String): List<Found> =
        JSONObject(json).optJSONObject("query")?.optJSONArray("pages").objects().sortedBy { it.optInt("index") }.mapNotNull { page ->
            val info = page.optJSONArray("imageinfo").objects().firstOrNull() ?: return@mapNotNull null
            Found(page.text("title")?.substringAfter(':') ?: return@mapNotNull null, info)
        }

    internal fun parsePictures(json: String): List<SearchResult> = found(json).mapNotNull { file ->
        val url = file.url ?: return@mapNotNull null
        val width = file.info.optInt("width")
        val height = file.info.optInt("height")
        val original = SearchFile(
            url = url,
            fileName = "${file.title}.${file.extension}",
            label = "$width × $height",
            detail = file.extension.uppercase(),
            sizeBytes = file.info.optLong("size", -1L),
            imageUrl = file.preview,
            pageUrl = file.page
        )
        // Drawings can be any size; photos can't be made larger than they are.
        val smaller = file.preview?.takeIf { "${PREVIEW_WIDTH}px-" in it.substringAfterLast('/') && (width > SCREEN_WIDTH || file.extension == "svg") }?.let { preview ->
            val extension = preview.substringAfterLast('.').lowercase()
            SearchFile(
                url = preview.substringBeforeLast('/') + "/" + preview.substringAfterLast('/').replaceFirst("${PREVIEW_WIDTH}px-", "${SCREEN_WIDTH}px-"),
                fileName = "${file.title}.$extension",
                label = if (width > 0) "$SCREEN_WIDTH × ${(SCREEN_WIDTH.toLong() * height + width / 2) / width}" else "$SCREEN_WIDTH",
                detail = extension.uppercase(),
                imageUrl = preview,
                pageUrl = file.page
            )
        }
        SearchResult(
            source = SearchSourceId.COMMONS_PICTURES,
            sourceKey = file.name,
            title = file.title,
            subtitle = file.maker,
            imageUrl = file.preview ?: url,
            pageUrl = file.page,
            freeMark = file.freeMark,
            // A TIFF or SVG opens in few apps, so the ordinary picture comes first.
            files = if (file.extension in shownByPhones) listOfNotNull(original, smaller) else listOfNotNull(smaller, original)
        )
    }

    internal fun parseSounds(json: String): List<SearchResult> = found(json).mapNotNull { file ->
        val url = file.url ?: return@mapNotNull null
        val seconds = file.info.optDouble("duration", 0.0).takeIf { it > 0 }
        if (file.info.optString("mime").endsWith("midi") || isPronunciation(file.title, seconds)) return@mapNotNull null
        SearchResult(
            source = SearchSourceId.COMMONS_SOUNDS,
            sourceKey = file.name,
            title = file.title,
            subtitle = file.maker,
            pageUrl = file.page,
            durationSeconds = seconds?.toInt()?.coerceAtLeast(1),
            freeMark = file.freeMark,
            files = listOf(
                SearchFile(
                    url = url,
                    fileName = "${file.title}.${file.extension}",
                    label = file.extension.uppercase(),
                    sizeBytes = file.info.optLong("size", -1L),
                    pageUrl = file.page
                )
            )
        )
    }

    private val spokenWord = Regex("""^[A-Z][a-z]{1,2}(-[a-zA-Z]{2,4})?-\S.*""")

    /** Wiktionary keeps thousands of single spoken words there: "LL-Q1860 (eng)-…-piano", "En-us-piano". */
    internal fun isPronunciation(title: String, seconds: Double?): Boolean =
        title.startsWith("LL-Q") || (seconds != null && seconds < 5 && spokenWord.matches(title))

    /** The maker comes as a piece of a web page. */
    internal fun plainText(html: String?): String = html.orEmpty()
        .replace(Regex("<[^>]*>"), " ")
        .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        .replace(Regex("""\s+"""), " ").trim().take(80)
}
