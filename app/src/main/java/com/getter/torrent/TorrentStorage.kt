package com.getter.torrent

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.data.TorrentTaskEntity
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.libtorrent4j.TorrentInfo

internal fun TorrentEngineManager.resolveWritableTorrentDir(preferredPath: String?): File {
    val ctx = requireNotNull(appContext) { "TorrentEngineManager not initialized" }
    val requested = preferredPath?.takeIf { it.isNotBlank() }
        ?: UserPreferencesManager.downloadDirectory.value
    if (!requested.startsWith("content://", ignoreCase = true)) {
        val candidate = File(requested)
        if (canNativePosixWrite(candidate)) {
            return candidate
        }
    }
    val appExternalBase = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: ctx.filesDir
    val fallback = File(appExternalBase, "Torrents").apply { mkdirs() }
    Log.w(
        TAG,
        "Native POSIX write unavailable for $requested; using writable torrent dir ${fallback.absolutePath}"
    )
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(
            ctx,
            tr("Download folder isn't writable. Saving torrent in app storage; it will be copied to Downloads when finished."),
            Toast.LENGTH_LONG
        ).show()
    }
    return fallback
}

internal fun TorrentEngineManager.isInAppPrivateStorage(ctx: Context, path: String): Boolean {
    if (path.isBlank()) return false
    val roots = listOfNotNull(ctx.getExternalFilesDir(null), ctx.filesDir)
    val target = runCatching { File(path).canonicalPath }.getOrDefault(path)
    return roots.any { root ->
        val rootPath = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
        target == rootPath || target.startsWith(rootPath + File.separator)
    }
}

private fun TorrentEngineManager.canNativePosixWrite(dir: File): Boolean {
    return runCatching {
        if (!dir.exists() && !dir.mkdirs()) return@runCatching false
        if (!dir.isDirectory) return@runCatching false
        val probeDir = File(dir, ".op_probe_${System.nanoTime()}")
        if (!probeDir.mkdirs()) return@runCatching false
        try {
            val probeFile = File(probeDir, "rw.tmp")
            probeFile.writeBytes(byteArrayOf(0x4F, 0x50, 0x44, 0x4C))
            val ok = probeFile.exists() && probeFile.length() == 4L
            probeFile.delete()
            ok
        } finally {
            probeDir.deleteRecursively()
        }
    }.getOrDefault(false)
}

