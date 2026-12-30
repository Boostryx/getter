package com.getter.core.backup

import com.getter.browser.BrowserBookmark
import com.getter.core.DownloadStatus
import com.getter.core.SiteLogin
import com.getter.core.SiteLogins
import com.getter.core.decodeCustomHeadersMap
import com.getter.data.DownloadTaskEntity
import com.getter.data.TorrentTaskEntity
import com.getter.search.added.AddedSource
import com.getter.search.added.AddedSources
import com.getter.torrent.TorrentStatusState
import java.util.Base64
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class BackupSource(val source: AddedSource, val siteFile: String?)

internal class BackupTorrent(val torrent: TorrentTaskEntity, val torrentFile: ByteArray?)

internal class Backup(
    val createdAt: Long,
    val settings: Map<String, Any>,
    val mediaSettings: Map<String, Any>,
    val sources: List<BackupSource>,
    val bookmarks: List<BrowserBookmark>,
    val downloads: List<DownloadTaskEntity>,
    val torrents: List<BackupTorrent>,
    val logins: List<SiteLogin> = emptyList(),
    /** There were passwords or keys, and the person chose to leave them out. */
    val secretsLeftOut: Boolean = false
)

internal class BackupException(val isFromNewerApp: Boolean = false, cause: Throwable? = null) : Exception(cause)

/** The backup as text. Everything read from it is checked, because people can open and change the file. */
internal object BackupFile {
    private const val APP = "Getter"
    private const val FORMAT = 1
    private val downloadId = Regex("[A-Za-z0-9_-]{1,64}")
    private val infoHash = Regex("[0-9a-f]{40}|[0-9a-f]{64}")
    private val secretHeader = Regex("auth|cookie|token|key|secret|session", RegexOption.IGNORE_CASE)

    fun write(backup: Backup): String = JSONObject()
        .put("app", APP)
        .put("format", FORMAT)
        .put("createdAt", backup.createdAt)
        .put("secretsLeftOut", backup.secretsLeftOut)
        .put("settings", settingsToJson(backup.settings))
        .put("mediaSettings", settingsToJson(backup.mediaSettings))
        .put("sources", JSONArray(AddedSources.toJson(backup.sources.map { it.source })))
        .put("siteFiles", JSONObject().apply { backup.sources.forEach { put(it.source.key, it.siteFile ?: return@forEach) } })
        .put("logins", SiteLogins.toJson(backup.logins))
        .put("bookmarks", JSONArray(backup.bookmarks.map {
            JSONObject().put("id", it.id).put("title", it.title).put("url", it.url).put("createdAt", it.createdAt)
        }))
        .put("downloads", JSONArray(backup.downloads.map(::downloadToJson)))
        .put("torrents", JSONArray(backup.torrents.map(::torrentToJson)))
        .toString(1)

