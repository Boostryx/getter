package com.getter.core.backup

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Environment
import com.getter.browser.TabManager
import com.getter.core.DownloadCategory
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadStatus
import com.getter.core.SaveFolder
import com.getter.core.SaveFolders
import com.getter.core.SavePlace
import com.getter.core.SiteLogins
import com.getter.core.UserPreferencesManager
import com.getter.core.resolveDestinationFile
import com.getter.core.sanitizeFileName
import com.getter.data.AppDatabase
import com.getter.data.DownloadTaskEntity
import com.getter.media.MediaPreferences
import com.getter.search.added.AddedSources
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentStatusState
import com.getter.torrent.resolveWritableTorrentDir
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a restore added. Things that were already here are not counted. */
internal class RestoreResult(
    val sources: Int,
    val bookmarks: Int,
    val downloads: Int,
    val torrents: Int,
    /** The backup's download folder can't be used on this phone. */
    val folderLeftOut: Boolean
)

internal object BackupManager {
    private const val MOST_BYTES = 64 * 1024 * 1024

    suspend fun save(context: Context, to: Uri, withSecrets: Boolean) = withContext(Dispatchers.IO) {
        val everything = collect(context)
        val text = BackupFile.write(if (withSecrets) everything else BackupFile.withoutSecrets(everything))
        val output = context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("Can't write the backup")
        output.use { it.write(text.toByteArray()) }
    }

