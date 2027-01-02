package com.getter.core

import com.getter.core.debrid.DebridFailure
import com.getter.media.MediaFailure
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

internal class SlowSegmentSocketException(message: String) : IOException(message)

internal class RemoteFileChangedException(message: String) : IllegalStateException(message)

/** The server says it can resume, but answers a request for one part with the whole file. */
internal class RangesIgnoredException(message: String) : IOException(message)

internal class PermanentHttpException(val httpCode: Int, message: String) : IllegalStateException(message)

internal class RetryableHttpException(
    val httpCode: Int,
    val retryAfterMs: Long,
    message: String
) : IOException(message)

/** Its message is written for the user, and trying again can help. */
internal class ReadableIOException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** What can go wrong with a download, in plain words, and what helps against it. In English: the screens translate it. */
internal object DownloadProblem {
    const val STORAGE_FULL = "There isn't enough free storage."
    const val CANT_WRITE = "Getter can't write to the download folder."
    const val NO_ADDRESS = "The site's address can't be found."
    const val TOO_SLOW = "The server took too long to answer."
    const val REFUSED_CONNECTION = "The website refused the connection."
    const val NOT_CONNECTED = "Getter couldn't connect to the server."
    const val CONNECTION_LOST = "The connection was lost."
    const val NOT_SECURE = "No secure connection to the server is possible."
    const val WEB_PAGE = "The site sent a web page instead of the file."
    const val CHANGED = "The file on the server has changed."
    const val CUT_SHORT = "The connection ended before the file was complete."
    const val NOTHING_SENT = "The server sent nothing: there is no file at this link."
    const val LIMITED = "The site is limiting requests right now, try again in a while"
    private const val UNEXPECTED = "The download stopped with an unexpected error: "

    /** How the torrent engine starts what it says about files it can't write. */
    private const val TORRENT_STORAGE = "Storage error: "

    private const val LONGEST = 400
    private val CODE = Regex("""\bHTTP(?: Error)? (\d{3})\b""", RegexOption.IGNORE_CASE)
    private val CODE_TOLD = Regex("""\(error (\d{3})\)|answered with error (\d{3})""")
    private val FULL = listOf("enospc", "no space left", "not enough storage", "edquot", "quota")
    private val CUT = listOf("ended early", "transfer incomplete", "closed early", "unexpected end of stream")
    private val LOST = listOf("reset", "broken pipe", "connection abort", "unreachable", "connection closed")
    private val OWN_WORDS = setOf(NOTHING_SENT, StorageRefusal.MESSAGE)

    fun reasonOf(error: Throwable): String {
        val said = error.message?.trim().orEmpty()
        if (said.isNotEmpty() && (error is MediaFailure || error is DebridFailure || error is ReadableIOException || said in OWN_WORDS)) return said.take(LONGEST)
        val chain = generateSequence(error) { it.cause?.takeIf { cause -> cause !== it } }.take(6).toList()
        val words = chain.joinToString("\n") { it.message.orEmpty() }.lowercase(Locale.ROOT)
        if (NetworkMonitor.isLocalStorageError(error)) return if (FULL.any { it in words }) STORAGE_FULL else CANT_WRITE
        val code = (error as? PermanentHttpException)?.httpCode ?: (error as? RetryableHttpException)?.httpCode
            ?: CODE.find(said)?.groupValues?.get(1)?.toIntOrNull()
        if (code != null) return reasonOf(code)
        return when {
            error is RemoteFileChangedException -> CHANGED
            "html webpage instead" in words || "web page for a segment" in words -> WEB_PAGE
            CUT.any { it in words } -> CUT_SHORT
            chain.any { it is UnknownHostException } || "unable to resolve host" in words -> NO_ADDRESS
            chain.any { it is SocketTimeoutException } || "timed out" in words || "timeout" in words -> TOO_SLOW
            chain.any { it is ConnectException } && "refused" in words -> REFUSED_CONNECTION
            chain.any { it is ConnectException } || "failed to connect" in words -> NOT_CONNECTED
            chain.any { it is SocketException || it is EOFException } || LOST.any { it in words } -> CONNECTION_LOST
            error is SSLException -> NOT_SECURE
            said.isNotEmpty() -> UNEXPECTED + said.take(LONGEST)
            else -> UNEXPECTED + error.javaClass.simpleName
        }
    }

    /** For everything that isn't a download: what it says itself, unless that is only for developers. */
    fun messageOf(error: Throwable): String? = reasonOf(error).takeUnless { it.startsWith(UNEXPECTED) } ?: error.message?.ifBlank { null }

    /** For a server that answered with the error [code]. */
    fun reasonOf(code: Int): String = when (code) {
        401, 403, 407 -> "The site refused this download (error $code). Open the page: it may want you to sign in or confirm that you're human."
        404, 410 -> "The file isn't there anymore (error $code)."
        429 -> LIMITED
        in 500..599 -> "The site has a problem and can't send this file right now (error $code)."
        else -> "The server answered with error $code."
    }

    /** What the user can do about [reason], or null when it says so itself. */
    fun adviceFor(reason: String): String? = when {
        reason == STORAGE_FULL -> "Free up some space and try again. What is already loaded is kept."
        reason == CANT_WRITE || reason.startsWith(TORRENT_STORAGE) ->
            "Check that the folder still exists and its storage is connected, or pick another folder in Settings."
        reason == NO_ADDRESS -> "Check your internet connection. If other sites open, pick another DNS in Settings."
        reason in setOf(TOO_SLOW, REFUSED_CONNECTION, NOT_CONNECTED, CONNECTION_LOST, CUT_SHORT) -> "Try again. If it keeps happening, use another network or wait a while."
        reason == NOT_SECURE -> "Check that your phone's date and time are right. Public Wi-Fi often wants you to sign in first."
        reason == WEB_PAGE -> "Open the page in Getter's browser, sign in if it asks, and start the download there."
        reason == CHANGED -> "Try again. It starts from the beginning."
        reason == NOTHING_SENT -> "Look for a new link on the site."
        reason.startsWith(UNEXPECTED) -> "Try again. If it fails again, copy the details and report the problem."
        else -> when (CODE_TOLD.find(reason)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toInt()) {
            null, 401, 403, 407 -> null
            in 500..599 -> "This isn't caused by your phone. Try again later."
            else -> "Look for a new link on the site."
        }
    }
}

/** The site turned the download down right away, so its link hardly expired. Opening it often shows what the site wants. */
internal val DownloadTask.isRefused: Boolean
    get() = status == DownloadStatus.NEEDS_REFRESH && downloadedBytes <= 0 && (errorCode == 401 || errorCode == 403) &&
        errorMessage?.startsWith("HTTP ") == true
