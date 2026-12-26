package com.getter.media

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * Runs JavaScript for yt-dlp in a WebView nobody sees. YouTube hides its video links behind code that takes the
 * QuickJS that comes with yt-dlp over half a minute on many phones, and WebView's engine a moment.
 * The other half is `assets/ytdlp/webview_solver.py`.
 */
internal object WebViewScripts {
    private const val SCRIPT_TIMEOUT_MS = 25_000L
    private const val ORIGIN = "https://scripts.getter.invalid"

    // Nothing may be loaded except the script itself, which needs eval.
    private const val PAGE = """<!DOCTYPE html><meta http-equiv="Content-Security-Policy"
        content="default-src 'none'; script-src $ORIGIN 'unsafe-inline' 'unsafe-eval'">
        <script>
        var getterPrinted = [], getterError = null;
        console.log = function (line) { getterPrinted.push(String(line)); };
        window.onerror = function (message) { getterError = String(message); };
        </script>
        <script src="$ORIGIN/script.js"></script>"""
    private const val READ_RESULT = "JSON.stringify({printed: getterPrinted.join('\\n'), error: getterError})"

    // A player takes a lot of memory while it is read, so several downloads take turns.
    private val oneAtATime = Mutex()

    /** Runs [script] and returns what it printed with `console.log`. Throws when it fails or takes too long. */
    suspend fun run(context: Context, script: ByteArray): String = oneAtATime.withLock {
        withContext(Dispatchers.Main) {
            val result = CompletableDeferred<String>()
            val view = scriptView(context.applicationContext, script, result)
            try {
                withTimeout(SCRIPT_TIMEOUT_MS) {
                    view.loadUrl("$ORIGIN/")
                    result.await()
                }
            } catch (e: TimeoutCancellationException) {
                // The browser's tabs can share this process, and a script that never ends would freeze them.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) view.webViewRenderProcess?.terminate()
                throw e
            } finally {
                view.destroy()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun scriptView(context: Context, script: ByteArray, result: CompletableDeferred<String>) = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.safeBrowsingEnabled = false
        webViewClient = object : WebViewClient() {
            // Answers every request itself, so nothing goes to the network.
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                when (request.url.toString()) {
                    "$ORIGIN/" -> WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(PAGE.toByteArray()))
                    "$ORIGIN/script.js" -> WebResourceResponse("text/javascript", "utf-8", ByteArrayInputStream(script))
                    else -> WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

            override fun onPageFinished(view: WebView, url: String) {
                view.evaluateJavascript(READ_RESULT) { raw ->
                    try {
                        result.complete(printedText(raw))
                    } catch (e: Exception) {
                        result.completeExceptionally(e)
                    }
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                result.completeExceptionally(IOException("WebView stopped"))
                return true
            }
        }
    }

    /** [raw] is a JSON string that holds the JSON made by [READ_RESULT]. */
    internal fun printedText(raw: String?): String {
        if (raw == null || raw == "null") throw IOException("The script page didn't load")
        val answer = JSONObject(JSONArray("[$raw]").getString(0))
        val printed = answer.optString("printed")
        if (printed.isEmpty()) throw IOException(if (answer.isNull("error")) "The script printed nothing" else answer.getString("error"))
        return printed
    }
}