    /** Throws a [BackupException] when the file is not a usable backup. */
    suspend fun open(context: Context, from: Uri): Backup = withContext(Dispatchers.IO) {
        val bytes = try {
            context.contentResolver.openInputStream(from)?.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val part = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(part)
                    if (read < 0) break
                    if (buffer.size() + read > MOST_BYTES) throw BackupException()
                    buffer.write(part, 0, read)
                }
                buffer.toByteArray()
            }
        } catch (e: IOException) {
            throw BackupException(cause = e)
        } catch (e: SecurityException) {
            throw BackupException(cause = e)
        }
        BackupFile.read(String(bytes ?: throw BackupException()))
    }

    private suspend fun collect(context: Context): Backup {
        val db = AppDatabase.getInstance(context)
        AddedSources.load(context)
        SiteLogins.load()
        return Backup(
            createdAt = System.currentTimeMillis(),
            settings = read(appSettings(context), BackupSettings.app),
            mediaSettings = read(mediaSettings(context), BackupSettings.media),
            sources = AddedSources.items.value.map { BackupSource(it, AddedSources.siteFileText(context, it)) },
            bookmarks = TabManager.savedBookmarks(context),
            downloads = db.downloadDao().getAllTasksOnce(),
            torrents = db.torrentDao().getAllTorrentsOnce().map { torrent ->
                BackupTorrent(torrent, torrent.torrentFilePath?.let { path -> runCatching { File(path).readBytes() }.getOrNull() })
            },
            logins = SiteLogins.saved.value
        )
    }

    /**
     * Replaces the settings, and adds what is missing to the lists. Nothing is removed from them.
     * Getter keeps settings and lists in memory, so [restart] has to follow.
     */
    suspend fun restore(context: Context, backup: Backup): RestoreResult = withContext(Dispatchers.IO) {
        DownloadManagerCore.awaitTaskListLoaded()
        TorrentEngineManager.init(context)
        TorrentEngineManager.awaitInitialized()

        val folderFits = canUseFolder(context, backup)
        // The lists come first: if one of them fails, the settings are still the old ones.
        val savedFolders = SaveFolders.decode(backup.settings[UserPreferencesManager.KEY_CATEGORY_FOLDERS] as? String)
        val ownFolders = savedFolders.filterValues { canUseFolder(context, it.path, it.treeUri) }
            .mapValues { (_, folder) -> folder.copy(path = folder.path?.takeUnless { isPrivate(context, it) }) }
        val downloads = addDownloads(context, backup, folderFits, ownFolders)
        val torrents = addTorrents(context, backup)
        val sources = addSources(context, backup)
        val bookmarks = TabManager.addSavedBookmarks(context, backup.bookmarks)
        SiteLogins.addMissing(backup.logins)

        val kept = buildSet {
            if (!folderFits) addAll(BackupSettings.folder)
            // Without them in the backup, the ones on this phone stay.
            addAll(BackupSettings.secrets.filter { it !in backup.settings })
        }
        val settings = backup.settings - UserPreferencesManager.KEY_CATEGORY_FOLDERS +
            listOfNotNull(SaveFolders.encode(ownFolders)?.let { UserPreferencesManager.KEY_CATEGORY_FOLDERS to it })
        write(appSettings(context), settings, BackupSettings.app.keys - kept)
        write(mediaSettings(context), backup.mediaSettings, BackupSettings.media.keys)
        RestoreResult(sources, bookmarks, downloads, torrents, folderLeftOut = !folderFits || ownFolders.size < savedFolders.size)
    }

    fun restart(context: Context) {
        val start = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component ?: return
        context.startActivity(Intent.makeRestartActivityTask(start))
        Runtime.getRuntime().exit(0)
    }

    private fun appSettings(context: Context) =
        context.applicationContext.getSharedPreferences(UserPreferencesManager.PREFS_NAME, Context.MODE_PRIVATE)

    private fun mediaSettings(context: Context) =
        context.applicationContext.getSharedPreferences(MediaPreferences.FILE, Context.MODE_PRIVATE)

    private fun read(from: SharedPreferences, types: Map<String, SettingType>): Map<String, Any> = buildMap {
        for ((key, value) in from.all) if (key in types && value != null) put(key, value)
    }

    /** Settings that are not in [values] go back to their default, as they were when the backup was made. */
    private fun write(to: SharedPreferences, values: Map<String, Any>, keys: Set<String>) {
        val edit = to.edit()
        for (key in keys) {
            when (val value = values[key]) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is String -> edit.putString(key, value)
                is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
                else -> edit.remove(key)
            }
        }
        if (!edit.commit()) throw IOException("Can't save the settings")
    }

    private fun canUseFolder(context: Context, backup: Backup): Boolean {
        val tree = backup.settings[UserPreferencesManager.KEY_DOWNLOAD_DIR_TREE_URI] as? String
        return canUseFolder(context, backup.settings[UserPreferencesManager.KEY_DOWNLOAD_DIR] as? String, tree)
    }

    private fun canUseFolder(context: Context, path: String?, tree: String?): Boolean {
        if (!tree.isNullOrBlank()) return canUseTree(context, tree)
        if (path.isNullOrBlank()) return true
        val folder = File(path)
        return isShared(folder) && (folder.isDirectory || folder.mkdirs()) && folder.canWrite()
    }

    private fun canUseTree(context: Context, tree: String): Boolean =
        context.contentResolver.persistedUriPermissions.any { it.uri.toString() == tree && it.isWritePermission }

    /** In the phone's own storage that all apps see, and so not among Getter's private files. */
    private fun isShared(file: File): Boolean {
        val root = Environment.getExternalStorageDirectory().canonicalFile
        return runCatching { file.canonicalFile.startsWith(root) }.getOrDefault(false)
    }

    /** Getter deletes the files of a download with it, so a path from a backup must not lead to Getter's own data. */
    private fun isPrivate(context: Context, path: String): Boolean {
        val file = File(path)
        if (!file.isAbsolute) return true
        return runCatching {
            listOf(context.dataDir, context.noBackupFilesDir).any { file.canonicalFile.startsWith(it.canonicalFile) }
        }.getOrDefault(true)
    }

    private suspend fun addDownloads(
        context: Context,
        backup: Backup,
        folderFits: Boolean,
        ownFolders: Map<DownloadCategory, SaveFolder>
    ): Int {
        val dao = AppDatabase.getInstance(context).downloadDao()
        val here = dao.getAllTasksOnce().mapTo(HashSet()) { it.id }
        val taken = HashSet<String>()
        val savedMain = (backup.settings[UserPreferencesManager.KEY_DOWNLOAD_DIR] as? String)?.takeIf { folderFits }
        val main = if (savedMain == null) SaveFolders.main() else {
            SaveFolder(savedMain, backup.settings[UserPreferencesManager.KEY_DOWNLOAD_DIR_TREE_URI] as? String)
        }
        var added = 0
        for (saved in backup.downloads) {
            if (!here.add(saved.id)) continue
            val download = saved.copy(destinationTreeUri = saved.destinationTreeUri?.takeIf { canUseTree(context, it) })
            val isDone = download.status == DownloadStatus.COMPLETED.name
            val isContent = download.destinationPath.startsWith("content://", ignoreCase = true)
            if (isDone && !isContent && isPrivate(context, download.destinationPath)) continue
            if (isDone) {
                dao.upsertTask(download)
            } else {
                val place = placeOf(download, SaveFolders.placeFor(DownloadCategory.fromName(download.category), ownFolders, main))
                val name = sanitizeFileName(if (place.inside.isEmpty()) File(download.destinationPath).name else download.title)
                // It starts over, and must not write over a file that has its name.
                val path = DownloadManagerCore.resolveDestinationFile(name, place, extraReservedPaths = taken).absolutePath
                taken += path
                dao.upsertTask(download.copy(destinationPath = path, destinationTreeUri = place.folder.treeUri))
            }
            added++
        }
        return added
    }

    /** Where an unfinished download goes: where it was going, if that is possible here, else to the [usual] place. */
    private fun placeOf(download: DownloadTaskEntity, usual: SavePlace): SavePlace {
        val old = File(download.destinationPath)
        val parent = old.parentFile?.takeIf { old.isAbsolute && isShared(it) }
        val tree = download.destinationTreeUri
        return when {
            parent != null -> SavePlace(SaveFolder(parent.path, tree))
            tree != null && tree != usual.folder.treeUri -> SavePlace(SaveFolder(null, tree))
            else -> usual
        }
    }

    private suspend fun addTorrents(context: Context, backup: Backup): Int {
        val dao = AppDatabase.getInstance(context).torrentDao()
        val here = dao.getAllTorrentsOnce().mapTo(HashSet()) { it.infoHash }
        var added = 0
        for (saved in backup.torrents) {
            val torrent = saved.torrent
            if (!here.add(torrent.infoHash)) continue
            if (isPrivate(context, torrent.savePath)) continue
            val file = saved.torrentFile?.let { bytes ->
                File(TorrentEngineManager.metaDir(), "${torrent.infoHash}.torrent").apply { writeBytes(bytes) }
            }
            val isDone = torrent.status == TorrentStatusState.COMPLETED.name
            dao.upsertTorrent(
                torrent.copy(
                    torrentFilePath = file?.absolutePath,
                    savePath = if (isDone) torrent.savePath else TorrentEngineManager.resolveWritableTorrentDir(torrent.savePath).absolutePath,
                    destinationTreeUri = torrent.destinationTreeUri?.takeIf { canUseTree(context, it) }
                )
            )
            added++
        }
        return added
    }

    private fun addSources(context: Context, backup: Backup): Int {
        AddedSources.load(context)
        val here = AddedSources.items.value.associateBy { it.key }
        var added = 0
        for (saved in backup.sources) {
            val own = here[saved.source.key]
            val bringsKey = own != null && own.apiKey.isEmpty() && saved.source.apiKey.isNotEmpty()
            if (own != null && !bringsKey) continue
            if (AddedSources.restore(context, saved.source, saved.siteFile)) added++
        }
        return added
    }
}
