package com.getter.media

import android.content.Context
import android.util.Log
import com.getter.core.ProxyType
import com.getter.core.UserPreferencesManager
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * The bundled yt-dlp (with its own Python and QuickJS for sites that need a JS runtime) and FFmpeg.
 *
 * Both are unpacked by youtubedl-android on first use (a few seconds, once per app version), so nothing
 * here runs on app start: the first extraction or merge initializes them, and the Settings screen shows
 * their state. yt-dlp updates itself from GitHub (stable / nightly / master); FFmpeg ships with the app.
 */
object MediaRuntime {
    private const val TAG = "GetterMedia"
    private const val AUTO_UPDATE_INTERVAL_MS = 3L * 24 * 60 * 60 * 1000

    data class State(
        val initializing: Boolean = false,
        val ytdlpReady: Boolean = false,
        val ffmpegReady: Boolean = false,
        val ytdlpVersion: String? = null,
        val initError: String? = null,
        val updating: Boolean = false,
        val lastUpdateMessage: String? = null
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val initMutex = Mutex()
    private val updateMutex = Mutex()
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var ffmpegPathCache: String? = null

    /** Unpacks and initializes yt-dlp and FFmpeg once. Returns true when yt-dlp can run. */
    suspend fun ensureReady(context: Context): Boolean = withContext(Dispatchers.IO) {
        val s = _state.value
        if (s.ytdlpReady && s.ffmpegReady) return@withContext true
        val app = context.applicationContext
        MediaPreferences.init(app)
        initMutex.withLock {
            if (_state.value.ytdlpReady && _state.value.ffmpegReady) return@withLock true
            _state.update { it.copy(initializing = true) }
            var error: String? = null
            var ytOk = _state.value.ytdlpReady
            var ffOk = _state.value.ffmpegReady
            if (!ytOk) {
                runCatching { YoutubeDL.getInstance().init(app); ytOk = true }
                    .onFailure { error = "yt-dlp couldn't start: ${it.message ?: it.javaClass.simpleName}"; Log.e(TAG, "yt-dlp init", it) }
            }
            if (!ffOk) {
                runCatching { FFmpeg.getInstance().init(app); ffOk = true }
                    .onFailure { if (error == null) error = "FFmpeg couldn't start: ${it.message}"; Log.e(TAG, "ffmpeg init", it) }
            }
            val version = if (ytOk) runCatching { YoutubeDL.getInstance().version(app) }.getOrNull() else null
            _state.update {
                it.copy(
                    initializing = false,
                    ytdlpReady = ytOk,
                    ffmpegReady = ffOk && resolveFfmpegPath(app) != null,
                    ytdlpVersion = version ?: it.ytdlpVersion,
                    initError = error
                )
            }
            if (ytOk) maybeAutoUpdate(app)
            ytOk
        }
    }

    /** Updates yt-dlp from the chosen channel. Returns a message for the user. */
    suspend fun updateYtdlp(context: Context, channel: YtdlpChannel = MediaPreferences.channel.value): Result<String> =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            updateMutex.withLock {
                _state.update { it.copy(updating = true) }
                val result = runCatching {
                    if (!ensureReady(app)) throw IllegalStateException(_state.value.initError ?: "yt-dlp isn't available")
                    val target = when (channel) {
                        YtdlpChannel.STABLE -> YoutubeDL.UpdateChannel._STABLE
                        YtdlpChannel.NIGHTLY -> YoutubeDL.UpdateChannel._NIGHTLY
                        YtdlpChannel.MASTER -> YoutubeDL.UpdateChannel._MASTER
                    }
                    val status = YoutubeDL.getInstance().updateYoutubeDL(app, target)
                    val version = runCatching { YoutubeDL.getInstance().version(app) }.getOrNull()
                    _state.update { it.copy(ytdlpVersion = version ?: it.ytdlpVersion) }
                    MediaPreferences.lastAutoUpdateCheckMs = System.currentTimeMillis()
                    when (status) {
                        YoutubeDL.UpdateStatus.DONE -> "yt-dlp updated to ${version ?: "the latest version"}"
                        YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "yt-dlp is up to date (${version ?: channel.label})"
                        else -> "yt-dlp update check finished"
                    }
                }
                val message = result.fold({ it }, { "Update failed: ${friendlyUpdateError(it)}" })
                _state.update { it.copy(updating = false, lastUpdateMessage = message) }
                result.fold({ Result.success(it) }, { Result.failure(IllegalStateException(message, it)) })
            }
        }

    private fun friendlyUpdateError(t: Throwable): String {
        val m = t.message.orEmpty()
        return when {
            m.contains("Unable to resolve host", true) || m.contains("UnknownHost", true) -> "no internet connection"
            m.contains("rate limit", true) || m.contains("403") -> "GitHub is limiting requests, try again later"
            m.isBlank() -> t.javaClass.simpleName
            else -> m.take(120)
        }
    }

