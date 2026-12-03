package com.getter.media

import android.webkit.CookieManager
import com.getter.core.NetworkConnectionFactory
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** A request was refused because the link expired or needs a fresh session (401 / 403 / 410). */
class MediaLinkExpiredException(val httpCode: Int, message: String) : IOException(message)

/**
 * A media download problem that trying again won't fix (DRM, a live stream, a video the site removed…).
 * Not an IOException, so the engine doesn't keep retrying it; the message is already worded for the user.
 */
class MediaFailure(message: String) : Exception(message)

/** HTTP for the media engines, through the app's connection factory (proxy, DNS-over-HTTPS, keep-alive). */
object MediaHttp {
    private const val MAX_TEXT_BYTES = 16 * 1024 * 1024

    data class Session(
        val cookies: String?,
        /** Host the [cookies] belong to; other hosts get their own cookies from the browser */
        val cookieHost: String?,
        val userAgent: String?,
        val referer: String?,
        val headers: Map<String, String>
    )

    fun open(
        url: String,
        session: Session,
        range: String? = null,
        taskId: String? = null,
        readTimeoutMs: Int = 25_000,
        method: String = "GET"
    ): HttpURLConnection {
        val conn = NetworkConnectionFactory.openFollowingRedirects(
            rawUrl = url,
            method = method,
            rangeHeader = range,
            cookies = cookiesFor(url, session),
            userAgent = session.userAgent,
            refererUrl = session.referer,
            readTimeoutMs = readTimeoutMs,
            extraHeaders = session.headers.filterKeys {
                val k = it.lowercase(Locale.ROOT)
                k != "referer" && k != "user-agent" && k != "cookie" && k != "range"
            }
        )
        if (taskId != null) NetworkConnectionFactory.registerTaskConnection(taskId, conn)
        return conn
    }

    fun release(conn: HttpURLConnection?, taskId: String?) {
        if (conn == null) return
        if (taskId != null) NetworkConnectionFactory.unregisterTaskConnection(taskId, conn)
        runCatching { conn.disconnect() }
    }

    /** Throws the right exception for a non-success response. */
    fun checkResponse(conn: HttpURLConnection, what: String) {
        val code = conn.responseCode
        if (code in 200..299) return
        if (code == 401 || code == 403 || code == 410) {
            throw MediaLinkExpiredException(code, "The video link expired. Open the video's page again to refresh it")
        }
        throw IOException("HTTP $code for $what")
    }

    /**
     * Downloads a small text resource (a playlist). Returns its text and final URL after redirects. When the
     * server's copy isn't a readable playlist (sites that encrypt playlists and decode them in the page) or
     * can't be fetched, the copy the page's player decoded is used instead, if the browser saw one.
     */
    fun fetchText(url: String, session: Session, taskId: String? = null): Pair<String, String> {
        val decoded = DecodedPlaylists.get(url)
        val fetched = try {
            val conn = open(url, session, taskId = taskId)
            try {
                checkResponse(conn, "playlist")
                val bytes = readAll(conn, MAX_TEXT_BYTES)
                val finalUrl = NetworkConnectionFactory.finalUrlOf(conn) ?: url
                String(bytes, Charsets.UTF_8) to finalUrl
            } finally {
                release(conn, taskId)
            }
        } catch (e: IOException) {
            if (decoded != null) return decoded to url
            throw e
        }
        if (HlsParser.isPlaylist(fetched.first)) return fetched
        // Relative addresses in the decoded text are relative to the address the page loaded it from
        decoded?.let { return it to url }
        DecodedPlaylists.get(fetched.second)?.let { return it to fetched.second }
        return fetched
    }

    fun fetchBytes(url: String, session: Session, range: String? = null, taskId: String? = null, limit: Int = 64 * 1024 * 1024): ByteArray {
        val conn = open(url, session, range = range, taskId = taskId)
        try {
            checkResponse(conn, "stream data")
            return readAll(conn, limit)
        } finally {
            release(conn, taskId)
        }
    }

    /**
     * What a one-byte range request tells about a resource: its size (-1 when unknown), type, whether the
     * server serves parts of it (206), and the response code (0 when the request itself failed).
     */
    data class Probe(val size: Long, val type: String?, val ranges: Boolean, val code: Int)

    fun probe(url: String, session: Session): Probe {
        val conn = runCatching { open(url, session, range = "bytes=0-0", readTimeoutMs = 12_000) }.getOrNull()
            ?: return Probe(-1L, null, false, 0)
        try {
            val code = conn.responseCode
            val type = conn.contentType
            val size = when (code) {
                206 -> conn.getHeaderField("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull() ?: -1L
                200 -> conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
                else -> -1L
            }
            return Probe(size, type, code == 206 && size > 0, code)
        } catch (_: Exception) {
            return Probe(-1L, null, false, 0)
        } finally {
            release(conn, null)
        }
    }

    /** Size and type of a resource without downloading it (one-byte range request, which every CDN allows). */
    fun probeSize(url: String, session: Session): Pair<Long, String?> = probe(url, session).let { it.size to it.type }

    private fun readAll(conn: HttpURLConnection, limit: Int): ByteArray {
        val expected = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
        val out = ByteArrayOutputStream(if (expected in 1..limit.toLong()) expected.toInt() else 64 * 1024)
        conn.inputStream.use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > limit) throw IOException("Response too large")
            }
        }
        return out.toByteArray()
    }

    private fun cookiesFor(url: String, session: Session): String? {
        if (!MediaCookies.enabled()) return null
        val host = runCatching { URL(url).host.lowercase(Locale.ROOT) }.getOrNull() ?: return null
        val own = session.cookieHost?.lowercase(Locale.ROOT)
        if (own != null && (host == own || host.endsWith(".$own") || own.endsWith(".$host"))) {
            return session.cookies?.takeIf { it.isNotBlank() }
        }
        // A CDN or player host: the cookies the browser holds for it, if any
        return runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun hostOf(url: String?): String? = runCatching { URL(url).host }.getOrNull()?.takeIf { it.isNotBlank() }
}
