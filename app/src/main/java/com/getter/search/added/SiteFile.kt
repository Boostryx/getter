package com.getter.search.added

import com.getter.search.SearchCategory
import com.getter.search.SearchException
import com.getter.search.SearchFile
import com.getter.search.SearchProblem
import com.getter.search.SearchResult
import com.getter.search.SearchSource
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.Charset
import java.time.LocalDate
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings
import org.snakeyaml.engine.v2.schema.FailsafeSchema

private typealias Block = Map<String, Any?>
internal typealias Ask = suspend (SiteRequest) -> SiteAnswer

/**
 * A site file: how to search one torrent site, and where a page has the name, size and link of each result.
 * This is the format Jackett and Prowlarr use. Some parts of it are for other programs and are left out here.
 */
internal class SiteFile private constructor(private val file: Block) {
    val id: String = file["id"].text().orEmpty().ifBlank { file["name"].text().orEmpty() }
    val name: String = file["name"].text().orEmpty().ifBlank { id }

    /** The site's own address first, then its mirrors. */
    val addresses: List<String> = file["links"].list().mapNotNull { it.text() }.filter(::isWebLink)

    private val search = file["search"].block()
    private val download = file["download"].block()
    private val settings = file["settings"].list().map { it.block() }
    private val charset: Charset = file["encoding"].text()?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8

    /** True when the site shows results only to its members. */
    val needsAccount: Boolean =
        file["type"].text() == "private" || settings.any { it["name"].text()?.lowercase() in ACCOUNT_SETTINGS }

    /** True for a site on the internet that anybody can search. */
    val isOpen: Boolean = file["type"].text() == "public" && !needsAccount &&
        addresses.none { SourceChecker.isThisPhone(it) || hostIn(it).endsWith(".i2p") }

    /** "en-US" */
    val language: String = file["language"].text().orEmpty()
    private val description = file["description"].text().orEmpty()

    /** "Movies/HD", "PC/Games", … */
    private val kinds: List<String> = file["caps"].block().let { caps ->
        caps["categorymappings"].list().mapNotNull { it.block()["cat"].text() } + caps["categories"].block().values.mapNotNull { it.text() }
    }

    /** What it is mostly for, as far as the file tells. */
    val topics: Set<SiteTopic> = topicsOf(description, kinds)
    val isForAdults: Boolean = ADULT.containsMatchIn(description) || (kinds.isNotEmpty() && kinds.all { it.startsWith("XXX") })

    private val config: Map<String, String> = settings.mapNotNull { setting ->
        val name = setting["name"].text() ?: return@mapNotNull null
        val value = setting["default"].text().orEmpty()
        name to if (setting["type"].text() == "checkbox") (if (value == "true") "True" else "") else value
    }.toMap()

    private val contents: Map<String, SearchCategory> = buildMap {
        val caps = file["caps"].block()
        for ((number, category) in caps["categories"].block()) contentsOf(category.text())?.let { put(number, it) }
        for (mapping in caps["categorymappings"].list().map { it.block() }) {
            contentsOf(mapping["cat"].text())?.let { put(mapping["id"].text().orEmpty(), it) }
        }
    }

    /** Searches the site at [address], one of [addresses]. An empty [query] gives its newest torrents. */
    suspend fun search(source: SearchSource, query: String, address: String, ask: Ask): List<SearchResult> = reading {
        val keywords = filtered(query, search["keywordsfilters"], template(query, address))
        val pages = pages(keywords, address)
        val answers = supervisorScope {
            pages.map { page ->
                async { runCatching { read(source, ask(page.request), page.type, keywords, address) } }
            }.awaitAll()
        }
        if (answers.none { it.isSuccess }) answers.firstOrNull()?.getOrThrow()
        answers.flatMap { it.getOrDefault(emptyList()) }.distinctBy { it.id }
    }