fun TorrentEngineManager.openTorrentFile(context: Context, fileItem: TorrentFileItem) {
    val appCtx = context.applicationContext
    scope.launch {
        val file = File(fileItem.fullPath)
        if (!file.exists()) {
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(
                    appCtx,
                    "Buffering first pieces… wait a moment to play",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            return@launch
        }
        val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(file.extension)
        val intent = SystemFileIntegration.buildOpenFileChooserIntent(
            context = appCtx,
            filePath = file.absolutePath,
            mimeType = mime,
            title = fileItem.name
        )
        if (intent != null) {
            withContext(Dispatchers.Main) {
                runCatching { context.startActivity(intent) }
                    .onFailure {
                        android.widget.Toast.makeText(
                            appCtx,
                            "No app found to play ${file.extension.uppercase(Locale.ROOT)}",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
            }
        }
    }
}

fun TorrentEngineManager.exportTorrentToPublicDownloads(
    infoHash: String,
    onResult: ((exportedCount: Int, error: String?) -> Unit)? = null
) {
    scope.launch {
        val hash = infoHash.lowercase(Locale.ROOT)
        val ctx = appContext
        val entity = torrentDao?.getTorrentByHash(hash)
        if (ctx == null || entity == null) {
            withContext(Dispatchers.Main) { onResult?.invoke(0, "Torrent not found") }
            return@launch
        }
        val sm = sessionManager
        val handle = if (sm != null && sm.isRunning) findHandle(sm, hash) else null
        val ti = runCatching { handle?.torrentFile() }.getOrNull()
            ?: entity.torrentFilePath?.let { File(it) }?.takeIf { it.exists() }?.let {
                runCatching { TorrentInfo(it) }.getOrNull()
            }
        val (count, err) = performExportToPublicDownloads(ctx, entity, ti)
        rebuildTorrentList()
        withContext(Dispatchers.Main) {
            onResult?.invoke(count, err)
        }
    }
}

internal suspend fun TorrentEngineManager.performExportToPublicDownloads(
    ctx: Context,
    entity: TorrentTaskEntity,
    ti: TorrentInfo?
): Pair<Int, String?> {
    val hash = entity.infoHash
    if (!exportingHashes.add(hash)) return 0 to null
    return try {
        val selectedSet = parseSelectedCsv(entity.selectedFileIndicesCsv)
        val sourceEntries = mutableListOf<Pair<File, String>>()

        val safeBaseDir = runCatching { File(entity.savePath).canonicalFile }.getOrNull()
        if (ti != null && ti.isValid) {
            val fs = ti.files()
            for (i in 0 until fs.numFiles()) {
                if (fs.padFileAt(i)) continue
                if (selectedSet != null && i !in selectedSet) continue
                val rel = fs.filePath(i)
                val src = File(entity.savePath, rel)
                val insideRoot = safeBaseDir == null ||
                    runCatching { src.canonicalPath.startsWith(safeBaseDir.path) }.getOrDefault(false)
                if (insideRoot && src.exists() && src.isFile && src.length() > 0L) {
                    sourceEntries.add(src to rel)
                }
            }
        } else {
            val fallbackRoot = File(entity.savePath, entity.name)
            if (fallbackRoot.exists()) {
                if (fallbackRoot.isFile) {
                    sourceEntries.add(fallbackRoot to fallbackRoot.name)
                } else {
                    fallbackRoot.walkTopDown().filter { it.isFile && it.length() > 0L }.forEach { f ->
                        val rel = f.relativeTo(File(entity.savePath)).path.replace('\\', '/')
                        sourceEntries.add(f to rel)
                    }
                }
            }
        }

        if (sourceEntries.isEmpty()) {
            return 0 to "No completed files found to export"
        }

        var exportedCount = 0
        val customTreeUri = entity.destinationTreeUri?.takeIf { it.startsWith("content://", ignoreCase = true) }

        if (customTreeUri != null) {
            val safeTorrentFolder = sanitizePathSegment(entity.name).ifBlank { "Torrent" }
            for ((src, relPath) in sourceEntries) {
                val parentSegments = sanitizeRelativeSegments(relPath.substringBeforeLast('/', ""))
                    .ifEmpty { if (sourceEntries.size > 1) listOf(safeTorrentFolder) else emptyList() }
                val targetTreeUri = SystemFileIntegration.resolveOrCreateSafSubfolder(
                    context = ctx,
                    rootTreeUri = Uri.parse(customTreeUri),
                    relativeSubfolders = parentSegments
                )?.toString() ?: customTreeUri
                val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(src.extension)
                val ok = SystemFileIntegration.exportFileToSafTree(
                    context = ctx,
                    sourceFile = src,
                    treeUriString = targetTreeUri,
                    displayName = src.name,
                    mimeType = mime
                ) != null
                if (ok) exportedCount++
            }
        } else {
            val publicDownloadPath = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            ).absolutePath
            val alreadyInPublicDownloads = entity.savePath.startsWith(publicDownloadPath, ignoreCase = true)

            if (alreadyInPublicDownloads) {
                for ((src, _) in sourceEntries) {
                    val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(src.extension)
                    SystemFileIntegration.scanMediaFile(ctx, src, mime)
                    exportedCount++
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = ctx.contentResolver
                val safeTorrentFolder = sanitizePathSegment(entity.name).ifBlank { "Torrent" }
                for ((src, relPath) in sourceEntries) {
                    val parentSegments = sanitizeRelativeSegments(relPath.substringBeforeLast('/', ""))
                    val subDir = if (parentSegments.isNotEmpty()) {
                        "${Environment.DIRECTORY_DOWNLOADS}/Getter/${parentSegments.joinToString("/")}"
                    } else {
                        "${Environment.DIRECTORY_DOWNLOADS}/Getter/$safeTorrentFolder"
                    }
                    if (isAlreadyExportedInMediaStore(resolver, subDir, src.name, src.length())) {
                        exportedCount++
                        continue
                    }
                    val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(src.extension)
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, src.name)
                        put(MediaStore.Downloads.MIME_TYPE, mime)
                        put(MediaStore.Downloads.RELATIVE_PATH, subDir)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val insertedUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    if (insertedUri != null) {
                        val copyOk = runCatching {
                            val out = resolver.openOutputStream(insertedUri)
                                ?: throw IllegalStateException("Unable to open MediaStore destination stream")
                            out.use { stream ->
                                src.inputStream().use { inp -> inp.copyTo(stream, 64 * 1024) }
                            }
                            val finishValues = ContentValues().apply {
                                put(MediaStore.Downloads.IS_PENDING, 0)
                            }
                            resolver.update(insertedUri, finishValues, null, null)
                        }.isSuccess
                        if (copyOk) {
                            exportedCount++
                        } else {
                            runCatching { resolver.delete(insertedUri, null, null) }
                        }
                    }
                }
            } else {
                val destBase = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "Getter"
                ).apply { mkdirs() }
                val canonicalBase = destBase.canonicalPath
                for ((src, relPath) in sourceEntries) {
                    val safeParts = sanitizeRelativeSegments(relPath)
                    if (safeParts.isEmpty()) continue
                    val destFile = safeParts.fold(destBase) { acc, seg -> File(acc, seg) }
                    if (!destFile.canonicalFile.startsWith(File(canonicalBase))) continue
                    if (destFile.exists() && destFile.length() == src.length()) {
                        exportedCount++
                        continue
                    }
                    destFile.parentFile?.mkdirs()
                    val copyOk = runCatching {
                        src.inputStream().use { inp ->
                            destFile.outputStream().use { out -> inp.copyTo(out, 64 * 1024) }
                        }
                    }.isSuccess
                    if (copyOk) {
                        val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(destFile.extension)
                        SystemFileIntegration.scanMediaFile(ctx, destFile, mime)
                        exportedCount++
                    }
                }
            }
        }

        val allExported = exportedCount >= sourceEntries.size && exportedCount > 0
        if (allExported) {
            torrentDao?.updateExportedToPublic(hash, true)
            liveRuntimeMap.compute(hash) { _, prev ->
                (prev ?: LiveTorrentRuntime()).copy(exportedToPublicOverride = true)
            }
        }
        val errMsg = if (exportedCount == 0) "Export failed — unable to write files to storage" else null
        exportedCount to errMsg
    } catch (t: Throwable) {
        Log.e(TAG, "Auto-export to public Downloads failed for $hash", t)
        0 to (t.message ?: "Export failed")
    } finally {
        exportingHashes.remove(hash)
    }
}

private fun TorrentEngineManager.sanitizeRelativeSegments(rawRel: String): List<String> {
    return rawRel.replace('\\', '/')
        .split('/')
        .mapNotNull { seg ->
            val trimmed = seg.trim()
            if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") {
                null
            } else {
                sanitizePathSegment(trimmed).takeIf { it.isNotBlank() && it != "." && it != ".." }
            }
        }
}

