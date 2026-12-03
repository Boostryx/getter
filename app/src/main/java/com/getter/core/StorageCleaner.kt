package com.getter.core

import android.content.Context
import android.util.Log
import com.getter.media.MediaDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files

/**
 * What Getter keeps in its own storage (the "User data" figure in Android's app info), and a safe way to
 * clear the part that is only left over: temporary files from finished, failed or removed downloads,
 * downloaded app updates that were already installed, and the video tools' scratch files.
 *
 * Anything an unfinished download still needs (saved video pieces, cookies of a running extraction, an
 * update waiting to be installed) is kept.
 */
object StorageCleaner {
    private const val TAG = "StorageCleaner"
    private const val BUSY_MIN_AGE_MS = 30 * 60 * 1000L

    data class Report(
        /** yt-dlp, Python and FFmpeg, unpacked from the app on first use. Needed for video downloads. */
        val videoToolsBytes: Long,
        /** WebView's data: sign-ins, site storage and the browser's cache. */
        val browserBytes: Long,
        /** The downloads list, torrent info, ad-block lists and settings. */
        val appDataBytes: Long,
        /** Safe to delete. */
        val leftoverBytes: Long,
        val totalBytes: Long
    )

    suspend fun measure(context: Context): Report = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        val dataDir = ctx.dataDir
        val tools = sizeOf(File(ctx.noBackupFilesDir, "youtubedl-android"))
        val browser = dataDir.listFiles().orEmpty().filter { it.name.startsWith("app_webview") }.sumOf(::sizeOf) +
            sizeOf(File(ctx.cacheDir, "WebView"))
        val leftovers = leftoverFiles(ctx, busy = false).sumOf(::sizeOf) + orphanWorkBytes(ctx)
        val internal = dataDir.listFiles().orEmpty().filter { it.name != "lib" }.sumOf(::sizeOf)
        val external = listOfNotNull(ctx.getExternalFilesDir(null), ctx.externalCacheDir).sumOf(::sizeOf)
        val total = internal + external
        Report(
            videoToolsBytes = tools,
            browserBytes = browser,
            appDataBytes = (total - tools - browser - leftovers).coerceAtLeast(0L),
            leftoverBytes = leftovers,
            totalBytes = total
        )
    }

    /** Deletes the leftovers [measure] counted. Returns the bytes freed. */
    suspend fun cleanLeftovers(context: Context): Long = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        val busy = isBusy()
        var freed = 0L
        leftoverFiles(ctx, busy).forEach { f ->
            val size = sizeOf(f)
            if (f.deleteRecursively()) freed += size
        }
        // Without the downloads list we can't tell which saved pieces are still needed
        if (DownloadManagerCore.tasksLoaded) {
            freed += MediaDownloader.sweepOrphans(ctx, unfinishedTaskIds(), minAgeMs = 0L)
        }
        Log.i(TAG, "Freed $freed bytes")
        freed
    }

    /** At startup: an update APK that was downloaded earlier is either installed by now or stale. */
    fun dropOldUpdateFiles(context: Context) {
        if (updateInProgress()) return
        runCatching { File(context.applicationContext.cacheDir, "updates").deleteRecursively() }
    }

    private fun leftoverFiles(ctx: Context, busy: Boolean): List<File> {
        val cutoff = if (busy) System.currentTimeMillis() - BUSY_MIN_AGE_MS else Long.MAX_VALUE
        val keepUpdates = updateInProgress()
        val out = ArrayList<File>()
        ctx.cacheDir.listFiles().orEmpty().forEach { f ->
            when {
                f.name == "WebView" -> Unit // the browser's own cache, managed by the browser
                f.name == "updates" && keepUpdates -> Unit
                f.lastModified() > cutoff -> Unit // may belong to a download that is running now
                else -> out += f
            }
        }
        ctx.externalCacheDir?.listFiles().orEmpty().filterTo(out) { it.lastModified() <= cutoff }
        // yt-dlp's own cache (HOME is the files folder): rebuilt as needed
        File(ctx.filesDir, ".cache").takeIf { it.exists() && !busy }?.let { out += it }
        return out
    }

    private fun orphanWorkBytes(ctx: Context): Long {
        if (!DownloadManagerCore.tasksLoaded) return 0L
        val root = MediaDownloader.workDir(ctx, "probe").parentFile ?: return 0L
        val keep = unfinishedTaskIds().map { MediaDownloader.workDir(ctx, it).name }.toSet()
        return root.listFiles().orEmpty().filter { it.isDirectory && it.name !in keep }.sumOf(::sizeOf)
    }

    /** Tasks whose saved pieces must stay: everything that isn't finished. */
    private fun unfinishedTaskIds(): Set<String> =
        DownloadManagerCore.activeDownloads.value
            .filter { it.status != DownloadStatus.COMPLETED }
            .map { it.id }
            .toSet()

    private fun isBusy(): Boolean = DownloadManagerCore.activeDownloads.value.any {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.MERGING
    }

    private fun updateInProgress(): Boolean = when (AppUpdateManager.state.value) {
        is AppUpdateState.Downloading, is AppUpdateState.ReadyToInstall -> true
        else -> false
    }

    /** Size on disk, without following links out of the folder. */
    private fun sizeOf(file: File): Long {
        return runCatching {
            if (Files.isSymbolicLink(file.toPath())) return 0L
            if (file.isFile) return file.length()
            var total = 0L
            file.listFiles()?.forEach { total += sizeOf(it) }
            total
        }.getOrDefault(0L)
    }
}
