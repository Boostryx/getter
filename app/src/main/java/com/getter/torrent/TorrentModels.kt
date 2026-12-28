package com.getter.torrent

import com.getter.core.MdmFileUtils
import com.getter.core.TransferPriority
import java.util.Locale
import com.getter.core.tr

enum class TorrentStatusState(private val displayNameSource: String) {
    FETCHING_METADATA("Fetching Metadata"),
    CHECKING("Checking Files"),
    DOWNLOADING("Downloading"),
    SEEDING("Seeding"),
    COMPLETED("Completed"),
    PAUSED("Paused"),
    ERROR("Error");

    val displayName: String get() = tr(displayNameSource)

    val isActiveTransfer: Boolean
        get() = this == FETCHING_METADATA || this == CHECKING || this == DOWNLOADING || this == SEEDING

    companion object {
        fun fromName(raw: String?): TorrentStatusState {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PAUSED
        }
    }
}

enum class TorrentFilePriority(
    private val displayNameSource: String,
    private val shortLabelSource: String,
    val levelCode: Int
) {
    HIGH("High Priority", "High", 7),
    NORMAL("Normal", "Normal", 4),
    LOW("Low Priority", "Low", 1),
    SKIP("Don't Download", "Skip", 0);

    val displayName: String get() = tr(displayNameSource)
    val shortLabel: String get() = tr(shortLabelSource)

    val isWanted: Boolean
        get() = this != SKIP

    companion object {
        fun fromCode(code: Int?): TorrentFilePriority {
            return when (code) {
                7, 6 -> HIGH
                1, 2, 3 -> LOW
                0 -> SKIP
                else -> NORMAL
            }
        }
    }
}

enum class TorrentSortOption(private val displayNameSource: String, val defaultAscending: Boolean) {
    DATE_ADDED("Date Added", false),
    NAME("Name", true),
    SIZE("Size", false),
    PROGRESS("Progress", false),
    DOWNLOAD_SPEED("Download Speed", false),
    UPLOAD_SPEED("Upload Speed", false),
    SEEDS_PEERS("Seeds / Peers", false),
    SHARE_RATIO("Share Ratio", false),
    PRIORITY("Priority", false);

    val displayName: String get() = tr(displayNameSource)

    companion object {
        fun fromName(raw: String?): TorrentSortOption {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DATE_ADDED
        }
    }
}

enum class TorrentTrackerStatus(private val displayNameSource: String) {
    WORKING("Working"),
    UPDATING("Updating"),
    ERROR("Error"),
    IDLE("Idle");

    val displayName: String get() = tr(displayNameSource)
}

data class TorrentTrackerInfo(
    val url: String,
    val tier: Int,
    val status: TorrentTrackerStatus,
    val seeds: Int = -1,
    val peers: Int = -1,
    val fails: Int = 0,
    val message: String = ""
)

data class TorrentPeerInfo(
    val ip: String,
    val client: String,
    val countryCode: String = "",
    val isEncrypted: Boolean = false,
    val isUtp: Boolean = false,
    val isSeed: Boolean = false,
    val progressPercent: Int = 0,
    val downloadSpeedBps: Long = 0L,
    val uploadSpeedBps: Long = 0L,
    val totalDownloadedBytes: Long = 0L,
    val totalUploadedBytes: Long = 0L
)