    /** The torrent behind [link], for sites that have it on a second page. Null when that page doesn't. */
    suspend fun torrentBehind(link: String, title: String, address: String, ask: Ask): String? = reading {
        val template = SiteTemplate { name -> if (name.startsWith("DownloadUri.")) partOf(link, name) else valueOf(name, "", address, emptyMap()) }
        val headers = headers(download["headers"] ?: search["headers"], template)
        val before = download["before"].block()
        val extra = if (before.isEmpty()) null else {
            val path = template.render(before["path"].text().orEmpty())
            ask(request(resolve(address, path), before["method"].text(), values(before["inputs"].block(), template), "", headers))
        }
        val selectors = download["selectors"].list().map { it.block() }
        val hash = download["infohash"].block()
        val usesPage = selectors.any { it["usebeforeresponse"].text() != "true" } || (hash.isNotEmpty() && hash["usebeforeresponse"].text() != "true")
        val page = if (usesPage || extra == null) ask(SiteRequest(link, headers = headers, charset = charset)) else extra
        // Some links turn out to be the magnet itself.
        if (isMagnet(page.url)) return@reading page.url

        fun find(where: Block, usesExtra: Boolean): String? {
            val answer = if (usesExtra && extra != null) extra else page
            return fieldOf(Jsoup.parse(answer.body, answer.url), where, template)?.ifBlank { null }
        }
        if (hash.isNotEmpty()) {
            val usesExtra = hash["usebeforeresponse"].text() == "true"
            infoHash(find(hash["hash"].block(), usesExtra))?.let { return@reading magnetFor(it, find(hash["title"].block(), usesExtra) ?: title) }
        }
        selectors.firstNotNullOfOrNull { find(it, it["usebeforeresponse"].text() == "true") }
            ?.let { if (isMagnet(it)) it else resolve(page.url, it) }
            ?.takeIf { isMagnet(it) || isWebLink(it) }
    }

    /** A mistake in a site file is a problem of that source, not of the app. */
    private suspend fun <T> reading(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: SearchException) {
        throw e
    } catch (e: Exception) {
        throw SearchException(SearchProblem.FAILED, e)
    } catch (e: StackOverflowError) {
        // How a pattern that is too complicated ends.
        throw SearchException(SearchProblem.FAILED, e)
    }

    // ---- Asking -----------------------------------------------------------------------------------------------------

    private class Page(val request: SiteRequest, val type: String)

    private fun pages(keywords: String, address: String): List<Page> {
        val template = template(keywords, address)
        val headers = headers(search["headers"], template)
        val paths = search["paths"].list().map { it.block() }.ifEmpty { listOf(mapOf("path" to search["path"])) }
        val all = paths.map { path ->
            // Only what is filled in is encoded, because the rest is already part of an address.
            val url = resolve(address, template.render(path["path"].text().orEmpty()) { URLEncoder.encode(it, charset.name()) })
            val inputs = (if (path["inheritinputs"].text() == "false") emptyMap() else search["inputs"].block()) + path["inputs"].block()
            val raw = template.render(inputs["\$raw"].text().orEmpty()) { URLEncoder.encode(it, charset.name()) }
            val method = path["method"].text()?.let { template.render(it) }
            Page(request(url, method, values(inputs, template), raw, headers), path["response"].block()["type"].text() ?: "html")
        }
        // Several pages only from sites that don't ask for a pause between them.
        return all.distinctBy { it.request }.take(if ("requestDelay" in file) 1 else MOST_PAGES)
    }

    private fun values(inputs: Block, template: SiteTemplate): List<Pair<String, String>> = inputs
        .filterKeys { it != "\$raw" }
        .map { (name, value) -> name to template.render(value.text().orEmpty()) }
        .filter { it.second.isNotBlank() || search["allowEmptyInputs"].text() == "true" }

    private fun request(url: String, method: String?, values: List<Pair<String, String>>, raw: String, headers: Map<String, String>): SiteRequest {
        if (method.equals("post", ignoreCase = true)) {
            val more = raw.split('&').filter { '=' in it }.map { decoded(it.substringBefore('=')) to decoded(it.substringAfter('=')) }
            return SiteRequest(url, form = more + values, headers = headers, charset = charset)
        }
        val query = listOf(raw.trim('&'), encoded(values, charset)).filter { it.isNotEmpty() }.joinToString("&")
        val full = if (query.isEmpty()) url else url + (if ('?' in url) "&" else "?") + query
        return SiteRequest(full, headers = headers, charset = charset)
    }

    private fun headers(block: Any?, template: SiteTemplate): Map<String, String> =
        block.block().mapValues { (_, value) -> template.render(value.list().firstOrNull().text().orEmpty()) }

