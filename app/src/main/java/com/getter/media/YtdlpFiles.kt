package com.getter.media

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Getter's own additions to yt-dlp: the plugins that use WebView, and compiled code for a faster start. */
internal class YtdlpFiles(context: Context) {
    private val app = context.applicationContext
    private val tools = File(app.noBackupFilesDir, "media_tools")
    private val library = File(app.noBackupFilesDir, "youtubedl-android")
    private val nativeDir = File(app.applicationInfo.nativeLibraryDir)

    /** The program itself, where the library keeps it. An update replaces its whole folder. */
    private val archive = File(library, "yt-dlp/yt-dlp")
    private val marker = File(archive.parentFile, "precompiled")

    /** Compiled code only suits the Python it was made with, which comes with the app. */
    private val wantedMarker: String get() = "1 " + File(nativeDir, "libpython.zip.so").length()

    /** The folder for `--plugin-dirs`, written again when an app update changed it. */
    fun pluginDir(): File {
        val plugins = File(tools, "plugins")
        val folder = File(plugins, "getter/yt_dlp_plugins/extractor")
        // yt-dlp loads everything it finds here, also what another version of Getter left behind.
        folder.listFiles()?.filter { it.isFile && it.name !in PLUGINS }?.forEach { it.delete() }
        PLUGINS.forEach { install(it, File(folder, it)) }
        return plugins
    }

    /**
     * Where the plugin keeps YouTube's players (about 4 MB each). Another version of
     * yt-dlp may not understand them, so each has its own. Older ones are deleted here.
     */
    fun cacheDir(version: String?): File {
        val all = File(app.cacheDir, "yt-dlp-cache")
        val current = File(all, version.orEmpty().filter { it.isLetterOrDigit() || it == '.' }.ifEmpty { "unknown" })
        all.listFiles()?.filter { it != current }?.forEach { it.deleteRecursively() }
        oldPlayers(File(current, "challenge-solver").listFiles().orEmpty().toList()).forEach { it.delete() }
        return current
    }

    private fun install(asset: String, target: File): File {
        val wanted = app.assets.open("ytdlp/$asset").use { it.readBytes() }
        if (target.isFile && target.readBytes().contentEquals(wanted)) return target
        target.parentFile?.mkdirs()
        val part = File(target.parentFile, target.name + ".part")
        part.writeBytes(wanted)
        if (!part.renameTo(target)) throw IOException("Couldn't write ${target.name}")
        return target
    }

    fun needsPrecompiling(): Boolean =
        archive.isFile && runCatching { marker.readText() }.getOrNull() != wantedMarker

    /**
     * Makes a copy of yt-dlp with compiled code and checks that it starts. It takes several seconds, but nothing has
     * to wait for it. Pass the result to [use] when no yt-dlp is running.
     */
    suspend fun precompile(): Precompiled? = runInterruptible(Dispatchers.IO) {
        val from = stateOf(archive)
        val copy = File(app.cacheDir, "yt-dlp-precompiled")
        try {
            python(install("precompile.py", File(tools, "precompile.py")).path, archive.path, copy.path)
            val before = python(archive.path, "--version")
            val after = python(copy.path, "--version")
            if (after.isBlank() || after != before) throw IOException("It says version \"$after\" instead of \"$before\"")
            Precompiled(copy, from)
        } catch (e: IOException) {
            Log.w(TAG, "yt-dlp couldn't be precompiled: $e")
            copy.delete()
            null
        }
    }

    /** Puts [precompiled] in place, unless yt-dlp was updated in the meantime. */
    fun use(precompiled: Precompiled): Boolean {
        val replaced = stateOf(archive) == precompiled.from && precompiled.file.renameTo(archive)
        if (replaced) marker.writeText(wantedMarker) else precompiled.file.delete()
        return replaced
    }

    class Precompiled(val file: File, val from: Pair<Long, Long>)

    private fun stateOf(file: File) = file.length() to file.lastModified()

    /** Runs the library's Python the way the library does, and returns what it printed. */
    private fun python(vararg args: String): String {
        val home = File(library, "packages/python/usr")
        val process = ProcessBuilder(listOf(File(nativeDir, "libpython.so").path) + args).redirectErrorStream(true).apply {
            environment()["LD_LIBRARY_PATH"] = File(home, "lib").path
            environment()["PYTHONHOME"] = home.path
            environment()["HOME"] = home.path
            environment()["TMPDIR"] = app.cacheDir.path
        }.start()
        try {
            process.outputStream.close()
            val output = process.inputStream.bufferedReader().readText().trim()
            if (!process.waitFor(PYTHON_TIMEOUT_S, TimeUnit.SECONDS)) throw IOException("Python didn't finish")
            if (process.exitValue() != 0) throw IOException(output.takeLast(300))
            return output
        } finally {
            process.destroyForcibly()
        }
    }

    internal companion object {
        private const val TAG = "GetterMedia"
        private const val PYTHON_TIMEOUT_S = 5L
        private const val KEPT_PLAYERS = 3

        /** In `assets/ytdlp`. The first is used by the others. */
        private val PLUGINS = listOf("_getter.py", "webview_solver.py", "webview_pages.py", "vimeo_player.py", "soundcloud_search.py")

        /** YouTube uses a few players at a time and replaces them within days. */
        fun oldPlayers(files: List<File>): List<File> = files.sortedByDescending { it.lastModified() }.drop(KEPT_PLAYERS)
    }
}
