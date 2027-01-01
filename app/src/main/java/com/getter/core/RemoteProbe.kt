package com.getter.core

import com.getter.media.MediaMuxer
import java.net.HttpURLConnection
import java.util.Locale

internal data class RemoteResourceProbe(
    val responseCode: Int,
    val contentLength: Long,
    val supportsRanges: Boolean,
    val mimeType: String?,
    val dispositionFileName: String?,
    val latencyMs: Long,
    val detectedCdn: String?,
    val httpStatusLine: String?,
    val rawHeaders: String,
    val eTag: String?,
    val detectedManifestKind: String? = null,
    val detectedHtmlPage: Boolean = false,
    /** The site that wants a user name and password first. */
    val loginSite: String? = null,
    /** See [StorageRefusal]. */
    val isStorageOff: Boolean = false
)

internal fun probeRemoteResource(
    url: String,
    cookies: String?,
    userAgent: String?,
    refererUrl: String?,
    extraHeaders: Map<String, String> = emptyMap(),
    taskId: String? = null
): RemoteResourceProbe {
    var connection: HttpURLConnection? = null
    try {
        val startNano = System.nanoTime()
        connection = NetworkConnectionFactory.openFollowingRedirects(
            rawUrl = url,
            method = "GET",
            rangeHeader = "bytes=0-511",
            cookies = cookies,
            userAgent = userAgent,
            refererUrl = refererUrl,
            readTimeoutMs = 15_000,
            extraHeaders = extraHeaders,
            redirectCache = NetworkConnectionFactory.RedirectCache.REFRESH,
            taskId = taskId
        )

        var code = connection.responseCode
        var latencyMs = ((System.nanoTime() - startNano) / 1_000_000L).coerceAtLeast(1L)
        var usedHeadFallback = false

        if (code == 416 || code == HttpURLConnection.HTTP_BAD_METHOD || code == HttpURLConnection.HTTP_NOT_IMPLEMENTED) {
            connection.disconnect()
            val retryStartNano = System.nanoTime()
            connection = NetworkConnectionFactory.openFollowingRedirects(
                rawUrl = url,
                method = "HEAD",
                rangeHeader = null,
                cookies = cookies,
                userAgent = userAgent,
                refererUrl = refererUrl,
                readTimeoutMs = 15_000,
                extraHeaders = extraHeaders
            )
            code = connection.responseCode
            latencyMs = ((System.nanoTime() - retryStartNano) / 1_000_000L).coerceAtLeast(1L)
            usedHeadFallback = true
        }
        if (code == 429 || code == HttpURLConnection.HTTP_UNAVAILABLE) {
            throw RetryableHttpException(
                httpCode = code,
                retryAfterMs = NetworkConnectionFactory.parseRetryAfterMs(connection, 2_500L),
                message = "HTTP $code during probe"
            )
        }

        val acceptRanges = connection.getHeaderField("Accept-Ranges")
        val contentRange = connection.getHeaderField("Content-Range")
        val supportsRange = code == HttpURLConnection.HTTP_PARTIAL ||
            acceptRanges?.contains("bytes", ignoreCase = true) == true ||
            contentRange != null

        val totalLength = when {
            contentRange != null && contentRange.contains("/") -> {
                contentRange.substringAfterLast("/").trim().toLongOrNull() ?: -1L
            }
            // A 206 without Content-Range only tells the size of the probed slice, not the file.
            code == HttpURLConnection.HTTP_PARTIAL -> -1L
            else -> connection.contentLengthLong
        }

        val contentType = connection.contentType?.substringBefore(";")?.trim()
        val dispositionName = MdmFileUtils.parseContentDispositionFileName(
            connection.getHeaderField("Content-Disposition")
        )
        val headerFields = connection.headerFields
        val (statusLine, formattedHeaders) = MdmFileUtils.formatResponseHeaders(headerFields)
        val finalUrlStr = NetworkConnectionFactory.finalUrlOf(connection) ?: url
        val detectedCdn = MdmFileUtils.detectCdnFromHeaders(headerFields, finalUrlStr)
        val eTag = connection.getHeaderField("ETag")?.trim()

        var detectedManifestKind: String? = null
        var head = ByteArray(0)

        if (!usedHeadFallback && code in 200..299 && detectedManifestKind == null) {
            runCatching {
                val buf = ByteArray(PageCheck.HEAD_BYTES)
                val input = connection.inputStream
                var totalRead = 0
                while (totalRead < buf.size) {
                    val n = input.read(buf, totalRead, buf.size - totalRead)
                    if (n <= 0) break
                    totalRead += n
                }
                head = buf.copyOf(totalRead)
                if (totalRead > 0) {
                    val headText = String(buf, 0, totalRead, Charsets.UTF_8)
                        .removePrefix("\uFEFF")
                        .trimStart()
                    val headUpper = headText.uppercase(Locale.ROOT)
                    val headLower = headText.lowercase(Locale.ROOT)
                    when {
                        headUpper.startsWith("#EXTM3U") ||
                            headUpper.contains("#EXT-X-TARGETDURATION") ||
                            headUpper.contains("#EXT-X-STREAM-INF") ||
                            headUpper.contains("#EXT-X-VERSION") -> {
                            detectedManifestKind = "HLS"
                        }
                        headUpper.startsWith("<MPD") ||
                            (headUpper.contains("<MPD") && headLower.contains("urn:mpeg:dash")) -> {
                            detectedManifestKind = "DASH"
                        }
                    }
                }
            }
        }

        val isPage = PageCheck.isPage(finalUrlStr, contentType, connection.contentEncoding, dispositionName, head)

        return RemoteResourceProbe(
            responseCode = code,
            contentLength = totalLength,
            supportsRanges = supportsRange,
            // The label of a file that was called a page is wrong; its name says more.
            mimeType = typeByContent(contentType, head).takeIf { isPage || code !in 200..299 || !PageCheck.saysPage(it) },
            dispositionFileName = dispositionName,
            latencyMs = latencyMs,
            detectedCdn = detectedCdn,
            httpStatusLine = statusLine,
            rawHeaders = formattedHeaders,
            eTag = eTag,
            detectedManifestKind = detectedManifestKind,
            detectedHtmlPage = isPage,
            loginSite = LoginNeeded.siteOf(connection),
            isStorageOff = StorageRefusal.isSwitchedOff(connection)
        )
    } finally {
        connection?.disconnect()
    }
}

