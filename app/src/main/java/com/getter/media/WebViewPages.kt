package com.getter.media

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.getter.browser.BrowserDnsProxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI

/**
 * Reads a page for yt-dlp with a WebView nobody sees, for sites that turn away everything that isn't a browser.
 * Only the page itself is read: none of its scripts run. The other half is `assets/ytdlp/webview_pages.py`.
 */
internal object WebViewPages {
    private const val TIMEOUT_MS = 20_000L
    private const val POLL_MS = 60L

    // Lookups read pages and lists. Anything larger is a video, which must not be read into memory.
    private const val MAX_BYTES = 8 * 1024 * 1024

    private const val FETCH = """
        var getterAnswer = null;
        (async function (q) {
            var options = {method: q.method, headers: q.headers, cache: 'no-store', credentials: q.cookies ? 'same-origin' : 'omit'};
            if (q.body !== null) options.body = Uint8Array.from(atob(q.body), function (c) { return c.charCodeAt(0); });
            if (q.referer && new URL(q.referer).origin === location.origin) {
                options.referrer = q.referer;
                options.referrerPolicy = 'unsafe-url';
            }
            var stop = new AbortController();
            options.signal = stop.signal;
            var page = await fetch(q.url, options), reader = page.body && page.body.getReader(), parts = [], size = 0;
            while (reader) {
                var part = await reader.read();
                if (part.done) break;
                size += part.value.length;
                if (size > $MAX_BYTES) { stop.abort(); throw new Error('The page is too large'); }
                parts.push(part.value);
            }
            // Already unpacked by the browser.
            var headers = {};
            page.headers.forEach(function (value, name) {
                if (name !== 'content-encoding' && name !== 'content-length') headers[name] = value;
            });
            var body = await new Promise(function (done, failed) {
                var file = new FileReader();
                file.onload = function () { done(file.result.substring(file.result.indexOf(',') + 1)); };
                file.onerror = failed;
                file.readAsDataURL(new Blob(parts));
            });
            getterAnswer = JSON.stringify({status: page.status, url: page.url, headers: headers, body: size ? body : ''});
        })"""

    /**
     * Returns the answer as JSON with `status`, `url`, `headers` and `body` (Base64). Throws when there was none.
     * [question] has `url`, `method`, `headers`, `referer` and `body`.
     */
    suspend fun fetch(context: Context, question: JSONObject, browserCookies: Boolean): String {
        val address = URI(question.getString("url"))
        val origin = "${address.scheme}://${address.rawAuthority}/"
        if (address.scheme !in setOf("http", "https") || address.host.isNullOrBlank()) throw IOException("Not a web page")
        val call = JSONObject(question.toString()).put("cookies", browserCookies)
        return withContext(Dispatchers.Main) {
            val stopped = CompletableDeferred<Unit>()
            val ready = CompletableDeferred<Unit>()
            val view = pageView(context.applicationContext, ready, stopped)
            try {
                withTimeout(TIMEOUT_MS) {
                    // An empty page of the same site, so that the site's answer may be read.
                    view.loadDataWithBaseURL(origin, "<!DOCTYPE html>", "text/html", "utf-8", null)
                    ready.await()
                    view.evaluateJavascript(
                        "$FETCH($call).catch(function (e) { getterAnswer = JSON.stringify({error: String(e)}); }); null", null
                    )
                    var answer: String? = null
                    while (answer == null) {
                        delay(POLL_MS)
                        if (stopped.isCompleted) throw IOException("WebView stopped")
                        answer = read(view)
                    }
                    val error = JSONObject(answer).optString("error")
                    if (error.isNotEmpty()) throw IOException(error)
                    answer
                }
            } finally {
                view.destroy()
            }
        }
    }

    private suspend fun read(view: WebView): String? {
        val raw = CompletableDeferred<String?>()
        view.evaluateJavascript("getterAnswer") { raw.complete(it) }
        val text = raw.await() ?: return null
        return if (text == "null") null else JSONArray("[$text]").getString(0)
    }

    /** The user agent of Getter's browser. Some sites tie the cookie of a passed human check to it. */
    private fun browserUserAgent(context: Context) =
        WebSettings.getDefaultUserAgent(context).replace("; wv)", ")").replace("; wv;", ";")

    @SuppressLint("SetJavaScriptEnabled")
    private fun pageView(context: Context, ready: CompletableDeferred<Unit>, stopped: CompletableDeferred<Unit>) =
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.userAgentString = browserUserAgent(context)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    ready.complete(Unit)
                }

                override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String?, realm: String?) {
                    if (!BrowserDnsProxy.answerAuthRequest(handler, host, realm)) handler.cancel()
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    stopped.complete(Unit)
                    ready.complete(Unit)
                    return true
                }
            }
        }
}