private fun TorrentEngineManager.isAlreadyExportedInMediaStore(
    resolver: android.content.ContentResolver,
    relativeDir: String,
    displayName: String,
    expectedSize: Long
): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || expectedSize <= 0L) return false
    val normalizedNoSlash = relativeDir.trimEnd('/')
    val withSlash = "$normalizedNoSlash/"
    return runCatching {
        val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.SIZE)
        val selection =
            "(${MediaStore.Downloads.RELATIVE_PATH} = ? OR ${MediaStore.Downloads.RELATIVE_PATH} = ?) AND " +
                "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.SIZE} = ? AND " +
                "${MediaStore.Downloads.IS_PENDING} = 0"
        val args = arrayOf(normalizedNoSlash, withSlash, displayName, expectedSize.toString())
        resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, args, null)?.use { c ->
            c.moveToFirst()
        } ?: false
    }.getOrDefault(false)
}

private fun TorrentEngineManager.sanitizePathSegment(raw: String): String {
    // "." and ".." would point at another folder instead of naming one.
    return raw.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().take(80).takeUnless { it == "." || it == ".." }.orEmpty()
}

/**
 * Removes the copies [performExportToPublicDownloads] made, found at the same places it writes to.
 * A copy is only deleted when its name and size match the torrent's file.
 */