    private fun template(keywords: String, address: String, values: Map<String, String> = emptyMap()) =
        SiteTemplate { valueOf(it, keywords, address, values) }

    private fun valueOf(name: String, keywords: String, address: String, values: Map<String, String>): Any? = when {
        name == "Keywords" || name == "Query.Keywords" || name == "Query.Q" -> keywords
        name.startsWith("Result.") -> values[name.removePrefix("Result.")]
        name == "Config.sitelink" -> address
        name.startsWith("Config.") -> config[name.removePrefix("Config.")]
        name == "Categories" -> emptyList<String>()
        name == "True" -> "True"
        name == "Today.Year" -> LocalDate.now().year.toString()
        // Also ".False", which a switch that is off is compared with.
        else -> null
    }

    private fun partOf(link: String, name: String): String? {
        val uri = runCatching { URI(link) }.getOrNull() ?: return null
        val query = uri.rawQuery.orEmpty()
        return when (val part = name.removePrefix("DownloadUri.")) {
            "AbsoluteUri" -> link
            "AbsolutePath" -> uri.rawPath
            "PathAndQuery" -> uri.rawPath + (if (query.isEmpty()) "" else "?$query")
            "Query" -> query
            else -> if (part.startsWith("Query.")) queryValue(link, part.removePrefix("Query.")) else null
        }
    }

    // ---- Reading ----------------------------------------------------------------------------------------------------

    private fun read(source: SearchSource, answer: SiteAnswer, type: String, keywords: String, address: String): List<SearchResult> {
        val rows = search["rows"].block()
        val selector = template(keywords, address).render(rows["selector"].text().orEmpty())
        val found = when (type) {
            "json" -> jsonRows(answer, rows, selector, keywords, address)
            else -> {
                val page = if (type == "xml") Jsoup.parse(answer.body, answer.url, Parser.xmlParser()) else Jsoup.parse(answer.body, answer.url)
                htmlRows(page, rows, selector, keywords, address)
            }
        }
        return found.mapNotNull { result(source, it, answer, address) }
    }

    private fun htmlRows(page: Document, rows: Block, selector: String, keywords: String, address: String): List<Map<String, String>> {
        val count = rows["count"].block()
        if (count.isNotEmpty() && isNone(fieldOf(page, count, template(keywords, address)))) return emptyList()
        val found = page.select(siteSelector(selector))
        // Some sites spread one result over several rows of a table.
        val more = rows["after"].text()?.toIntOrNull() ?: 0
        val remove = rows["remove"].text()
        return found.indices.step(more + 1).map { first ->
            val row = found[first].clone()
            for (next in first + 1..minOf(first + more, found.lastIndex)) found[next].clone().childNodesCopy().forEach { row.appendChild(it) }
            if (remove != null) row.select(siteSelector(remove)).remove()
            fields(keywords, address) { field, template -> fieldOf(row, field, template) }
        }
    }

    private fun fieldOf(row: Element, field: Block, template: SiteTemplate): String? {
        field["text"].text()?.let { return filtered(template.render(it), field["filters"], template) }
        val missing = { field["default"].text()?.let { template.render(it) } }
        val selector = field["selector"].text()?.let { template.render(it) }
        var element = (if (selector == null) row else pick(row, selector)) ?: return missing()
        field["remove"].text()?.let { remove -> element = element.clone().also { it.select(siteSelector(remove)).remove() } }
        val cases = field["case"].block()
        val value = if (cases.isNotEmpty()) {
            cases.entries.firstOrNull { (case, _) -> case == "*" || siteSelector(case).let { element.`is`(it) || element.selectFirst(it) != null } }
                ?.value.text()?.let { template.render(it) }
        } else {
            val attribute = field["attribute"].text()
            when {
                attribute == null -> element.text()
                element.hasAttr(attribute) -> element.attr(attribute)
                else -> null
            }
        }
        return if (value == null) missing() else filtered(value.trim(), field["filters"], template)
    }

    private fun pick(row: Element, selector: String): Element? =
        if (selector == ":root") row.ownerDocument()?.firstElementChild() ?: row else row.selectFirst(siteSelector(selector))

