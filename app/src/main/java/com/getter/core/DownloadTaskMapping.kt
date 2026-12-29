package com.getter.core

import com.getter.data.DownloadTaskEntity
import java.util.Locale

internal fun DownloadTask.toEntity(updatedAt: Long = System.currentTimeMillis()): DownloadTaskEntity {
    return DownloadTaskEntity(
        id = id,
        title = title,
        url = url,
        refererUrl = refererUrl,
        totalBytes = totalBytes,
        downloadedBytes = downloadedBytes,
        status = status.name,
        category = category.name,
        mimeType = mimeType,
        destinationPath = destinationPath,
        cookies = cookies,
        userAgent = userAgent,
        requestedThreads = requestedThreads,
        supportsRanges = supportsRanges,
        speedLimitKbps = speedLimitKbps,
        errorCode = errorCode,
        errorMessage = errorMessage,
        serverLatencyMs = serverLatencyMs,
        detectedCdn = detectedCdn,
        httpStatusLine = httpStatusLine,
        rawResponseHeaders = rawResponseHeaders,
        serverETag = serverETag,
        companionAudioUrl = companionAudioUrl,
        mergeContainer = mergeContainer,
        extractorSourceUrl = extractorSourceUrl,
        downloadMode = downloadMode,
        thumbnailUrl = thumbnailUrl,
        destinationTreeUri = destinationTreeUri,
        scheduledStartTime = scheduledStartTime,
        customHeadersJson = customHeadersJson,
        createdAt = createdAt,
        updatedAt = updatedAt,
        priority = priority.code,
        groupId = groupId,
        groupName = groupName
    )
}

internal fun DownloadTaskEntity.toDomainTask(): DownloadTask {
    return DownloadTask(
        id = id,
        title = title,
        url = url,
        refererUrl = refererUrl,
        totalBytes = totalBytes,
        downloadedBytes = downloadedBytes,
        speedBytesPerSec = 0L,
        activeThreads = requestedThreads,
        status = DownloadStatus.fromName(status),
        category = DownloadCategory.fromName(category),
        mimeType = mimeType,
        destinationPath = destinationPath,
        cookies = cookies,
        userAgent = userAgent,
        requestedThreads = requestedThreads,
        supportsRanges = supportsRanges,
        speedLimitKbps = speedLimitKbps,
        errorCode = errorCode,
        errorMessage = errorMessage,
        serverLatencyMs = serverLatencyMs,
        detectedCdn = detectedCdn,
        httpStatusLine = httpStatusLine,
        rawResponseHeaders = rawResponseHeaders,
        serverETag = serverETag,
        companionAudioUrl = companionAudioUrl,
        mergeContainer = mergeContainer,
        extractorSourceUrl = extractorSourceUrl,
        downloadMode = downloadMode,
        thumbnailUrl = thumbnailUrl,
        destinationTreeUri = destinationTreeUri,
        scheduledStartTime = scheduledStartTime,
        customHeadersJson = customHeadersJson,
        createdAt = createdAt,
        priority = TransferPriority.fromCode(priority),
        groupId = groupId,
        groupName = groupName
    )
}

internal fun encodeCustomHeadersJson(headers: Map<String, String>): String? {
    val filtered = headers.filter { (k, v) ->
        val lower = k.trim().lowercase(Locale.ROOT)
        lower.isNotBlank() && v.isNotBlank() &&
            lower !in setOf("cookie", "user-agent", "referer", "host", "connection", "content-length", "range", "accept-encoding")
    }
    if (filtered.isEmpty()) return null
    return runCatching {
        val obj = org.json.JSONObject()
        filtered.forEach { (k, v) -> obj.put(k, v) }
        obj.toString()
    }.getOrNull()
}

internal fun decodeCustomHeadersMap(rawJson: String?): Map<String, String> {
    if (rawJson.isNullOrBlank()) return emptyMap()
    return runCatching {
        val obj = org.json.JSONObject(rawJson)
        buildMap<String, String> {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val valStr = obj.optString(key, "").trim()
                if (key.isNotBlank() && valStr.isNotBlank()) {
                    put(key, valStr)
                }
            }
        }
    }.getOrDefault(emptyMap())
}
