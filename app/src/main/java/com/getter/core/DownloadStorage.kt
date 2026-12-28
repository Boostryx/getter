package com.getter.core

import android.net.Uri
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.update

private fun DownloadManagerCore.isDirectoryWritable(dir: File): Boolean {
    val now = System.currentTimeMillis()
    val key = dir.absolutePath
    writableDirCache[key]?.let { (cachedAt, ok) ->
        if (now - cachedAt < 30_000L && dir.exists()) return ok
    }
    val ok = runCatching {
        if (!dir.exists() && !dir.mkdirs()) return@runCatching false
        val probe = File(dir, ".opd_write_probe_${System.nanoTime()}")
        if (probe.createNewFile()) {
            probe.delete()
            true
        } else {
            false
        }
    }.getOrDefault(false)
    writableDirCache[key] = now to ok
    return ok
}

internal fun DownloadManagerCore.resolveDestinationFile(
    cleanFileName: String,
    category: DownloadCategory,
    customDirectoryPath: String? = null,
    useCategorySubfolder: Boolean = true,
    extraReservedPaths: Set<String> = emptySet()
): File {
    val cleanCustom = customDirectoryPath?.trim()?.takeIf { it.isNotBlank() }
    val configuredRoot = File(cleanCustom ?: UserPreferencesManager.downloadDirectory.value)
    val appFallbackRoot = appContext?.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
        ?: configuredRoot

    val targetDir = if (!useCategorySubfolder) {
        when {
            isDirectoryWritable(configuredRoot) -> configuredRoot
            else -> {
                if (appFallbackRoot.absolutePath != configuredRoot.absolutePath) warnStorageFallback(configuredRoot)
                val categoryUnderApp = File(appFallbackRoot, category.folderName)
                if (isDirectoryWritable(categoryUnderApp)) categoryUnderApp else appFallbackRoot
            }
        }
    } else {
        val categoryUnderConfigured = File(configuredRoot, category.folderName)
        when {
            isDirectoryWritable(categoryUnderConfigured) -> categoryUnderConfigured
            isDirectoryWritable(configuredRoot) -> configuredRoot
            else -> {
                if (appFallbackRoot.absolutePath != configuredRoot.absolutePath) warnStorageFallback(configuredRoot)
                val categoryUnderApp = File(appFallbackRoot, category.folderName)
                if (isDirectoryWritable(categoryUnderApp)) categoryUnderApp else appFallbackRoot
            }
        }
    }
    val baseName = cleanFileName.substringBeforeLast(".", cleanFileName)
    val extension = cleanFileName.substringAfterLast(".", "")
    var candidate = File(targetDir, cleanFileName)
    var counter = 1

    val activePaths = _activeDownloads.value.map { it.destinationPath }.toHashSet()
    while (candidate.exists() ||
        File("${candidate.absolutePath}.part").exists() ||
        File("${candidate.absolutePath}.vpart").exists() ||
        File("${candidate.absolutePath}.apart").exists() ||
        candidate.absolutePath in activePaths ||
        candidate.absolutePath in extraReservedPaths
    ) {
        val numberedName = if (extension.isNotEmpty() && extension != cleanFileName) {
            "${baseName}_($counter).$extension"
        } else {
            "${baseName}_($counter)"
        }
        candidate = File(targetDir, numberedName)
        counter++
    }
    return candidate
}

internal fun DownloadManagerCore.findExistingFileOnStorage(
    cleanFileName: String,
    category: DownloadCategory,
    customDirectoryPath: String? = null
): File? {
    val cleanCustom = customDirectoryPath?.trim()?.takeIf { it.isNotBlank() }
    val configuredRoot = File(cleanCustom ?: UserPreferencesManager.downloadDirectory.value)
    val appFallbackRoot = appContext?.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
    val candidates = linkedSetOf<File>().apply {
        if (cleanCustom != null) {
            add(File(configuredRoot, cleanFileName))
            add(File(File(configuredRoot, category.folderName), cleanFileName))
        } else {
            add(File(File(configuredRoot, category.folderName), cleanFileName))
            add(File(configuredRoot, cleanFileName))
        }
        if (appFallbackRoot != null && appFallbackRoot.absolutePath != configuredRoot.absolutePath) {
            add(File(File(appFallbackRoot, category.folderName), cleanFileName))
            add(File(appFallbackRoot, cleanFileName))
        }
    }
    return candidates.firstOrNull { it.exists() && it.isFile && it.length() > 0L }
}

