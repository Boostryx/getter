package com.getter.media

import android.annotation.SuppressLint
import android.content.Context
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Build
import android.system.Os
import android.system.OsConstants
import android.util.Log
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Runs JavaScript for yt-dlp in a WebView nobody sees. YouTube hides its video links behind code that takes the
 * QuickJS that comes with yt-dlp over half a minute on many phones, and WebView's engine a moment.
 * The other half is `assets/ytdlp/webview_solver.py`.
 */
internal object WebViewScripts {
    private const val TAG = "GetterMedia"
    private const val SCRIPT_TIMEOUT_MS = 25_000L
    private const val READ_TIMEOUT_MS = 10_000
    private const val MAX_SCRIPT_BYTES = 32 * 1024 * 1024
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

    /** Runs [block] with the path of a socket that runs scripts, or null when it couldn't be opened. */
    suspend fun <T> serving(context: Context, block: suspend (socketPath: String?) -> T): T = coroutineScope {
        val app = context.applicationContext
        // Only this app can open files here, so no other app can send scripts.
        val file = File(app.cacheDir, "js-${UUID.randomUUID().toString().take(8)}")
        val bound = LocalSocket()
        val server = try {
            bound.bind(LocalSocketAddress(file.absolutePath, LocalSocketAddress.Namespace.FILESYSTEM))
            LocalServerSocket(bound.fileDescriptor)
        } catch (e: IOException) {
            Log.w(TAG, "The script socket couldn't be opened: $e")
            null
        }
        val answering = server?.let {
            launch(Dispatchers.IO) {
                while (true) {
                    val client = try { it.accept() } catch (e: IOException) { break }
                    client.use { answer(app, it) }
                }
            }
        }
        try {
            block(if (server != null) file.absolutePath else null)
        } finally {
            // Closing alone doesn't wake up accept().
            runCatching { Os.shutdown(bound.fileDescriptor, OsConstants.SHUT_RDWR) }
            answering?.cancel()
            runCatching { server?.close() }
            runCatching { bound.close() }
            file.delete()
        }
    }

    private suspend fun answer(context: Context, client: LocalSocket) {
        try {
            client.soTimeout = READ_TIMEOUT_MS
            val input = DataInputStream(client.inputStream)
            val length = input.readInt()
            if (length !in 1..MAX_SCRIPT_BYTES) throw IOException("Unexpected script size $length")
            val script = ByteArray(length).also { input.readFully(it) }
            val result = runCatching { run(context, script) }
            result.exceptionOrNull()?.let { if (it is CancellationException && it !is TimeoutCancellationException) throw it }
            result.exceptionOrNull()?.let { Log.w(TAG, "WebView couldn't run a script: $it") }
            val text = result.getOrElse { it.message ?: it.javaClass.simpleName }.toByteArray()
            DataOutputStream(client.outputStream.buffered()).run {
                writeBoolean(result.isSuccess)
                writeInt(text.size)
                write(text)
                flush()
            }
        } catch (e: IOException) {
            // yt-dlp was stopped, or uses QuickJS now.
            Log.w(TAG, "A script request ended early: $e")
        }
    }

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
