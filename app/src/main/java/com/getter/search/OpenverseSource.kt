package com.getter.search

import java.util.Locale
import org.json.JSONObject

/** Freely licensed pictures from Flickr, museums and others. */
internal object OpenverseSource {
    private val extensions = setOf("jpg", "jpeg", "png", "gif", "webp", "svg", "tif", "tiff")

    suspend fun search(query: String): List<SearchResult> =
        parseSearch(SearchHttp.get("https://api.openverse.org/v1/images/?page_size=20&q=${encodeQuery(query)}"))

    internal fun parseSearch(json: String): List<SearchResult> = JSONObject(json).optJSONArray("results").objects().mapNotNull { picture ->
        val url = picture.text("url") ?: return@mapNotNull null
        val title = picture.text("title") ?: "Picture"
        val page = picture.text("foreign_landing_url")
        val preview = picture.text("thumbnail") ?: url
        val extension = url.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { it in extensions } ?: "jpg"
        val width = picture.optInt("width")
        val height = picture.optInt("height")
        SearchResult(
            source = SearchSourceId.OPENVERSE,
            sourceKey = picture.text("id") ?: url,
            title = title,
            subtitle = picture.text("creator").orEmpty(),
            imageUrl = preview,
            pageUrl = page ?: url,
            freeMark = if (picture.text("license") in setOf("cc0", "pdm")) FreeMark.NOT_IN_COPYRIGHT else FreeMark.FREE_TO_SHARE,
            files = listOf(
                SearchFile(
                    url = url,
                    fileName = "$title.$extension",
                    label = if (width > 0 && height > 0) "$width × $height" else extension.uppercase(Locale.ROOT),
                    detail = if (width > 0 && height > 0) extension.uppercase(Locale.ROOT) else "",
                    sizeBytes = picture.optLong("filesize", -1L),
                    imageUrl = preview,
                    pageUrl = page
                )
            )
        )
    }
}
