package com.getter.core

import com.getter.core.debrid.DebridFailure
import com.getter.media.MediaFailure
import java.io.IOException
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

private val BLOCKED_WORDS = Regex("""\b(age|age-restricted|bot|captcha)\b""")

internal fun formatFriendlyError(error: Throwable): String {
    val raw = error.message?.trim().orEmpty()
    if ((error is MediaFailure || error is DebridFailure) && raw.isNotBlank()) return raw.take(200)
    if (UserPreferencesManager.nerdModeEnabled.value && raw.isNotBlank()) {
        return raw.take(180)
    }
    val lower = raw.lowercase(Locale.ROOT)
    if (NetworkMonitor.isLocalStorageError(error)) {
        val fullDisk = generateSequence(error) { it.cause?.takeIf { c -> c !== it } }.take(6).any { t ->
            val m = t.message?.lowercase(Locale.ROOT).orEmpty()
            m.contains("enospc") || m.contains("no space left") || m.contains("not enough storage") ||
                m.contains("edquot") || m.contains("quota")
        }
        return if (fullDisk) {
            "Storage full · Free up space, then tap Resume"
        } else {
            "Can't write to the download folder · Check the storage, then tap Resume"
        }
    }
    return when {
        error is UnknownHostException -> "Host unreachable · Check connection or DNS"
        error is SocketTimeoutException || lower.contains("timed out") || lower.contains("timeout") ->
            "Request timed out · Tap Resume to retry"
        error is SSLException -> "Secure connection failed"
        lower.contains("403") || lower.contains("forbidden") || lower.contains("sign in") ||
            lower.contains("login") || BLOCKED_WORDS.containsMatchIn(lower) || lower.contains("private") ||
            lower.contains("confirm you") ->
            "Site blocked access · Open in Browser and sign in, then retry"
        lower.contains("404") || lower.contains("unavailable") || lower.contains("removed") ->
            "File unavailable or removed"
        raw.isNotBlank() -> raw.take(120)
        else -> "Network error · Tap Resume to retry"
    }
}
