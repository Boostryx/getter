package com.getter.search

import com.getter.core.NetworkConnectionFactory
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.net.SocketException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** Small text requests for the search sources, over the connection settings (proxy, DNS) the app uses. */
internal object SearchHttp {
    private const val MAX_BYTES = 4 * 1024 * 1024
    private const val READ_TIMEOUT_MS = 20_000

    suspend fun get(url: String, accept: String = "application/json"): String = request { read(url, accept) }

    /** Runs a request away from the main thread, and turns what can go wrong with it into a [SearchProblem]. */
    suspend fun <T> request(block: () -> T): T = try {
        runInterruptible(Dispatchers.IO, block)
    } catch (e: CancellationException) {
        throw e
    } catch (e: SearchException) {
        throw e
    } catch (e: UnknownHostException) {
        throw SearchException(SearchProblem.OFFLINE, e)
    } catch (e: SocketException) {
        throw SearchException(SearchProblem.OFFLINE, e)
    } catch (e: IOException) {
        throw SearchException(SearchProblem.FAILED, e)
    } catch (e: RuntimeException) {
        // How the connection reports an address it can't make sense of.
        throw SearchException(SearchProblem.FAILED, e)
    }

    private fun read(url: String, accept: String): String {
        val conn = NetworkConnectionFactory.openFollowingRedirects(
            rawUrl = url,
            method = "GET",
            rangeHeader = null,
            cookies = null,
            userAgent = NetworkConnectionFactory.APP_USER_AGENT,
            refererUrl = null,
            readTimeoutMs = READ_TIMEOUT_MS,
            extraHeaders = mapOf("Accept" to accept)
        )
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw SearchException(problemFor(code, conn.getHeaderField("X-RateLimit-Remaining")))
            return conn.inputStream.readAll(MAX_BYTES).toString(Charsets.UTF_8)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    internal fun problemFor(code: Int, requestsLeft: String?): SearchProblem = when {
        code == 429 || code == 503 -> SearchProblem.BUSY
        // GitHub answers 403 when the address has used up its searches for the minute.
        code == 403 && requestsLeft?.trim() == "0" -> SearchProblem.BUSY
        code == 403 || code == 451 -> SearchProblem.BLOCKED
        else -> SearchProblem.FAILED
    }
}

/** Stops at [limit], so that a wrong address can't fill the memory. */
internal fun InputStream.readAll(limit: Int): ByteArray = use { input ->
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (out.size() + read > limit) throw IOException("Answer too large")
        out.write(buffer, 0, read)
    }
    out.toByteArray()
}

internal fun encodeQuery(text: String): String = URLEncoder.encode(text, "UTF-8")

/** For one part of a path: a space is %20 there, not "+". */
internal fun encodePath(text: String): String = encodeQuery(text).replace("+", "%20")
