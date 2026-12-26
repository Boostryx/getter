package com.getter.media

import android.content.Context
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.system.Os
import android.system.OsConstants
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

/** Answers the plugins in `assets/ytdlp` while yt-dlp runs: scripts for [WebViewScripts], pages for [WebViewPages]. */
internal object YtdlpHelper {
    private const val TAG = "GetterMedia"
    private const val READ_TIMEOUT_MS = 10_000
    private const val MAX_QUESTION_BYTES = 32 * 1024 * 1024

    /**
     * Runs [block] with the path of the socket, or null when it couldn't be opened.
     * Pages are sent with the browser's cookies only when [browserCookies] is true.
     */
    suspend fun <T> serving(
        context: Context,
        browserCookies: Boolean = false,
        block: suspend (socketPath: String?) -> T
    ): T = coroutineScope {
        val app = context.applicationContext
        // Only this app can open files here, so no other app can ask for anything.
        val file = File(app.cacheDir, "js-${UUID.randomUUID().toString().take(8)}")
        val bound = LocalSocket()
        val server = try {
            bound.bind(LocalSocketAddress(file.absolutePath, LocalSocketAddress.Namespace.FILESYSTEM))
            LocalServerSocket(bound.fileDescriptor)
        } catch (e: IOException) {
            Log.w(TAG, "The yt-dlp socket couldn't be opened: $e")
            null
        }
        val answering = server?.let {
            launch(Dispatchers.IO) {
                while (true) {
                    val client = try { it.accept() } catch (e: IOException) { break }
                    client.use { answer(app, browserCookies, it) }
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

    private suspend fun answer(context: Context, browserCookies: Boolean, client: LocalSocket) {
        try {
            client.soTimeout = READ_TIMEOUT_MS
            val input = DataInputStream(client.inputStream)
            val kind = input.readByte().toInt().toChar()
            val length = input.readInt()
            if (length !in 1..MAX_QUESTION_BYTES) throw IOException("Unexpected size $length")
            val question = ByteArray(length).also { input.readFully(it) }
            val result = runCatching {
                when (kind) {
                    'S' -> WebViewScripts.run(context, question)
                    'P' -> WebViewPages.fetch(context, JSONObject(String(question)), browserCookies)
                    else -> throw IOException("Unknown question")
                }
            }
            result.exceptionOrNull()?.let {
                if (it is CancellationException && it !is TimeoutCancellationException) throw it
                Log.w(TAG, "WebView couldn't help yt-dlp: $it")
            }
            val text = result.getOrElse { it.message ?: it.javaClass.simpleName }.toByteArray()
            DataOutputStream(client.outputStream.buffered()).run {
                writeBoolean(result.isSuccess)
                writeInt(text.size)
                write(text)
                flush()
            }
        } catch (e: IOException) {
            // yt-dlp was stopped, or carries on without WebView.
            Log.w(TAG, "A request from yt-dlp ended early: $e")
        }
    }
}