/** Moves the task's file (or its partial file) to [newName]; returns the new path, or null on failure. */
internal fun DownloadManagerCore.renameFileOnStorage(task: DownloadTask, newName: String): String? {
    val path = task.destinationPath
    if (path.startsWith("content://")) {
        val ctx = appContext ?: return null
        val uri = Uri.parse(path)
        val renamed = runCatching {
            if (android.provider.DocumentsContract.isDocumentUri(ctx, uri)) {
                android.provider.DocumentsContract.renameDocument(ctx.contentResolver, uri, newName)
            } else {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, newName)
                }
                if (ctx.contentResolver.update(uri, values, null, null) > 0) uri else null
            }
        }.getOrNull()
        return renamed?.toString()
    }
    val oldFile = File(path)
    val parent = oldFile.parentFile ?: return null
    val target = File(parent, newName)
    // Android's shared storage ignores upper and lower case, so "Movie.mp4" already "exists" as "movie.mp4".
    val onlyCaseChanges = oldFile.name.equals(newName, ignoreCase = true)
    if (target.canonicalFile.parentFile?.canonicalPath != parent.canonicalPath) return null
    if (oldFile.isFile) {
        val renamed = if (onlyCaseChanges) changeCase(oldFile, target) else !target.exists() && oldFile.renameTo(target)
        if (!renamed) return null
        return target.absolutePath
    }
    // Not finished yet: move the partial file along, so the download completes under the new name.
    val oldPart = File("${oldFile.absolutePath}.part")
    val newPart = File("${target.absolutePath}.part")
    if (!onlyCaseChanges && (target.exists() || newPart.exists())) return null
    if (oldPart.exists()) {
        val renamed = if (onlyCaseChanges) changeCase(oldPart, newPart) else oldPart.renameTo(newPart)
        if (!renamed) return null
        File("${oldPart.absolutePath}.prealloc").takeIf { it.exists() }
            ?.renameTo(File("${newPart.absolutePath}.prealloc"))
    }
    return target.absolutePath
}

/** Goes through another name, because Android 10 and older keep the old one when only the case changes. */
private fun changeCase(from: File, to: File): Boolean {
    val between = File(from.parentFile, "${from.name}.renaming")
    if (between.exists() || !from.renameTo(between)) return false
    if (between.renameTo(to)) return true
    between.renameTo(from)
    return false
}

internal fun DownloadManagerCore.deleteDownloadArtifacts(path: String): Boolean {
    if (path.isBlank()) return true
    var allRemoved = true
    runCatching {
        if (path.startsWith("content://", ignoreCase = true)) {
            val resolver = appContext?.contentResolver ?: return false
            val uri = Uri.parse(path)
            val deleted = runCatching {
                if (uri.authority == android.provider.MediaStore.AUTHORITY) {
                    resolver.delete(uri, null, null) > 0
                } else {
                    android.provider.DocumentsContract.deleteDocument(resolver, uri)
                }
            }.getOrDefault(false)
            if (!deleted) {
                android.util.Log.w("GetterCore", "Could not delete document $path")
                allRemoved = false
            }
            return allRemoved
        }
        val file = File(path)
        if (file.exists() && !file.delete()) {
            android.util.Log.w("GetterCore", "Could not delete file ${file.absolutePath}")
            allRemoved = false
        }
        listOf(
            File("$path.part"),
            File("$path.part.prealloc"),
            File("$path.vpart"),
            File("$path.vpart.ok"),
            File("$path.apart"),
            File("$path.apart.ok")
        ).forEach { sidecar ->
            if (sidecar.exists() && !sidecar.delete()) {
                android.util.Log.w("GetterCore", "Could not delete ${sidecar.absolutePath}")
                allRemoved = false
            }
        }
        file.parentFile?.listFiles { f ->
            f.isFile && (f.name.startsWith("${file.nameWithoutExtension}.mux_tmp.") ||
                f.name.startsWith("${file.nameWithoutExtension}.native_mux_tmp."))
        }?.forEach { it.delete() }
    }
    return allRemoved
}

internal fun DownloadManagerCore.commitStagingFile(staging: File, target: File, expectedBytes: Long) {
    if (target.exists()) target.delete()
    if (staging.renameTo(target)) {
        FilePreallocator.release(staging)
        return
    }
    try {
        staging.copyTo(target, overwrite = true)
        if (expectedBytes > 0L && target.length() != expectedBytes) {
            throw IOException("Couldn't finalize the file (wrote ${target.length()} of $expectedBytes bytes)")
        }
    } catch (t: Throwable) {
        runCatching { target.delete() }
        throw t
    }
    staging.delete()
    FilePreallocator.release(staging)
}

internal fun DownloadManagerCore.verifySufficientStorage(parentDir: File?, requiredBytes: Long) {
    if (parentDir == null || requiredBytes <= 0L) return
    val usable = runCatching { parentDir.usableSpace }.getOrDefault(0L)
    if (usable in 1L until requiredBytes) {
        throw IOException("Not enough storage space available")
    }
}

internal fun DownloadManagerCore.toastOnMain(message: String) {
    val ctx = appContext ?: return
    android.os.Handler(android.os.Looper.getMainLooper()).post {
        android.widget.Toast.makeText(ctx, message, android.widget.Toast.LENGTH_LONG).show()
    }
}

// The finished file couldn't be copied out of app storage, so it isn't where the user will look.
internal fun DownloadManagerCore.warnExportFailed(title: String) {
    toastOnMain(tr("Couldn't copy \u201C{0}\u201D to your save folder. It's kept in Getter's app storage.", title))
}

private fun DownloadManagerCore.warnStorageFallback(configuredRoot: File) {
    val now = System.currentTimeMillis()
    if (now - lastStorageFallbackWarningMs < 10 * 60 * 1000L) return
    lastStorageFallbackWarningMs = now
    toastOnMain(
        tr("{0} isn't writable. Saving in app storage; finished files are copied to Downloads/Getter.", configuredRoot.name)
    )
}
