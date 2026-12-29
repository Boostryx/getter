package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadTaskMappingTest {

    @Test
    fun `saving a download and loading it again keeps every detail`() {
        val task = DownloadTask(
            id = "id", title = "a.mp4", url = "https://example.com/a", refererUrl = "https://example.com/",
            totalBytes = 1_000, downloadedBytes = 400, speedBytesPerSec = 0, activeThreads = 6,
            status = DownloadStatus.PAUSED, category = DownloadCategory.VIDEO, mimeType = "video/mp4",
            destinationPath = "/files/a.mp4", cookies = "a=b", userAgent = "agent", requestedThreads = 6,
            supportsRanges = true, speedLimitKbps = 300, errorCode = 403, errorMessage = "message",
            serverLatencyMs = 25, detectedCdn = "cdn", httpStatusLine = "HTTP/1.1 206", rawResponseHeaders = "raw",
            serverETag = "\"tag\"", companionAudioUrl = "https://example.com/audio", mergeContainer = "mp4",
            extractorSourceUrl = "source", downloadMode = "mode", thumbnailUrl = "https://example.com/t.jpg",
            destinationTreeUri = "content://tree", scheduledStartTime = 99, customHeadersJson = "{}",
            createdAt = 77, priority = TransferPriority.HIGH, groupId = "group", groupName = "My playlist"
        )
        assertEquals(task, task.toEntity(updatedAt = 88).toDomainTask())
        assertEquals(88, task.toEntity(updatedAt = 88).updatedAt)
    }

    @Test
    fun `request headers survive being saved`() {
        val headers = mapOf("X-One" to "1", "Origin" to "https://example.com")
        assertEquals(headers, decodeCustomHeadersMap(encodeCustomHeadersJson(headers)))
        assertNull(encodeCustomHeadersJson(emptyMap()))
        assertEquals(emptyMap<String, String>(), decodeCustomHeadersMap(null))
        assertEquals(emptyMap<String, String>(), decodeCustomHeadersMap("not json"))
    }
}