    private fun jsonRows(answer: SiteAnswer, rows: Block, selector: String, keywords: String, address: String): List<Map<String, String>> {
        val body = answer.body.trim()
        val root: Any = try {
            if (body.startsWith("[")) JSONArray(body) else JSONObject(body)
        } catch (e: JSONException) {
            // An empty answer is how some sites say there's nothing. Anything else is not what the file describes.
            if (body.isEmpty()) return emptyList() else throw SearchException(SearchProblem.FAILED, e)
        }
        val count = rows["count"].block()["selector"].text()
        if (count != null && isNone(jsonValue(root, count)?.toString())) return emptyList()
        val list = when (val found = jsonValue(root, selector.substringBefore(":has(").substringBefore(":not(").substringBefore(":contains("))) {
            is JSONArray -> found.items()
            null -> emptyList()
            else -> listOf(found)
        }
        // A film with one torrent for each quality: a result for each, with the film's own values as "..name".
        val inside = rows["attribute"].text()
        val pairs: List<Pair<Any?, Any?>> = if (inside == null) list.map { it to null } else list.flatMap { parent ->
            when (val child = jsonValue(parent, inside)) {
                null -> emptyList()
                is JSONArray -> if (rows["multiple"].text() == "true") child.items().map { it to parent } else listOf(child to parent)
                else -> listOf(child to parent)
            }
        }
        return pairs.map { (row, parent) ->
            fields(keywords, address) { field, template -> jsonFieldOf(row, parent, field, template) }
        }
    }

    private fun jsonFieldOf(row: Any?, parent: Any?, field: Block, template: SiteTemplate): String? {
        field["text"].text()?.let { return filtered(template.render(it), field["filters"], template) }
        val selector = template.render(field["selector"].text().orEmpty())
        val found = if (selector.startsWith("..")) jsonValue(parent, selector.drop(2)) else jsonValue(row, selector)
        val value = when (found) {
            null -> return field["default"].text()?.let { template.render(it) }
            is JSONArray -> found.items().joinToString(",")
            else -> found.toString()
        }
        val cases = field["case"].block()
        return if (cases.isEmpty()) filtered(value, field["filters"], template)
        else (cases[value] ?: cases["*"]).text()?.let { template.render(it) }
    }

    /** Fields are read in order, because one can use those before it. */
    private fun fields(keywords: String, address: String, read: (Block, SiteTemplate) -> String?): Map<String, String> {
        val values = LinkedHashMap<String, String>()
        val template = template(keywords, address, values)
        for ((key, field) in search["fields"].block()) {
            val value = read(field.block(), template) ?: continue
            val name = key.substringBefore('|')
            values[name] = if ("|append" in key) values[name].orEmpty() + value else value
        }
        return values
    }

    private fun result(source: SearchSource, values: Map<String, String>, answer: SiteAnswer, address: String): SearchResult? {
        val pageUrl = answer.url
        val title = values["title"].orEmpty().replace(SPACES, " ").trim().ifEmpty { return null }
        val link = values["download"]?.trim()?.ifEmpty { null }
        val magnet = listOf(values["magnet"], link).firstOrNull(::isMagnet)
        val page = values["details"]?.trim()?.ifEmpty { null }?.let { resolve(pageUrl, it) }?.takeIf(::isWebLink)
        val hash = infoHash(values["infohash"]) ?: infoHashIn(magnet)
        val file = link?.takeUnless(::isMagnet)?.let { resolve(pageUrl, it) }?.takeIf(::isWebLink)
        val isDirect = file != null && download.isEmpty()
        val torrent = when {
            // From the site that just answered, a file is quicker: a magnet link has to find other people first.
            // Not from one that lets only browsers in.
            isDirect && (magnet == null || (hostOf(file) == hostOf(pageUrl) && !answer.isFromBrowser)) -> file
            magnet != null -> magnet
            hash != null -> magnetFor(hash, title)
            else -> null
        }
        if (torrent == null && file == null) return null
        return SearchResult(
            source = source,
            sourceKey = hash ?: page ?: torrent ?: file!!,
            title = title,
            pageUrl = page ?: address,
            year = yearIn(values["date"]),
            contents = contents[values["category"]],
            sizeBytes = sizeInBytes(values["size"]),
            seeders = countIn(values["seeders"]),
            files = listOfNotNull(torrent?.let { torrentFile(it, title) }),
            linkPage = if (torrent == null) file else null
        )
    }