data class TorrentFileItem(
    val index: Int,
    val name: String,
    val relativePath: String,
    val fullPath: String,
    val sizeBytes: Long,
    val downloadedBytes: Long = 0L,
    val selected: Boolean = true,
    val isMediaFile: Boolean = false,
    val priority: TorrentFilePriority = if (selected) TorrentFilePriority.NORMAL else TorrentFilePriority.SKIP
) {
    val progressPercent: Int
        get() = if (sizeBytes > 0L) {
            ((downloadedBytes.toDouble() / sizeBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else {
            0
        }

    val isPlayableNow: Boolean
        get() {
            if (!isMediaFile || !selected || fullPath.isBlank()) return false
            if (progressPercent >= 100) return true
            val minHeadBytes = minOf(512_000L, (sizeBytes / 40L).coerceAtLeast(64_000L))
            return downloadedBytes >= minHeadBytes
        }
}

data class TorrentPieceMap(
    val totalPieces: Int,
    val completedPieces: Int,
    val pieceLengthBytes: Int,
    val buckets: List<Float>,
    val sequentialHeadBucket: Int = -1
) {
    val completionRatio: Float
        get() = if (totalPieces > 0) (completedPieces.toFloat() / totalPieces.toFloat()).coerceIn(0f, 1f) else 0f
}

data class TorrentMetadataPreview(
    val infoHash: String,
    val name: String,
    val totalSizeBytes: Long,
    val pieceCount: Int,
    val pieceLength: Int,
    val files: List<TorrentFileItem>,
    val torrentBytes: ByteArray?,
    val magnetUri: String?,
    val sourceLabel: String
) {
    val hasFileList: Boolean
        get() = files.isNotEmpty()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TorrentMetadataPreview) return false
        return infoHash == other.infoHash &&
            name == other.name &&
            totalSizeBytes == other.totalSizeBytes &&
            pieceCount == other.pieceCount &&
            files == other.files &&
            magnetUri == other.magnetUri
    }

    override fun hashCode(): Int {
        var result = infoHash.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + totalSizeBytes.hashCode()
        result = 31 * result + pieceCount
        return result
    }
}

sealed interface TorrentParseState {
    data object Idle : TorrentParseState
    data class Parsing(
        val sourceLabel: String,
        val rawMagnetUri: String?,
        val stageText: String = "Parsing torrent metadata…"
    ) : TorrentParseState

    data class Ready(val preview: TorrentMetadataPreview) : TorrentParseState
    data class Error(
        val message: String,
        val rawMagnetUri: String? = null,
        val sourceLabel: String = ""
    ) : TorrentParseState
}

data class TorrentTask(
    val infoHash: String,
    val name: String,
    val magnetUri: String?,
    val savePath: String,
    val totalSizeBytes: Long,
    val selectedSizeBytes: Long,
    val downloadedBytes: Long,
    val uploadedBytes: Long,
    val downloadSpeedBps: Long = 0L,
    val uploadSpeedBps: Long = 0L,
    val connectedSeeds: Int = 0,
    val totalSeeds: Int = 0,
    val connectedPeers: Int = 0,
    val totalPeers: Int = 0,
    val pieceCount: Int = 0,
    val pieceLength: Int = 0,
    val status: TorrentStatusState = TorrentStatusState.PAUSED,
    val sequentialDownload: Boolean = false,
    val pieceMap: TorrentPieceMap? = null,
    val files: List<TorrentFileItem> = emptyList(),
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val maxDownloadKbps: Int = 0,
    val maxUploadKbps: Int = 0,
    val exportedToPublic: Boolean = false,
    val scheduledStartTime: Long? = null,
    val priority: TransferPriority = TransferPriority.NORMAL
) {
    val effectiveTotalBytes: Long
        get() = if (selectedSizeBytes > 0L) selectedSizeBytes else totalSizeBytes

    val progressPercent: Int
        get() = when {
            status == TorrentStatusState.SEEDING || status == TorrentStatusState.COMPLETED -> 100
            effectiveTotalBytes > 0L -> ((downloadedBytes.toDouble() / effectiveTotalBytes.toDouble()) * 100.0)
                .toInt().coerceIn(0, 100)
            else -> 0
        }

    val progressFraction: Float
        get() = when {
            status == TorrentStatusState.SEEDING || status == TorrentStatusState.COMPLETED -> 1f
            effectiveTotalBytes > 0L -> (downloadedBytes.toFloat() / effectiveTotalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    val shareRatio: Float
        get() = if (downloadedBytes > 0L) {
            (uploadedBytes.toDouble() / downloadedBytes.toDouble()).toFloat().coerceAtLeast(0f)
        } else {
            0f
        }

    val etaSeconds: Long
        get() = if (status == TorrentStatusState.DOWNLOADING && downloadSpeedBps > 0L && effectiveTotalBytes > downloadedBytes) {
            (effectiveTotalBytes - downloadedBytes) / downloadSpeedBps
        } else {
            -1L
        }

    val primaryMediaFile: TorrentFileItem?
        get() = files
            .filter { it.selected && it.isMediaFile }
            .maxByOrNull { it.sizeBytes }

    val canStreamOrPlayMedia: Boolean
        get() {
            val media = primaryMediaFile ?: return false
            if (status == TorrentStatusState.COMPLETED || status == TorrentStatusState.SEEDING) {
                return media.fullPath.isNotBlank()
            }
            return sequentialDownload && (media.isPlayableNow || status == TorrentStatusState.DOWNLOADING)
        }
}

/** What the running engine knows about a torrent; it wins over the saved row. */
internal data class LiveTorrentRuntime(
    val downloadSpeedBps: Long = 0L,
    val uploadSpeedBps: Long = 0L,
    val connectedSeeds: Int = 0,
    val totalSeeds: Int = 0,
    val connectedPeers: Int = 0,
    val totalPeers: Int = 0,
    val downloadedBytes: Long? = null,
    val uploadedBytes: Long? = null,
    val selectedSizeBytes: Long? = null,
    val totalSizeBytes: Long? = null,
    val pieceCount: Int? = null,
    val pieceLength: Int? = null,
    val statusOverride: TorrentStatusState? = null,
    val pieceMap: TorrentPieceMap? = null,
    val files: List<TorrentFileItem> = emptyList(),
    val errorMessageOverride: String? = null,
    val maxDownloadKbpsOverride: Int? = null,
    val maxUploadKbpsOverride: Int? = null,
    val exportedToPublicOverride: Boolean? = null,
    val priorityOverride: Int? = null
)

enum class TorrentAutoPauseReason {
    OFFLINE,
    WIFI_ONLY,
    METERED_DATA,
    DAILY_CAP,
    MOBILE_SEEDING,
    TASK_CAP,
    SCHEDULE,
    /** Android's dataSync time limit ran out; resumes once the user opens Getter. */
    TIME_LIMIT,
    /** The process died mid-transfer (OEM task killer, low memory, reboot, update). */
    INTERRUPTED
}

data class TorrentStreamBufferingState(
    val infoHash: String,
    val fileName: String,
    val completedBootstrapPieces: Int,
    val totalBootstrapPieces: Int,
    val downloadedBootstrapBytes: Long,
    val totalBootstrapBytes: Long,
    val downloadSpeedBps: Long,
    val connectedSeeds: Int,
    val connectedPeers: Int,
    val statusText: String
)

object TorrentFileHelper {
    private val STREAMABLE_VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "ts", "mts", "m2ts", "flv", "wmv", "ogv", "mpg", "mpeg"
    )
    private val STREAMABLE_AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "flac", "wav", "ogg", "opus", "aac", "wma"
    )

    fun isPlayableMediaName(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in STREAMABLE_VIDEO_EXTENSIONS || ext in STREAMABLE_AUDIO_EXTENSIONS
    }

    fun isVideoFileName(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in STREAMABLE_VIDEO_EXTENSIONS
    }

    fun isMagnetUri(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return raw.trim().startsWith("magnet:?", ignoreCase = true)
    }

    /** A magnet link that names a torrent, so it can be added before its details are known. */
    fun isCompleteMagnet(raw: String?): Boolean = isMagnetUri(raw) && extractInfoHashFromMagnet(raw.orEmpty()) != null

    fun isTorrentUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val clean = raw.trim().lowercase(Locale.ROOT).substringBefore('?').substringBefore('#')
        return clean.endsWith(".torrent")
    }

    fun extractMagnetFromText(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val regex = Regex("""magnet:\?[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        return regex.find(raw.trim())?.value
    }

    fun extractDisplayNameFromMagnet(magnetUri: String): String {
        val dnParam = magnetUri.substringAfter("?", "")
            .split("&")
            .firstOrNull { it.startsWith("dn=", ignoreCase = true) }
            ?.substringAfter("=")
        if (!dnParam.isNullOrBlank()) {
            val decoded = runCatching { java.net.URLDecoder.decode(dnParam, "UTF-8") }.getOrNull()
            if (!decoded.isNullOrBlank()) return decoded
        }
        val hash = extractInfoHashFromMagnet(magnetUri)
        return if (!hash.isNullOrBlank()) "Torrent ${hash.take(10)}" else "Magnet Torrent"
    }

    /**
     * The info-hash Getter keys a torrent by, matching libtorrent's "best" hash: for a BitTorrent v2 or
     * hybrid magnet that is the v2 SHA-256 hash cut to 40 hex characters, otherwise the v1 hash.
     */
    fun extractInfoHashFromMagnet(magnetUri: String): String? {
        val btmhRegex = Regex("""(?:^|[?&])xt=urn:btmh:1220([a-fA-F0-9]{64})""", RegexOption.IGNORE_CASE)
        btmhRegex.find(magnetUri)?.groupValues?.getOrNull(1)?.let { v2 ->
            return v2.take(40).lowercase(Locale.ROOT)
        }
        val btihRegex = Regex("""(?:^|[?&])xt=urn:btih:([a-zA-Z0-9]+)""", RegexOption.IGNORE_CASE)
        val raw = btihRegex.find(magnetUri)?.groupValues?.getOrNull(1)?.trim()
        if (!raw.isNullOrEmpty()) {
            return when (raw.length) {
                40 -> raw.lowercase(Locale.ROOT).takeIf { hex -> hex.all { it in '0'..'9' || it in 'a'..'f' } }
                32 -> base32ToHex(raw)?.lowercase(Locale.ROOT)
                else -> null
            }
        }
        return null
    }

    private fun base32ToHex(base32: String): String? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = base32.uppercase(Locale.ROOT).trimEnd('=')
        var buffer = 0
        var bitsLeft = 0
        val out = StringBuilder()
        for (ch in clean) {
            val idx = alphabet.indexOf(ch)
            if (idx < 0) return null
            buffer = (buffer shl 5) or idx
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                val byteVal = (buffer shr bitsLeft) and 0xFF
                out.append(String.format(Locale.US, "%02x", byteVal))
            }
        }
        return out.toString().takeIf { it.length == 40 }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 B/s"
        return "${MdmFileUtils.formatByteCount(bytesPerSec)}/s"
    }

    fun formatRatio(ratio: Float): String {
        return String.format(Locale.US, "%.2f", ratio.coerceAtLeast(0f))
    }

    /** The bare IP of a peer as the engine reports it: "tcp://1.2.3.4:6881" -> "1.2.3.4". */
    fun peerAddress(endpoint: String): String {
        val address = endpoint.trim().substringAfter("://")
        if (address.startsWith("[")) {
            return address.substringAfter("[").substringBefore("]")
        }
        return if (address.count { it == ':' } == 1) address.substringBefore(':') else address
    }

    fun countryCodeToFlagEmoji(code: String?): String {
        val clean = code?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (clean.length != 2 || !clean.all { it in 'A'..'Z' }) return ""
        val first = Character.codePointAt(clean, 0) - 0x41 + 0x1F1E6
        val second = Character.codePointAt(clean, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }
}
