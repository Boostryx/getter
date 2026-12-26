package com.getter.search.added

import android.content.Context
import com.getter.search.SearchException
import com.getter.search.SearchProblem
import java.net.URI
import java.time.LocalDate
import kotlinx.coroutines.withTimeoutOrNull

/** What came of trying something a person wants to add. */
sealed interface SourceCheck {
    /** Ready to add. [found] is how many results a first search gave. */
    class Works internal constructor(internal val candidate: Candidate, val found: Int) : SourceCheck {
        val name: String get() = candidate.source.displayName
    }

    /**
     * Getter can read it, but got no results just now, because of [problem] if there was one. It can still be added.
     * [page] is the one with the check, when the site wants to see that a person is there.
     */
    class NotNow internal constructor(internal val candidate: Candidate, val problem: SearchProblem?, val page: String? = null) : SourceCheck {
        val name: String get() = candidate.source.displayName
    }

    /** The server at [address] wants its key; [wasWrong] when it was given another one. */
    class NeedsKey(val address: String, val wasWrong: Boolean) : SourceCheck

    class No(val reason: NoSource) : SourceCheck
}

/** Why something can't be added. The text for each is chosen where it is shown. */
enum class NoSource { NOT_A_LINK, UNREACHABLE, SERVER_UNREACHABLE, WEBSITE, FOLDER, STREMIO, ACCOUNT, THIS_PHONE, UNREADABLE }

internal class Candidate(val source: AddedSource, val siteFile: String? = null)

/** Works out what a link or a file is, and tries it before it is added. */
internal object SourceChecker {
    private const val LIMIT_MS = 50_000L

    suspend fun checkLink(context: Context, typed: String, key: String): SourceCheck {
        val link = linkIn(typed) ?: return SourceCheck.No(if (typed.trim().startsWith("stremio:", true)) NoSource.STREMIO else NoSource.NOT_A_LINK)
        if (isThisPhone(link)) return SourceCheck.No(NoSource.THIS_PHONE)
        if (SearchServer.looksLikeOne(link)) return checkServer(link, key)
        if (isFolder(link)) return SourceCheck.No(NoSource.FOLDER)
        val direct = rawLink(link)
        val answer = try {
            SiteHttp.askAnyway(SiteRequest(direct))
        } catch (_: SearchException) {
            return SourceCheck.No(NoSource.UNREACHABLE)
        }
        val body = answer.body.trimStart()
        return when {
            isJackettPage(answer) -> checkServer(SearchServer.jackettLink(answer.url) ?: link, key)
            answer.status !in 200..299 -> SourceCheck.No(if (looksLikeFile(link)) NoSource.UNREACHABLE else NoSource.WEBSITE)
            body.startsWith("{") && "\"resources\"" in body && "\"catalogs\"" in body -> SourceCheck.No(NoSource.STREMIO)
            body.startsWith("<") -> SourceCheck.No(NoSource.WEBSITE)
            else -> checkFile(context, answer.body, direct)
        }
    }

    /** [link] is where the file came from, or empty for one opened from the phone. */
    suspend fun checkFile(context: Context, text: String, link: String): SourceCheck {
        val file = SiteFile.read(text) ?: return SourceCheck.No(NoSource.UNREADABLE)
        if (file.needsAccount) return SourceCheck.No(NoSource.ACCOUNT)
        val source = AddedSource(
            key = AddedSources.keyOf(file),
            displayName = file.name,
            isServer = false,
            link = link,
            address = file.addresses.first(),
            checkedAt = System.currentTimeMillis()
        )
        return tried(Candidate(source, text)) {
            // Without words, a site shows its newest torrents. A few show something only for a search.
            val newest = AddedSources.searchSite(context, file, source, "", "")
            val (address, results) = if (newest.second.isEmpty()) AddedSources.searchSite(context, file, source, LocalDate.now().year.toString(), newest.first) else newest
            Candidate(source.copy(address = address), text) to results.size
        }
    }

