package com.getter.core

import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicLong

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    MERGING,
    PAUSED,
    COMPLETED,
    FAILED,
    NEEDS_REFRESH;

    companion object {
        fun fromName(raw: String?): DownloadStatus {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PAUSED
        }
    }
}

class ExpiredDownloadUrlException(
    val httpCode: Int,
    override val message: String
) : Exception(message)

data class SegmentSnapshot(
    val taskId: String,
    val segmentIndex: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long,
    val isCompleted: Boolean,
    val workerSlot: Int = segmentIndex
) {
    val capacityBytes: Long
        get() = (endByte - startByte + 1L).coerceAtLeast(1L)

    val progressFraction: Float
        get() = (downloadedBytes.toFloat() / capacityBytes.toFloat()).coerceIn(0f, 1f)
}

data class PreFlightProbeResult(
    val url: String,
    val resolvedFileName: String,
    val fileExtension: String,
    val mimeType: String,
    val suggestedCategory: DownloadCategory,
    val contentLength: Long,
    val supportsRanges: Boolean,
    val latencyMs: Long,
    val responseCode: Int,
    val detectedCdn: String?,
    val httpStatusLine: String?,
    val rawResponseHeaders: String,
    val eTag: String?,
    val isHtmlWarning: Boolean,
    val debridProvider: String? = null,
    /** The site that wants a user name and password first. What else is known then describes its refusal, not the file. */
    val loginSite: String? = null,
    /** See [StorageRefusal]. */
    val isStorageOff: Boolean = false
) {
    /** The server answered with an error instead of the file. */
    val isRefused: Boolean get() = (responseCode !in 200..299 || isEmptyAnswer) && loginSite == null

    /** The server says that there is nothing to send. An empty file is something else. */
    val isEmptyAnswer: Boolean get() = responseCode == HttpURLConnection.HTTP_NO_CONTENT || responseCode == HttpURLConnection.HTTP_RESET
}

enum class DuplicateMatchType {
    SAME_URL,
    SAME_FILE_NAME,
    FILE_ON_DISK
}

data class DuplicateMatch(
    val matchType: DuplicateMatchType,
    val matchedTask: DownloadTask? = null,
    val matchedFilePath: String? = null,
    val matchedFileName: String
)

data class DownloadTask(
    val id: String,
    val title: String,
    val url: String,
    val refererUrl: String? = null,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val speedBytesPerSec: Long,
    val activeThreads: Int,
    val status: DownloadStatus,
    val category: DownloadCategory,
    val mimeType: String,
    val destinationPath: String,
    val cookies: String? = null,
    val userAgent: String? = null,
    val requestedThreads: Int = 8,
    val supportsRanges: Boolean = false,
    val speedLimitKbps: Int = 0,
    val errorCode: Int? = null,
    val errorMessage: String? = null,
    val serverLatencyMs: Long = -1L,
    val detectedCdn: String? = null,
    val httpStatusLine: String? = null,
    val rawResponseHeaders: String? = null,
    val serverETag: String? = null,
    val companionAudioUrl: String? = null,
    val mergeContainer: String? = null,
    val extractorSourceUrl: String? = null,
    val downloadMode: String? = null,
    val thumbnailUrl: String? = null,
    val destinationTreeUri: String? = null,
    val scheduledStartTime: Long? = null,
    val customHeadersJson: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val priority: TransferPriority = TransferPriority.NORMAL,
    val groupId: String? = null,
    val groupName: String? = null
) {
    val progressPercent: Int
        get() = if (totalBytes > 0L) {
            ((downloadedBytes.toDouble() / totalBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else {
            0
        }

    val remainingSeconds: Long
        get() = if (speedBytesPerSec > 0L && totalBytes > downloadedBytes) {
            (totalBytes - downloadedBytes) / speedBytesPerSec
        } else {
            -1L
        }
}

internal data class RuntimeTaskOverlay(
    val statusOverride: DownloadStatus? = null,
    val speedBytesPerSec: Long = 0L,
    val activeThreads: Int = 0,
    val liveDownloadedBytes: Long? = null
)

internal data class LiveSegmentTrack(
    val segmentIndex: Int,
    val workerSlot: Int,
    val startByte: Long,
    val endByte: Long,
    val counter: AtomicLong
)

data class DirectStreamPrepState(
    val taskId: String,
    val fileName: String,
    val statusText: String
)

internal enum class AutoPauseReason {
    OFFLINE,
    WIFI_ONLY,
    METERED_DATA,
    DAILY_CAP,
    TASK_CAP,
    /** Android's dataSync time limit ran out; resumes once the user opens Getter. */
    TIME_LIMIT,
    /** The process died mid-transfer (OEM task killer, low memory, reboot, update). */
    INTERRUPTED
}

internal class DataLimitPausedException(
    val reason: AutoPauseReason,
    val reasonMessage: String
) : Exception(reasonMessage)
