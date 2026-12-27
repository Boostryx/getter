package com.getter.core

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
    val loginSite: String? = null
)

internal fun probeRemoteResource(
    url: String,
    cookies: String?,
    userAgent: String?,
    refererUrl: String?,
    extraHeaders: Map<String, String> = emptyMap()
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
            redirectCache = NetworkConnectionFactory.RedirectCache.REFRESH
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
        var detectedHtmlPage = contentType?.startsWith("text/html", ignoreCase = true) == true

        if (!usedHeadFallback && code in 200..299 && detectedManifestKind == null) {
            runCatching {
                val buf = ByteArray(512)
                val input = connection.inputStream
                var totalRead = 0
                while (totalRead < buf.size) {
                    val n = input.read(buf, totalRead, buf.size - totalRead)
                    if (n <= 0) break
                    totalRead += n
                }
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
                        headLower.startsWith("<!doctype html") ||
                            headLower.startsWith("<html") ||
                            headLower.startsWith("<head") ||
                            headLower.startsWith("<body") ||
                            headLower.startsWith("<script") ||
                            headLower.contains("just a moment...") ||
                            headLower.contains("attention required! | cloudflare") ||
                            headLower.contains("cf-browser-verification") -> {
                            detectedHtmlPage = true
                        }
                    }
                }
            }
        }

        return RemoteResourceProbe(
            responseCode = code,
            contentLength = totalLength,
            supportsRanges = supportsRange,
            mimeType = contentType,
            dispositionFileName = dispositionName,
            latencyMs = latencyMs,
            detectedCdn = detectedCdn,
            httpStatusLine = statusLine,
            rawHeaders = formattedHeaders,
            eTag = eTag,
            detectedManifestKind = detectedManifestKind,
            detectedHtmlPage = detectedHtmlPage,
            loginSite = LoginNeeded.siteOf(connection)
        )
    } finally {
        connection?.disconnect()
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
