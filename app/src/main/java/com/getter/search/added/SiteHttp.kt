package com.getter.search.added

import com.getter.core.NetworkConnectionFactory
import com.getter.search.SearchException
import com.getter.search.SearchHttp
import com.getter.search.SearchProblem
import com.getter.search.readAll
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset

internal data class SiteRequest(
    val url: String,
    /** Sent as a form when there is one. */
    val form: List<Pair<String, String>>? = null,
    val headers: Map<String, String> = emptyMap(),
    val charset: Charset = Charsets.UTF_8,
    val userAgent: String? = null
)

/** [url] is where the answer came from, after any redirects. It can be a magnet link, which has no [body]. */
internal class SiteAnswer(
    val url: String,
    val body: String,
    val status: Int = 200,
    /** With small letters in the names. */
    val headers: Map<String, String> = emptyMap(),
    /** It came through the browser engine, because the site refuses other connections. */
    val isFromBrowser: Boolean = false
)

/** Asks the sites that were added, over the app's connection settings (proxy, DNS). Never sends the browser's cookies. */
internal object SiteHttp {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_BYTES = 6 * 1024 * 1024
    /** Cloudflare says so when its answer is a check. */
    private const val CHECK_HEADER = "cf-mitigated"
    private val HUMAN_CHECKS = listOf("Just a moment...", "_cf_chl_opt", "DDoS-Guard", "ddos-guard")

    suspend fun ask(request: SiteRequest): SiteAnswer = SearchHttp.request {
        val answer = read(request)
        if (answer.status !in 200..299) throw SearchException(problemOf(answer))
        answer
    }

    /** Also returns answers that say no, for servers that explain why. */
    suspend fun askAnyway(request: SiteRequest): SiteAnswer = SearchHttp.request { read(request) }

    internal fun problemOf(answer: SiteAnswer): SearchProblem = when {
        answer.status !in setOf(403, 429, 503) -> SearchHttp.problemFor(answer.status, null)
        answer.headers[CHECK_HEADER] == "challenge" || HUMAN_CHECKS.any { it in answer.body } -> SearchProblem.HUMAN_CHECK
        else -> SearchHttp.problemFor(answer.status, null)
    }

    private fun read(request: SiteRequest): SiteAnswer {
        var url = request.url
        var form = request.form
        val recovery = NetworkConnectionFactory.ConnectRecovery()
        var redirects = 0
        while (true) {
            val conn = open(url, form, request)
            try {
                val status = try {
                    if (form != null) conn.outputStream.use { it.write(encoded(form.orEmpty(), request.charset).toByteArray(Charsets.US_ASCII)) }
                    conn.responseCode
                } catch (e: IOException) {
                    if (recovery.canRetry(conn, url, e)) continue
                    throw e
                }
                val location = conn.getHeaderField("Location")
                if (status !in REDIRECTS || location.isNullOrBlank()) {
                    val body = (if (status < 400) conn.inputStream else conn.errorStream)?.readAll(MAX_BYTES)
                    val check = conn.getHeaderField(CHECK_HEADER)?.let { mapOf(CHECK_HEADER to it.lowercase()) }.orEmpty()
                    return SiteAnswer(url, body?.toString(request.charset).orEmpty(), status, check)
                }
                if (isMagnet(location)) return SiteAnswer(location, "")
                if (++redirects > MAX_REDIRECTS) throw IOException("Too many redirects")
                url = URL(URL(url), location).toString()
                // As browsers do: the answer to a form is a page to open.
                if (status != 307 && status != 308) form = null
            } finally {
                runCatching { conn.disconnect() }
            }
        }
    }

    private fun open(url: String, form: List<Pair<String, String>>?, request: SiteRequest): HttpURLConnection {
        if (!isWebLink(url)) throw IOException("Not a web address")
        return NetworkConnectionFactory.openConnection(safeAddress(url)).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", request.userAgent ?: NetworkConnectionFactory.defaultUserAgent(this.url.host))
            setRequestProperty("Accept", "*/*")
            setRequestProperty("Accept-Language", "en-US,en;q=0.8")
            request.headers.forEach { (name, value) -> if (name.isNotBlank() && value.isNotBlank()) setRequestProperty(name, value) }
            if (form != null) {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
        }
    }

    private val REDIRECTS = setOf(301, 302, 303, 307, 308)
}

/** Encodes the characters that browsers allow in an address, but servers don't. */
internal fun safeAddress(url: String): String = NOT_IN_ADDRESSES.replace(url) { URLEncoder.encode(it.value, "UTF-8").replace("+", "%20") }

private val NOT_IN_ADDRESSES = Regex("""[^\x21-\x7E]+|[|\[\]{}"<>^`\\]+""")

internal fun encoded(values: List<Pair<String, String>>, charset: Charset): String =
    values.joinToString("&") { (name, value) -> URLEncoder.encode(name, charset.name()) + "=" + URLEncoder.encode(value, charset.name()) }
