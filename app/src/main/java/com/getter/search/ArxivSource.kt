package com.getter.search

import org.w3c.dom.Element

/** Scientific papers from arXiv, all free to read as a PDF. */
internal object ArxivSource {
    // arXiv ignores these words in its index, so a search that asks for them finds nothing.
    private val ignored = setOf(
        "a", "an", "and", "are", "as", "at", "be", "but", "by", "for", "if", "in", "into", "is", "it", "no", "not", "of", "on",
        "or", "such", "that", "the", "their", "then", "there", "these", "they", "this", "to", "was", "will", "with"
    )

    suspend fun search(query: String): List<SearchResult> {
        val asked = titleQuery(query) ?: return emptyList()
        return parseSearch(SearchHttp.get("https://export.arxiv.org/api/query?max_results=20&sortBy=relevance&search_query=${encodeQuery(asked)}", accept = "application/atom+xml"))
    }

    /** Every word must be in the title; null when no word is left to ask for. */
    internal fun titleQuery(query: String): String? =
        searchWords(query).filter { it !in ignored }.ifEmpty { null }?.joinToString(" AND ") { "ti:$it" }

    internal fun parseSearch(xml: String): List<SearchResult> =
        xmlElements(xml, "entry").mapNotNull { paper ->
            val page = paper.childText("id")?.replaceFirst("http://", "https://") ?: return@mapNotNull null
            val title = paper.childText("title") ?: return@mapNotNull null
            val key = page.substringAfter("/abs/", "").ifEmpty { return@mapNotNull null }
            val authors = paper.children("author").mapNotNull { it.childText("name") }
            SearchResult(
                source = SearchSourceId.ARXIV,
                sourceKey = key,
                title = title,
                subtitle = authors.take(3).joinToString(", ") + if (authors.size > 3) " …" else "",
                pageUrl = page,
                year = paper.childText("published")?.take(4)?.toIntOrNull(),
                freeMark = FreeMark.FREE_TO_READ,
                summary = paper.childText("summary").orEmpty(),
                files = listOf(SearchFile(url = "https://arxiv.org/pdf/$key", fileName = "$title.pdf", label = "PDF", pageUrl = page))
            )
        }
}

/** The elements called [name] anywhere in [xml]. */
internal fun xmlElements(xml: String, name: String): List<Element> {
    // Nothing here uses one, and it could make the reader load other files.
    if (xml.contains("<!DOCTYPE", ignoreCase = true)) throw SearchException(SearchProblem.FAILED)
    val document = try {
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.trim().byteInputStream())
    } catch (e: Exception) {
        throw SearchException(SearchProblem.FAILED, e)
    }
    val found = document.getElementsByTagName(name)
    return (0 until found.length).mapNotNull { found.item(it) as? Element }
}

internal fun Element.children(name: String): List<Element> =
    (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }.filter { it.tagName == name }

/** The text of the first child called [name] on one line, or null when it's missing or empty. */
internal fun Element.childText(name: String): String? =
    children(name).firstOrNull()?.textContent?.replace(Regex("""\s+"""), " ")?.trim()?.ifEmpty { null }