    /** Throws a [BackupException] when [text] is not a backup this version can read. */
    fun read(text: String): Backup {
        val json = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw BackupException(cause = e)
        }
        val format = json.optInt("format")
        if (json.optString("app") != APP || format < 1) throw BackupException()
        if (format > FORMAT) throw BackupException(isFromNewerApp = true)
        return Backup(
            createdAt = json.optLong("createdAt"),
            settings = settingsFromJson(json.optJSONObject("settings"), BackupSettings.app),
            mediaSettings = settingsFromJson(json.optJSONObject("mediaSettings"), BackupSettings.media),
            sources = sourcesFromJson(json),
            bookmarks = json.objects("bookmarks") {
                BrowserBookmark(it.getString("id"), it.getString("title"), it.webLink("url"), it.optLong("createdAt"))
            },
            downloads = json.objects("downloads", ::downloadFromJson),
            torrents = json.objects("torrents", ::torrentFromJson),
            logins = json.optJSONArray("logins")?.let { SiteLogins.fromJson(it.toString()) }.orEmpty(),
            secretsLeftOut = json.optBoolean("secretsLeftOut")
        )
    }

    /** Takes out passwords, keys and sign-ins. */
    fun withoutSecrets(backup: Backup): Backup {
        val hadSecrets = BackupSettings.secrets.any { !(backup.settings[it] as? String).isNullOrEmpty() } ||
            backup.sources.any { it.source.apiKey.isNotEmpty() } || backup.logins.isNotEmpty()
        return Backup(
            createdAt = backup.createdAt,
            settings = backup.settings - BackupSettings.secrets,
            mediaSettings = backup.mediaSettings,
            sources = backup.sources.map { BackupSource(it.source.copy(apiKey = ""), it.siteFile) },
            bookmarks = backup.bookmarks,
            downloads = backup.downloads.map { it.copy(cookies = null, customHeadersJson = withoutSignIns(it.customHeadersJson)) },
            torrents = backup.torrents,
            secretsLeftOut = hadSecrets
        )
    }

    private fun withoutSignIns(headers: String?): String? {
        val kept = decodeCustomHeadersMap(headers).filterKeys { !secretHeader.containsMatchIn(it) }
        return if (kept.isEmpty()) null else JSONObject(kept).toString()
    }

    private fun settingsToJson(settings: Map<String, Any>) = JSONObject().apply {
        settings.toSortedMap().forEach { (key, value) -> put(key, if (value is Set<*>) JSONArray(value) else value) }
    }

    private fun settingsFromJson(json: JSONObject?, types: Map<String, SettingType>): Map<String, Any> = buildMap {
        for ((key, type) in types) {
            val value = json?.opt(key) ?: continue
            val checked: Any? = when (type) {
                SettingType.SWITCH -> value as? Boolean
                SettingType.NUMBER -> (value as? Number)?.toInt()
                SettingType.TEXT -> value as? String
                SettingType.TEXTS -> (value as? JSONArray)?.let { list -> (0 until list.length()).mapNotNull { list.opt(it) as? String }.toSet() }
            }
            if (checked != null) put(key, checked)
        }
    }

    private fun sourcesFromJson(json: JSONObject): List<BackupSource> {
        val siteFiles = json.optJSONObject("siteFiles")
        return json.objects("sources") { item ->
            val source = AddedSources.fromJson(JSONArray().put(item).toString()).single()
            if (source.isServer) BackupSource(source.copy(link = item.webLink("link")), null)
            else BackupSource(source, siteFiles?.getString(source.key) ?: throw JSONException("No site file"))
        }
    }

    // The raw server answer is left out: it is only for looking at, and can hold sign-ins.
    private fun downloadToJson(it: DownloadTaskEntity) = JSONObject()
        .put("id", it.id).put("title", it.title).put("url", it.url).put("refererUrl", it.refererUrl)
        .put("totalBytes", it.totalBytes).put("downloadedBytes", it.downloadedBytes).put("status", it.status)
        .put("category", it.category).put("mimeType", it.mimeType).put("destinationPath", it.destinationPath)
        .put("cookies", it.cookies).put("userAgent", it.userAgent).put("requestedThreads", it.requestedThreads)
        .put("supportsRanges", it.supportsRanges).put("speedLimitKbps", it.speedLimitKbps)
        .put("companionAudioUrl", it.companionAudioUrl).put("mergeContainer", it.mergeContainer)
        .put("extractorSourceUrl", it.extractorSourceUrl).put("downloadMode", it.downloadMode)
        .put("thumbnailUrl", it.thumbnailUrl).put("destinationTreeUri", it.destinationTreeUri)
        .put("customHeadersJson", it.customHeadersJson).put("createdAt", it.createdAt).put("updatedAt", it.updatedAt)
        .put("priority", it.priority).put("groupId", it.groupId).put("groupName", it.groupName)

    /** Unfinished downloads come back paused and start over, as their partial files are not in the backup. */
    private fun downloadFromJson(json: JSONObject): DownloadTaskEntity {
        val isDone = json.getString("status") == DownloadStatus.COMPLETED.name
        return DownloadTaskEntity(
            id = json.getString("id").also { if (!downloadId.matches(it)) throw JSONException("Bad id") },
            title = json.getString("title"),
            url = json.webLink("url"),
            refererUrl = json.text("refererUrl"),
            totalBytes = json.getLong("totalBytes"),
            downloadedBytes = if (isDone) json.getLong("downloadedBytes") else 0L,
            status = (if (isDone) DownloadStatus.COMPLETED else DownloadStatus.PAUSED).name,
            category = json.getString("category"),
            mimeType = json.getString("mimeType"),
            destinationPath = json.getString("destinationPath"),
            cookies = json.text("cookies"),
            userAgent = json.text("userAgent"),
            requestedThreads = json.getInt("requestedThreads").coerceIn(1, 32),
            supportsRanges = json.optBoolean("supportsRanges"),
            errorCode = null,
            errorMessage = null,
            speedLimitKbps = json.optInt("speedLimitKbps").coerceAtLeast(0),
            companionAudioUrl = json.text("companionAudioUrl"),
            mergeContainer = json.text("mergeContainer"),
            extractorSourceUrl = json.text("extractorSourceUrl"),
            downloadMode = json.text("downloadMode"),
            thumbnailUrl = json.text("thumbnailUrl"),
            destinationTreeUri = json.text("destinationTreeUri"),
            customHeadersJson = json.text("customHeadersJson"),
            createdAt = json.getLong("createdAt"),
            updatedAt = json.getLong("updatedAt"),
            priority = json.optInt("priority", 1),
            groupId = json.text("groupId"),
            groupName = json.text("groupName")
        )
    }

    private fun torrentToJson(it: BackupTorrent): JSONObject = it.torrent.let { t ->
        JSONObject()
            .put("infoHash", t.infoHash).put("name", t.name).put("magnetUri", t.magnetUri).put("savePath", t.savePath)
            .put("totalSizeBytes", t.totalSizeBytes).put("selectedSizeBytes", t.selectedSizeBytes)
            .put("downloadedBytes", t.downloadedBytes).put("uploadedBytes", t.uploadedBytes)
            .put("pieceCount", t.pieceCount).put("pieceLength", t.pieceLength).put("status", t.status)
            .put("sequentialDownload", t.sequentialDownload).put("selectedFileIndicesCsv", t.selectedFileIndicesCsv)
            .put("createdAt", t.createdAt).put("updatedAt", t.updatedAt).put("maxDownloadKbps", t.maxDownloadKbps)
            .put("maxUploadKbps", t.maxUploadKbps).put("filePrioritiesCsv", t.filePrioritiesCsv)
            .put("exportedToPublic", t.exportedToPublic).put("destinationTreeUri", t.destinationTreeUri)
            .put("priority", t.priority)
            .put("torrentFile", it.torrentFile?.let { bytes -> Base64.getEncoder().encodeToString(bytes) })
    }

    /** Torrents come back stopped, so nothing starts to download or seed by itself. */
    private fun torrentFromJson(json: JSONObject): BackupTorrent {
        val status = TorrentStatusState.fromName(json.getString("status"))
        val isDone = status == TorrentStatusState.COMPLETED || status == TorrentStatusState.SEEDING
        val file = json.text("torrentFile")?.let { Base64.getDecoder().decode(it) }
        val magnet = json.text("magnetUri")?.takeIf { it.startsWith("magnet:", ignoreCase = true) }
        if (file == null && magnet == null) throw JSONException("Nothing to start this torrent with")
        val torrent = TorrentTaskEntity(
            // The hash becomes a file name.
            infoHash = json.getString("infoHash").also { if (!infoHash.matches(it)) throw JSONException("Bad hash") },
            name = json.getString("name"),
            magnetUri = magnet,
            torrentFilePath = null,
            resumeDataPath = null,
            savePath = json.getString("savePath"),
            totalSizeBytes = json.getLong("totalSizeBytes"),
            selectedSizeBytes = json.getLong("selectedSizeBytes"),
            downloadedBytes = if (isDone) json.getLong("downloadedBytes") else 0L,
            uploadedBytes = json.optLong("uploadedBytes"),
            pieceCount = json.optInt("pieceCount"),
            pieceLength = json.optInt("pieceLength"),
            status = (if (isDone) TorrentStatusState.COMPLETED else TorrentStatusState.PAUSED).name,
            sequentialDownload = json.optBoolean("sequentialDownload"),
            selectedFileIndicesCsv = json.text("selectedFileIndicesCsv"),
            errorMessage = null,
            createdAt = json.getLong("createdAt"),
            updatedAt = json.getLong("updatedAt"),
            maxDownloadKbps = json.optInt("maxDownloadKbps").coerceAtLeast(0),
            maxUploadKbps = json.optInt("maxUploadKbps").coerceAtLeast(0),
            filePrioritiesCsv = json.text("filePrioritiesCsv"),
            exportedToPublic = isDone && json.optBoolean("exportedToPublic"),
            destinationTreeUri = json.text("destinationTreeUri"),
            priority = json.optInt("priority", 1)
        )
        return BackupTorrent(torrent, file)
    }

    /** Reads the entries of a list and skips the ones that are damaged. */
    private fun <T> JSONObject.objects(name: String, read: (JSONObject) -> T): List<T> {
        val list = optJSONArray(name) ?: return emptyList()
        return (0 until list.length()).mapNotNull { index ->
            try {
                read(list.getJSONObject(index))
            } catch (_: JSONException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    private fun JSONObject.text(name: String): String? = if (isNull(name)) null else getString(name)

    private fun JSONObject.webLink(name: String): String = getString(name).also {
        if (!it.startsWith("https://", ignoreCase = true) && !it.startsWith("http://", ignoreCase = true)) throw JSONException("Not a web link")
    }
}