/** The servers of many music sites don't say what they send. How a sound or video begins tells it. */
internal fun typeByContent(type: String?, head: ByteArray): String? {
    if (!type.isNullOrBlank() && !type.contains("octet-stream", ignoreCase = true)) return type
    val sound = when (MediaMuxer.soundTypeOf(head)) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        else -> null
    }
    if (sound != null || head.size < 12) return sound ?: type
    val start = String(head, 0, 12, Charsets.ISO_8859_1)
    return when {
        start.startsWith("\u001A\u0045\u00DF\u00A3") -> "video/webm"
        start.substring(4) in setOf("ftypisom", "ftypiso2", "ftypmp41", "ftypmp42", "ftypavc1", "ftypM4V ") -> "video/mp4"
        else -> type
    }
}

internal fun checkRemoteTotalUnchanged(contentRange: String, expectedTotal: Long) {
    if (expectedTotal <= 0L) return
    val remoteTotal = contentRange.substringAfterLast('/', "").trim().toLongOrNull() ?: return
    if (remoteTotal != expectedTotal) {
        throw RemoteFileChangedException(
            "The file changed on the server ($remoteTotal bytes, was $expectedTotal) · Tap Resume to download it again"
        )
    }
}

internal fun isThrottledMediaCdnHost(url: String): Boolean {
    val lower = url.lowercase(Locale.ROOT)
    return lower.contains("googlevideo.com") ||
        lower.contains("gvt1.com") ||
        lower.contains("fbcdn.net") ||
        lower.contains("cdninstagram.com") ||
        lower.contains("tiktokcdn") ||
        lower.contains("ttwstatic.com")
}