    private suspend fun checkServer(link: String, typedKey: String): SourceCheck {
        val (address, keyInLink) = SearchServer.addressAndKey(link)
        val key = typedKey.trim().ifEmpty { keyInLink }
        val name = try {
            withTimeoutOrNull(LIMIT_MS) { SearchServer.nameOf(address, key) ?: hostOf(address) } ?: return SourceCheck.No(NoSource.SERVER_UNREACHABLE)
        } catch (_: SearchServer.KeyNeeded) {
            return SourceCheck.NeedsKey(address, wasWrong = key.isNotEmpty())
        } catch (_: SearchException) {
            return SourceCheck.No(NoSource.SERVER_UNREACHABLE)
        }
        val source = AddedSource(key = "server:$address", displayName = nameWithSite(name, address), isServer = true, link = address, apiKey = key)
        return try {
            tried(Candidate(source)) { Candidate(source) to SearchServer.search(source, address, key, "").size }
        } catch (_: SearchServer.KeyNeeded) {
            SourceCheck.NeedsKey(address, wasWrong = key.isNotEmpty())
        }
    }

    private suspend fun tried(candidate: Candidate, search: suspend () -> Pair<Candidate, Int>): SourceCheck = try {
        val answer = withTimeoutOrNull(LIMIT_MS) { search() }
        when {
            answer == null -> SourceCheck.NotNow(candidate, SearchProblem.FAILED)
            answer.second == 0 -> SourceCheck.NotNow(answer.first, null)
            else -> SourceCheck.Works(answer.first, answer.second)
        }
    } catch (e: SearchException) {
        SourceCheck.NotNow(candidate, e.problem, e.page)
    }

    // ---- Links ------------------------------------------------------------------------------------------------------

    /** The link in a pasted text. "1337x.to" gets the start it lacks. */
    internal fun linkIn(text: String): String? {
        val typed = text.trim()
        Regex("""https?://\S+""", RegexOption.IGNORE_CASE).find(typed)?.let { return it.value.trimEnd('.', ',', ')', '"') }
        val isAddress = Regex("""[\w-]+(\.[\w-]+)+(:\d+)?(/\S*)?""").matches(typed)
        // A home server has no certificate.
        val isLocal = Regex("""\d+(\.\d+){3}(:\d+)?(/\S*)?|[^/]+\.(local|lan|home)(:\d+)?(/\S*)?""").matches(typed)
        return if (isAddress) (if (isLocal) "http://" else "https://") + typed else null
    }

    /** GitHub and others show a file on a page. This is the link to the file itself. */
    internal fun rawLink(link: String): String {
        val clean = link.substringBefore('#')
        Regex("""https?://(?:www\.)?github\.com/([^/]+)/([^/]+)/(?:blob|raw)/([^?]+).*""", RegexOption.IGNORE_CASE).matchEntire(clean)?.let {
            val (owner, project, path) = it.destructured
            return "https://raw.githubusercontent.com/$owner/$project/$path"
        }
        Regex("""https?://gist\.github\.com/([^/]+)/([0-9a-f]+)/?""", RegexOption.IGNORE_CASE).matchEntire(clean)?.let {
            return "https://gist.githubusercontent.com/${it.groupValues[1]}/${it.groupValues[2]}/raw"
        }
        return clean.replace("/-/blob/", "/-/raw/")
    }

    /** True for a shared link that is meant for Search, not for a download. */
    fun isSiteFileLink(link: String): Boolean = looksLikeFile(link) && ("/definitions/" in link.lowercase())

    /** The folder on GitHub with the files of all sites. */
    fun isSiteFolderLink(link: String): Boolean = isFolder(link) && link.substringBefore('?').trimEnd('/').endsWith("/Definitions", true)

    private fun looksLikeFile(link: String): Boolean =
        link.substringBefore('?').substringBefore('#').lowercase().let { it.endsWith(".yml") || it.endsWith(".yaml") }

    internal fun isFolder(link: String): Boolean = Regex("""https?://(www\.)?github\.com/[^/]+/[^/]+/tree/.+""", RegexOption.IGNORE_CASE).matches(link)

    internal fun isThisPhone(link: String): Boolean = hostOf(link).let { it == "localhost" || it.startsWith("127.") || it == "0.0.0.0" || it == "[::1]" }

    private fun isJackettPage(answer: SiteAnswer): Boolean =
        "/UI/" in answer.url && Regex("""<title>\s*Jackett""", RegexOption.IGNORE_CASE).containsMatchIn(answer.body)

    private fun hostOf(link: String): String = runCatching { URI(link).host }.getOrNull().orEmpty().lowercase()

    /** "Jackett", or "Jackett (nyaasi)" when the link is for one of its sites. */
    internal fun nameWithSite(name: String, address: String): String {
        val site = Regex("""/indexers/([^/]+)/""").find(address)?.groupValues?.get(1)?.takeIf { it != "all" }
        return if (site == null || name.contains(site, ignoreCase = true)) name else "$name ($site)"
    }
}
