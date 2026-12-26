package com.getter.search.added

import com.getter.core.NetworkConnectionFactory
import com.getter.search.SearchCategory
import com.getter.search.SearchException
import com.getter.search.SearchProblem
import com.getter.search.SearchResult
import com.getter.search.SearchSource
import com.getter.search.childText
import com.getter.search.children
import com.getter.search.encodeQuery
import com.getter.search.xmlElements
import java.net.URI

/** Someone's own Jackett or Prowlarr, or any other server that answers in the same way (called Torznab). */
internal object SearchServer {
    /** The server answered, but wants a key, or another one. */
    class KeyNeeded : Exception()

    suspend fun search(source: SearchSource, address: String, key: String, query: String): List<SearchResult> =
        parse(source, ask("${withQuery(address)}t=search&q=${encodeQuery(query)}&limit=100", key))

    suspend fun nameOf(address: String, key: String): String? {
        val answer = ask("${withQuery(address)}t=caps", key)
        if ("<caps" !in answer) throw SearchException(SearchProblem.FAILED)
        val title = xmlElements(answer, "server").firstOrNull()?.getAttribute("title")?.trim()
        return title?.ifEmpty { null }
    }

    private suspend fun ask(url: String, key: String): String {
        val full = if (key.isEmpty()) url else "$url&apikey=${encodeQuery(key)}"
        val answer = SiteHttp.askAnyway(SiteRequest(full, userAgent = NetworkConnectionFactory.APP_USER_AGENT))
        val error = if ("<error" in answer.body) errorCode(answer.body) else null
        return when {
            // 100 to 199 are about the key or the account.
            error in 100..199 || answer.status == 401 -> throw KeyNeeded()
            error != null -> throw SearchException(SearchProblem.FAILED)
            answer.status !in 200..299 -> throw SearchException(SiteHttp.problemOf(answer))
            // Jackett sends people without a key to its sign-in page.
            answer.body.trimStart().startsWith("<!DOCTYPE html", ignoreCase = true) -> throw KeyNeeded()
            else -> answer.body
        }
    }

    private fun errorCode(xml: String): Int? =
        xmlElements(xml, "error").firstOrNull()?.getAttribute("code")?.trim()?.toIntOrNull()

    internal fun parse(source: SearchSource, xml: String): List<SearchResult> = xmlElements(xml, "item").mapNotNull { item ->
        val title = item.childText("title") ?: return@mapNotNull null
        val more = item.children("torznab:attr").associate { it.getAttribute("name").lowercase() to it.getAttribute("value") }
        val enclosure = item.children("enclosure").firstOrNull()
        val links = listOfNotNull(more["magneturl"], item.childText("link"), enclosure?.getAttribute("url"), item.childText("guid"))
        val magnet = links.firstOrNull(::isMagnet)
        val file = links.drop(if (more["magneturl"] == null) 0 else 1).firstOrNull(::isWebLink)
        val hash = infoHash(more["infohash"]) ?: infoHashIn(magnet)
        val torrent = magnet ?: hash?.let { magnetFor(it, title) }
        if (torrent == null && file == null) return@mapNotNull null
        SearchResult(
            source = source,
            sourceKey = hash ?: item.childText("guid") ?: file ?: title,
            title = title,
            pageUrl = listOf(item.childText("comments"), item.childText("guid")).firstOrNull(::isWebLink).orEmpty(),
            // "Sat, 26 Dec 2026 17:52:17 +0000"
            year = yearIn(item.childText("pubDate")),
            contents = (listOfNotNull(more["category"]) + item.children("category").map { it.textContent.trim() })
                .firstNotNullOfOrNull { contentsOfNumber(it) },
            sizeBytes = sizeInBytes(item.childText("size") ?: more["size"] ?: enclosure?.getAttribute("length")),
            seeders = countIn(more["seeders"]),
            // Jackett and Prowlarr can search many sites at once, and name the one each result is from.
            site = item.childText("jackettindexer") ?: item.childText("prowlarrindexer") ?: "",
            files = listOfNotNull(torrent?.let { torrentFile(it, title) }),
            // The server's own link leads to a file or to a magnet, which shows only when it is opened.
            linkPage = if (torrent == null) file else null
        )
    }

    /** The first digit of a category number says what it is. */
    private fun contentsOfNumber(number: String): SearchCategory? = when (number.toIntOrNull()?.div(1000)) {
        1, 4 -> SearchCategory.APPS
        2, 5 -> SearchCategory.VIDEOS
        3 -> if (number == "3030") SearchCategory.BOOKS else SearchCategory.MUSIC
        7 -> SearchCategory.BOOKS
        else -> null
    }

    /** What to open for a result whose link belongs to the server: a magnet link, or the link itself. */
    suspend fun torrentBehind(link: String): String {
        val answer = SiteHttp.askAnyway(SiteRequest(link, userAgent = NetworkConnectionFactory.APP_USER_AGENT))
        if (isMagnet(answer.url)) return answer.url
        if (answer.status !in 200..299) throw SearchException(SiteHttp.problemOf(answer))
        return link
    }

    private fun withQuery(address: String): String = address + (if ('?' in address) "&" else "?")

    /** Splits a pasted link into the address and the key in it. */
    internal fun addressAndKey(link: String): Pair<String, String> {
        val query = link.substringAfter('?', "").split('&').filter { it.isNotEmpty() }
        val key = query.firstOrNull { it.startsWith("apikey=", ignoreCase = true) }?.substringAfter('=').orEmpty()
        val kept = query.filterNot { it.substringBefore('=').lowercase() in setOf("apikey", "t", "q", "limit", "offset", "cat") }
        return (link.substringBefore('?') + if (kept.isEmpty()) "" else kept.joinToString("&", "?")) to key
    }

    /** True for the links that Jackett ("…/results/torznab/") and Prowlarr ("…/3/api") give. */
    internal fun looksLikeOne(link: String): Boolean {
        val path = runCatching { URI(link).path }.getOrNull().orEmpty().trimEnd('/')
        return "/torznab" in path || path.endsWith("/api") || Regex("""[?&]t=(caps|search)""").containsMatchIn(link)
    }

    /** The link for all sites of a Jackett, from the address of its page. */
    internal fun jackettLink(pageAddress: String): String? = runCatching {
        val page = URI(pageAddress)
        "${page.scheme}://${page.rawAuthority}${page.rawPath.orEmpty().substringBefore("/UI").trimEnd('/')}/api/v2.0/indexers/all/results/torznab"
    }.getOrNull()
}