    private fun filtered(text: String, filters: Any?, template: SiteTemplate): String = filters.list().map { it.block() }.fold(text) { value, filter ->
        val args = filter["args"].list().map { template.render(it.text().orEmpty()) }
        val first = args.getOrNull(0).orEmpty()
        val second = args.getOrNull(1).orEmpty()
        when (filter["name"].text()) {
            "re_replace" -> replacePattern(value, first, second)
            "replace" -> if (first.isEmpty()) value else value.replace(first, second)
            "regexp" -> sitePattern(first).find(value)?.let { match -> match.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: match.value }.orEmpty()
            "append" -> value + first
            "prepend" -> first + value
            "trim" -> if (first.isEmpty()) value.trim() else value.trim(*first.toCharArray())
            "split" -> value.split(first).let { parts ->
                val place = second.toIntOrNull() ?: 0
                parts.getOrNull(if (place < 0) parts.size + place else place).orEmpty()
            }
            "querystring" -> queryValue(value, first)
            "tolower" -> value.lowercase()
            "toupper" -> value.uppercase()
            "urldecode" -> decoded(value)
            "urlencode" -> URLEncoder.encode(value, charset.name())
            "htmldecode" -> Parser.unescapeEntities(value, false)
            "base64decode" -> runCatching { String(Base64.getMimeDecoder().decode(value), Charsets.UTF_8) }.getOrDefault("")
            // The rest are for dates and names in other programs. Dates are only read for their year.
            else -> value
        }
    }

    private fun queryValue(link: String, name: String): String =
        link.substringAfter('?', "").split('&').firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")?.let(::decoded).orEmpty()

    private fun decoded(text: String): String = runCatching { URLDecoder.decode(text, charset.name()) }.getOrDefault(text)

    companion object {
        private const val MOST_PAGES = 3
        private val SPACES = Regex("""\s+""")
        private val ADULT = Regex("""\b3X\b|\bXXX\b|\bJAV\b|porn|hentai|\badult\b""", RegexOption.IGNORE_CASE)
        private val ACCOUNT_SETTINGS = setOf("username", "password", "cookie", "apikey", "passkey", "pid", "rsskey", "2facode")

        /** Null when [text] is not a site file. */
        fun read(text: String): SiteFile? {
            val content = try {
                val settings = LoadSettings.builder().setSchema(FailsafeSchema()).setAllowDuplicateKeys(true).build()
                Load(settings).loadFromString(text.removePrefix("\uFEFF"))
            } catch (_: Exception) {
                return null
            }
            val search = content.block()["search"].block()
            if (search["fields"].block().isEmpty() || search["rows"].block().isEmpty()) return null
            return SiteFile(content.block()).takeIf { it.id.isNotBlank() && it.addresses.isNotEmpty() }
        }
    }
}

internal fun torrentFile(link: String, title: String) = SearchFile(url = link, fileName = "$title.torrent", label = "Torrent", isTorrent = true)

private fun hostOf(url: String?): String? = runCatching { URL(url).host.lowercase().removePrefix("www.") }.getOrNull()

private fun resolve(base: String, link: String): String =
    if (isMagnet(link)) link else runCatching { URL(URL(base), link).toString() }.getOrDefault(link)

private fun isNone(count: String?): Boolean = count == null || count.trim().toLongOrNull()?.let { it < 1 } ?: false

/** "$[0].id", "data.movies" or ".": the part of JSON the files use. */
private fun jsonValue(from: Any?, path: String): Any? {
    var value = from
    for (part in path.trim().removePrefix("$").split('.')) {
        val name = part.substringBefore('[')
        if (name.isNotEmpty()) value = (value as? JSONObject)?.opt(name)
        for (place in PLACE.findAll(part)) value = (value as? JSONArray)?.opt(place.groupValues[1].toInt())
    }
    return value.takeUnless { it == JSONObject.NULL }
}

private val PLACE = Regex("""\[(\d+)]""")

private fun JSONArray.items(): List<Any?> = (0 until length()).map { opt(it) }

@Suppress("UNCHECKED_CAST")
private fun Any?.block(): Block = this as? Map<String, Any?> ?: emptyMap()

private fun Any?.list(): List<Any?> = when (this) {
    null -> emptyList()
    is List<*> -> this
    else -> listOf(this)
}

private fun Any?.text(): String? = (this as? String)