    /** Keeps yt-dlp fresh: sites change often and old versions stop working. At most every few days. */
    private fun maybeAutoUpdate(app: Context) {
        if (!MediaPreferences.autoUpdateYtdlp.value) return
        val last = MediaPreferences.lastAutoUpdateCheckMs
        val now = System.currentTimeMillis()
        if (last > 0L && now - last < AUTO_UPDATE_INTERVAL_MS) return
        MediaPreferences.lastAutoUpdateCheckMs = now
        bgScope.launch { runCatching { updateYtdlp(app) } }
    }

    // ---------------------------------------------------------------- FFmpeg

    /** Path of the bundled FFmpeg binary (shipped as libffmpeg.so so Android installs it executable). */
    fun resolveFfmpegPath(context: Context): String? {
        ffmpegPathCache?.let { if (File(it).exists()) return it }
        val candidates = listOf(
            File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so"),
            File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/bin/ffmpeg")
        )
        val found = candidates.firstOrNull { it.isFile && it.length() > 0L } ?: return null
        runCatching { found.setExecutable(true) }
        ffmpegPathCache = found.absolutePath
        return found.absolutePath
    }

    private fun ffmpegEnvironment(context: Context): Map<String, String> {
        val libDirs = linkedSetOf<String>()
        val base = File(context.noBackupFilesDir, "youtubedl-android/packages")
        listOf("ffmpeg/usr/lib", "python/usr/lib").map { File(base, it) }.filter { it.isDirectory }
            .forEach { libDirs += it.absolutePath }
        context.applicationInfo.nativeLibraryDir?.let { libDirs += it }
        System.getenv("LD_LIBRARY_PATH")?.takeIf { it.isNotBlank() }?.let { libDirs += it }
        return mapOf(
            "LD_LIBRARY_PATH" to libDirs.joinToString(":"),
            "HOME" to context.filesDir.absolutePath,
            "TMPDIR" to context.cacheDir.absolutePath
        )
    }

    /**
     * Runs FFmpeg with [args] (without the binary itself). Cancelling the coroutine kills the process.
     * Returns the exit code and the last lines of its output.
     */
    suspend fun runFfmpeg(context: Context, args: List<String>): Pair<Int, String> {
        val app = context.applicationContext
        ensureReady(app)
        val bin = resolveFfmpegPath(app) ?: throw IllegalStateException("The tool that joins video and audio isn't available on this device")
        return withContext(Dispatchers.IO) {
            val pb = ProcessBuilder(listOf(bin) + args).redirectErrorStream(true)
            pb.environment().putAll(ffmpegEnvironment(app))
            val process = pb.start()
            try {
                runInterruptible {
                    val tail = ArrayDeque<String>()
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { line ->
                            if (tail.size >= 25) tail.removeFirst()
                            tail.addLast(line)
                        }
                    }
                    process.waitFor() to tail.joinToString("\n")
                }
            } finally {
                if (process.isAlive) {
                    process.destroy()
                    if (!process.waitFor(800, TimeUnit.MILLISECONDS)) process.destroyForcibly()
                }
            }
        }
    }

    // ---------------------------------------------------------------- yt-dlp

    /**
     * Runs a yt-dlp request. Cancelling the coroutine kills the process (and its children).
     * [onLine] receives each output line (progress lines included).
     */
    suspend fun runYtdlp(
        context: Context,
        request: YoutubeDLRequest,
        processId: String,
        onLine: ((String) -> Unit)? = null
    ): YoutubeDLResponse {
        if (!ensureReady(context)) throw IllegalStateException(_state.value.initError ?: "The video tools aren't ready yet. Check your connection and try again.")
        return coroutineScope {
            val killer = launch(Dispatchers.IO) {
                try {
                    awaitCancellation()
                } finally {
                    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
                }
            }
            try {
                runInterruptible(Dispatchers.IO) {
                    YoutubeDL.getInstance().execute(request, processId) { _, _, line ->
                        onLine?.invoke(line)
                    }
                }
            } finally {
                killer.cancel()
            }
        }
    }

    /** Network options shared by every yt-dlp call: the app's proxy, timeouts and retries. */
    fun applyNetworkOptions(request: YoutubeDLRequest) {
        request.addOption("--socket-timeout", 20)
        request.addOption("--retries", 10)
        request.addOption("--extractor-retries", 3)
        request.addOption("--no-warnings")
        proxyUrl()?.let { request.addOption("--proxy", it) }
    }

    private fun proxyUrl(): String? {
        val type = UserPreferencesManager.proxyType.value
        val host = UserPreferencesManager.proxyHost.value.trim()
        if (type == ProxyType.DIRECT || host.isBlank()) return null
        val port = UserPreferencesManager.proxyPort.value.coerceIn(1, 65535)
        val scheme = if (type == ProxyType.SOCKS5) "socks5" else "http"
        val user = UserPreferencesManager.proxyUsername.value.trim()
        val auth = if (user.isNotBlank()) {
            val pass = UserPreferencesManager.proxyPassword.value
            "${URLEncoder.encode(user, "UTF-8")}:${URLEncoder.encode(pass, "UTF-8")}@"
        } else ""
        return "$scheme://$auth$host:$port"
    }
}