internal fun TorrentEngineManager.deleteExportedCopies(entity: TorrentTaskEntity) {
    val ctx = appContext ?: return
    val publicDownloadPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
    val customTreeUri = entity.destinationTreeUri?.takeIf { it.startsWith("content://", ignoreCase = true) }
    // Saved straight into Downloads: those are the torrent's own files, which the engine deletes.
    if (customTreeUri == null && entity.savePath.startsWith(publicDownloadPath, ignoreCase = true)) return

    val handleTi = sessionManager?.takeIf { it.isRunning }?.let { findHandle(it, entity.infoHash) }
        ?.let { h -> runCatching { h.torrentFile() }.getOrNull() }
    val ti = handleTi?.takeIf { it.isValid }
        ?: entity.torrentFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() in 1L..MAX_TORRENT_FILE_BYTES }
            ?.let { runCatching { TorrentInfo(it) }.getOrNull() }?.takeIf { it.isValid }
        ?: return
    val fs = ti.files()
    val entries = (0 until fs.numFiles())
        .filter { !fs.padFileAt(it) && fs.fileSize(it) > 0L }
        .map { Triple(fs.filePath(it).replace('\\', '/'), fs.fileName(it), fs.fileSize(it)) }
    if (entries.isEmpty()) return
    val safeTorrentFolder = sanitizePathSegment(entity.name).ifBlank { "Torrent" }

    if (customTreeUri != null) {
        val root = Uri.parse(customTreeUri)
        for ((relPath, name, size) in entries) {
            val parentSegments = sanitizeRelativeSegments(relPath.substringBeforeLast('/', ""))
                .ifEmpty { if (entries.size > 1) listOf(safeTorrentFolder) else emptyList() }
            SystemFileIntegration.deleteSafFile(ctx, root, parentSegments, name, size)
        }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = ctx.contentResolver
        for ((relPath, name, size) in entries) {
            val parentSegments = sanitizeRelativeSegments(relPath.substringBeforeLast('/', ""))
            val subDir = if (parentSegments.isNotEmpty()) {
                "${Environment.DIRECTORY_DOWNLOADS}/Getter/${parentSegments.joinToString("/")}"
            } else {
                "${Environment.DIRECTORY_DOWNLOADS}/Getter/$safeTorrentFolder"
            }
            val noSlash = subDir.trimEnd('/')
            runCatching {
                val selection =
                    "(${MediaStore.Downloads.RELATIVE_PATH} = ? OR ${MediaStore.Downloads.RELATIVE_PATH} = ?) AND " +
                        "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.SIZE} = ?"
                val args = arrayOf(noSlash, "$noSlash/", name, size.toString())
                resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Downloads._ID),
                    selection,
                    args,
                    null
                )?.use { c ->
                    while (c.moveToNext()) {
                        val uri = android.content.ContentUris.withAppendedId(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            c.getLong(0)
                        )
                        runCatching { resolver.delete(uri, null, null) }
                    }
                }
            }
        }
    } else {
        val destBase = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Getter")
        val canonicalBase = runCatching { destBase.canonicalPath }.getOrNull() ?: return
        for ((relPath, _, size) in entries) {
            val safeParts = sanitizeRelativeSegments(relPath)
            if (safeParts.isEmpty()) continue
            val destFile = safeParts.fold(destBase) { acc, seg -> File(acc, seg) }
            if (!destFile.canonicalFile.startsWith(File(canonicalBase))) continue
            if (destFile.isFile && destFile.length() == size) {
                destFile.delete()
                destFile.canonicalFile.parentFile?.let { TorrentFileCleaner.removeEmptyFolders(it, File(canonicalBase)) }
            }
        }
    }
}

internal fun TorrentEngineManager.deleteTorrentDataFromDiskFallback(entity: TorrentTaskEntity) {
    val saveRoot = runCatching { File(entity.savePath).canonicalFile }.getOrNull() ?: return
    // libtorrent keeps pieces of unselected files in "<savePath>/.<infohash>.parts" and only removes it itself
    // when the torrent is in the session, which a paused torrent restored after a restart is not.
    val partFileHash = entity.infoHash.lowercase(Locale.ROOT)
    if (partFileHash.isNotEmpty() && partFileHash.all { it in '0'..'9' || it in 'a'..'f' }) {
        runCatching { File(saveRoot, ".$partFileHash.parts").delete() }
    }
    // Without the file list nothing was downloaded, or it can't be known which files are the torrent's.
    val metaFile = entity.torrentFilePath?.let { File(it) }
        ?.takeIf { it.exists() && it.length() in 1L..MAX_TORRENT_FILE_BYTES } ?: return
    val paths = runCatching {
        val fs = TorrentInfo(metaFile).files()
        (0 until fs.numFiles()).map { fs.filePath(it) }
    }.getOrNull() ?: return
    TorrentFileCleaner.deleteFiles(saveRoot, paths)
}
