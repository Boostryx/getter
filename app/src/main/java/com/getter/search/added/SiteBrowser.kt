package com.getter.search.added

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.getter.browser.BrowserDnsProxy
import com.getter.media.WebViewPages
import com.getter.search.SearchException
import com.getter.search.SearchProblem
import java.io.IOException
import java.net.URI
import java.nio.charset.Charset
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.TimeoutCancellationException
import org.json.JSONException
import org.json.JSONObject

/**
 * Asks a site, and does it through the phone's browser engine when the site answers only browsers.
 *
 * Some of those sites first want to see a person in a browser. The search then ends with [SearchProblem.HUMAN_CHECK],
 * and people can let the check run in a small window (`HumanCheckWindow`). Nothing here answers a check for them. The
 * site remembers a passed check in the browser's cookies, which is why they are sent along here.
 */
internal class SiteAsker(context: Context) {
    private val app = context.applicationContext

    suspend fun ask(request: SiteRequest): SiteAnswer {
        val host = hostIn(request.url)
        var asked = request
        if (host !in onlyBrowsers) {
            val answer = SiteHttp.askAnyway(request)
            if (answer.status in 200..299) return answer
            val problem = SiteHttp.problemOf(answer)
            if (problem != SearchProblem.HUMAN_CHECK && answer.status != 403) throw SearchException(problem)
            // The browser engine can't follow a redirect to another address here.
            if (request.form == null && isWebLink(answer.url)) asked = request.copy(url = answer.url)
        }
        if (!BrowserDnsProxy.webViewFollowsSettings()) throw SearchException(SearchProblem.BLOCKED)
        val answer = SiteBrowser.ask(app, asked)
        if (answer.status in 200..299) {
            onlyBrowsers += host
            return answer
        }
        onlyBrowsers -= host
        val problem = SiteHttp.problemOf(answer)
        throw SearchException(problem, page = if (problem == SearchProblem.HUMAN_CHECK) pageToOpen(asked) else null)
    }

    private fun pageToOpen(request: SiteRequest): String =
        if (request.form == null) request.url else URI(safeAddress(request.url)).resolve("/").toString()

    companion object {
        private val onlyBrowsers: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** The file behind [link] when its site answers only browsers. Null for any other site, or without an answer. */
        suspend fun fileFrom(context: Context, link: String): ByteArray? {
            if (hostIn(link) !in onlyBrowsers || !BrowserDnsProxy.webViewFollowsSettings()) return null
            return try {
                // This charset keeps every byte as it is.
                SiteBrowser.ask(context, SiteRequest(link, charset = Charsets.ISO_8859_1))
                    .takeIf { it.status in 200..299 }?.body?.toByteArray(Charsets.ISO_8859_1)
            } catch (_: SearchException) {
                null
            }
        }

        /** The person did the check on [page]. */
        fun onChecked(page: String) {
            onlyBrowsers += hostIn(page)
        }
    }
}

internal object SiteBrowser {
    /** Any answer of the site, also one that says no. */
    suspend fun ask(context: Context, request: SiteRequest): SiteAnswer {
        val form = request.form?.let { encoded(it, request.charset) }
        val headers = JSONObject(request.headers.filterKeys { !it.equals("Referer", true) && !it.equals("Cookie", true) && !it.equals("User-Agent", true) })
        if (form != null) headers.put("Content-Type", "application/x-www-form-urlencoded")
        val question = JSONObject()
            .put("url", safeAddress(request.url))
            .put("method", if (form == null) "GET" else "POST")
            .put("headers", headers)
            .put("referer", request.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value ?: JSONObject.NULL)
            .put("body", form?.let { Base64.getEncoder().encodeToString(it.toByteArray(Charsets.US_ASCII)) } ?: JSONObject.NULL)
        return try {
            answerIn(WebViewPages.fetch(context, question, browserCookies = true), request.charset)
        } catch (e: TimeoutCancellationException) {
            throw SearchException(SearchProblem.FAILED, e)
        } catch (e: IOException) {
            throw SearchException(SearchProblem.FAILED, e)
        } catch (e: JSONException) {
            throw SearchException(SearchProblem.FAILED, e)
        }
    }

    internal fun answerIn(json: String, charset: Charset): SiteAnswer = JSONObject(json).let { answer ->
        val headers = answer.optJSONObject("headers")
        SiteAnswer(
            url = answer.getString("url"),
            body = Base64.getMimeDecoder().decode(answer.optString("body")).toString(charset),
            status = answer.getInt("status"),
            headers = headers?.keys()?.asSequence()?.associate { it.lowercase() to headers.getString(it) }.orEmpty(),
            isFromBrowser = true
        )
    }

    /** A view for a site's check. [onDone] gets true once the site shows its own page, and false when it can't be opened. */
    @SuppressLint("SetJavaScriptEnabled")
    fun checkView(context: Context, page: String, onDone: (Boolean) -> Unit): WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.userAgentString = WebViewPages.browserUserAgent(context)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        // No white flash before the page shows.
        setBackgroundColor(Color.TRANSPARENT)
        webViewClient = CheckClient(hostIn(page), onDone)
    }

    private class CheckClient(private val host: String, private val onDone: (Boolean) -> Unit) : WebViewClient() {
        /** The site refused the page that is being opened. It says so before the page shows, and even before it starts. */
        private var isRefused = false

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, answer: WebResourceResponse) {
            if (request.isForMainFrame) isRefused = true
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            val isCheck = isRefused
            isRefused = false
            if (isCheck || !isWebLink(url) || !isSameSite(hostIn(url), host)) return
            CookieManager.getInstance().flush()
            onDone(true)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) onDone(false)
        }

        /** Stays with the site: what else its pages open are ads. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.isForMainFrame && !isSameSite(hostIn(request.url.toString()), host)

        override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String?, realm: String?) {
            if (!BrowserDnsProxy.answerAuthRequest(handler, host, realm)) handler.cancel()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onDone(false)
            return true
        }
    }
}

internal fun hostIn(url: String): String =
    runCatching { URI(safeAddress(url)).host }.getOrNull().orEmpty().lowercase().removePrefix("www.")

/** "example.org" and "search.example.org" */
internal fun isSameSite(one: String, other: String): Boolean =
    one.isNotEmpty() && other.isNotEmpty() && (one == other || one.endsWith(".$other") || other.endsWith(".$one"))
