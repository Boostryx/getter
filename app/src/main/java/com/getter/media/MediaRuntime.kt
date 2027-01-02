package com.getter.media

import android.content.Context
import android.util.Log
import com.getter.browser.BrowserDnsProxy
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
import kotlinx.coroutines.delay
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
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import com.getter.core.DownloadProblem
import com.getter.core.tr
import com.getter.core.trDynamic

object MediaRuntime {
    private const val TAG = "GetterMedia"
    private const val AUTO_UPDATE_INTERVAL_MS = 24L * 60 * 60 * 1000
    private const val AUTO_UPDATE_RETRY_MS = 60L * 60 * 1000
    private const val CHECK_AFTER_OPENING_MS = 15_000L
    private const val AUTO_UPDATE_IDLE_POLL_MS = 15_000L
    private const val PRECOMPILE_IDLE_POLL_MS = 3_000L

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

    // An update rewrites the yt-dlp files, so it must never overlap a running yt-dlp process.
    // Runs take this gate only to register themselves; an update holds it for its whole length.
    private val runGate = Mutex()
    private val activeRuns = AtomicInteger(0)

    private class YtdlpBusyException : IllegalStateException("yt-dlp is busy")
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val precompileMutex = Mutex()
    private val autoUpdateMutex = Mutex()
    private val openingCheckPlanned = AtomicBoolean(false)

    @Volatile
    private var ffmpegPathCache: String? = null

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
                    .onFailure { error = tr("yt-dlp couldn't start: {0}", it.message ?: it.javaClass.simpleName); Log.e(TAG, "yt-dlp init", it) }
            }
            if (!ffOk) {
                runCatching { FFmpeg.getInstance().init(app); ffOk = true }
                    .onFailure { if (error == null) error = tr("FFmpeg couldn't start: {0}", it.message); Log.e(TAG, "ffmpeg init", it) }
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
            if (ytOk) bgScope.launch {
                maybeAutoUpdate(app)
                precompileYtdlp(app)
            }
            ytOk
        }
    }

    suspend fun updateYtdlp(
        context: Context,
        channel: YtdlpChannel = MediaPreferences.channel.value,
        quietWhenBusy: Boolean = false
    ): Result<String> =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            updateMutex.withLock {
                _state.update { it.copy(updating = true) }
                val result = runCatching {
                    if (!ensureReady(app)) throw IllegalStateException(_state.value.initError ?: "yt-dlp isn't available")
                    runGate.withLock {
                        if (activeRuns.get() > 0) throw YtdlpBusyException()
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
                            YoutubeDL.UpdateStatus.DONE -> tr("yt-dlp updated to {0}", version ?: tr("the latest version"))
                            YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> tr("yt-dlp is up to date ({0})", version ?: channel.label)
                            else -> tr("yt-dlp update check finished")
                        }
                    }
                }
                val failure = result.exceptionOrNull()
                if (failure is YtdlpBusyException && quietWhenBusy) {
                    _state.update { it.copy(updating = false) }
                    return@withLock Result.failure(failure)
                }
                // Not here: the update is done, and compiling takes a while.
                if (result.isSuccess) bgScope.launch { precompileYtdlp(app) }
                val message = result.fold({ it }, { tr("Update failed: {0}", friendlyUpdateError(it)) })
                _state.update { it.copy(updating = false, lastUpdateMessage = message) }
                result.fold({ Result.success(it) }, { Result.failure(IllegalStateException(message, it)) })
            }
        }

    private fun friendlyUpdateError(t: Throwable): String {
        val m = t.message.orEmpty()
        return when {
            m.contains("Unable to resolve host", true) || m.contains("UnknownHost", true) -> tr("no internet connection")
            m.contains("rate limit", true) || m.contains("403") -> tr("GitHub is limiting requests, try again later")
            t is YtdlpBusyException -> tr("a video is still being read or downloaded, try again when it finishes")
            m.isBlank() -> t.javaClass.simpleName
            else -> trDynamic(DownloadProblem.messageOf(t))
        }
    }

    /** Once a day. A time in the future comes from a clock that was wrong then. */
    internal fun isAutoUpdateDue(lastMs: Long, nowMs: Long): Boolean = nowMs - lastMs !in 0 until AUTO_UPDATE_INTERVAL_MS

    /** Runs after each use of yt-dlp as well as at the start, because Getter can stay open for days. */
    private suspend fun maybeAutoUpdate(app: Context) {
        fun isDue() = MediaPreferences.autoUpdateYtdlp.value &&
            isAutoUpdateDue(MediaPreferences.lastAutoUpdateCheckMs, System.currentTimeMillis())
        if (!isDue() || !autoUpdateMutex.tryLock()) return
        try {
            // Let the extraction that triggered this go first, then update while yt-dlp is idle.
            repeat(240) {
                delay(AUTO_UPDATE_IDLE_POLL_MS)
                if (activeRuns.get() > 0) return@repeat
                if (!isDue()) return
                val result = updateYtdlp(app, quietWhenBusy = true)
                val failure = result.exceptionOrNull() ?: return
                if (failure is YtdlpBusyException) return@repeat
                // No internet, for example. Trying again soon is better than waiting for the next day.
                MediaPreferences.lastAutoUpdateCheckMs = System.currentTimeMillis() - AUTO_UPDATE_INTERVAL_MS + AUTO_UPDATE_RETRY_MS
                return
            }
        } finally {
            autoUpdateMutex.unlock()
        }
    }

    /**
     * Runs the daily check when Getter is opened, so the update is there before the next video. Only for
     * people who used the video tools before: nobody else needs them started.
     */
    fun checkForUpdateAfterOpening(context: Context) {
        val app = context.applicationContext
        if (!openingCheckPlanned.compareAndSet(false, true)) return
        bgScope.launch {
            try {
                delay(CHECK_AFTER_OPENING_MS)
                MediaPreferences.init(app)
                val last = MediaPreferences.lastAutoUpdateCheckMs
                val isDue = last > 0L && MediaPreferences.autoUpdateYtdlp.value && isAutoUpdateDue(last, System.currentTimeMillis())
                if (isDue && ensureReady(app)) maybeAutoUpdate(app)
            } finally {
                openingCheckPlanned.set(false)
            }
        }
    }

    /** Python compiles all of yt-dlp each time it starts, unless the compiled code is kept. */
    private suspend fun precompileYtdlp(app: Context) = precompileMutex.withLock {
        val files = YtdlpFiles(app)
        if (!files.needsPrecompiling()) return@withLock
        val precompiled = files.precompile() ?: return@withLock
        // Like an update, the swap must not touch a running yt-dlp.
        while (true) {
            val done = updateMutex.withLock {
                runGate.withLock {
                    (activeRuns.get() == 0).also { idle -> if (idle) files.use(precompiled) }
                }
            }
            if (done) return@withLock
            delay(PRECOMPILE_IDLE_POLL_MS)
        }
    }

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

    suspend fun runYtdlp(
        context: Context,
        request: YoutubeDLRequest,
        processId: String,
        // Whether [request] has the cookies of the normal browser. Never for Incognito.
        browserCookies: Boolean = false,
        onLine: ((String) -> Unit)? = null
    ): YoutubeDLResponse {
        if (!ensureReady(context)) throw IllegalStateException(_state.value.initError ?: "The video tools aren't ready yet. Check your connection and try again.")
        runGate.withLock { activeRuns.incrementAndGet() }
        try {
            return YtdlpHelper.serving(context, browserCookies) { socketPath ->
                addPlugins(context, request, socketPath)
                runYtdlpRegistered(request, processId, onLine)
            }
        } finally {
            activeRuns.decrementAndGet()
            bgScope.launch { maybeAutoUpdate(context.applicationContext) }
        }
    }

    /**
     * Adds the plugins that solve YouTube's scripts and read blocked pages in WebView. Without a [socketPath] they only
     * remember YouTube's solutions. They are always there, as other sites can show YouTube videos too.
     */
    private fun addPlugins(context: Context, request: YoutubeDLRequest, socketPath: String?) {
        try {
            val files = YtdlpFiles(context)
            val plugins = files.pluginDir()
            request.addOption("--plugin-dirs", plugins.absolutePath)
            val cache = files.cacheDir(_state.value.ytdlpVersion).absolutePath
            request.addOption("--extractor-args", "youtubejsc-getterwebview:cache=$cache;socket=${socketPath.orEmpty()}")
            // WebView doesn't use the user's proxy for yt-dlp's pages, and going around it would show their address.
            if (socketPath != null && proxyUrl() == null && BrowserDnsProxy.webViewUsesChosenDns()) {
                request.addOption("--extractor-args", "getterpages:socket=$socketPath")
            }
        } catch (e: IOException) {
            Log.w(TAG, "The yt-dlp plugins couldn't be installed", e)
        }
    }

    private suspend fun runYtdlpRegistered(
        request: YoutubeDLRequest,
        processId: String,
        onLine: ((String) -> Unit)?
    ): YoutubeDLResponse {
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

    fun applyNetworkOptions(request: YoutubeDLRequest) {
        request.addOption("--socket-timeout", 20)
        request.addOption("--retries", 10)
        request.addOption("--extractor-retries", 3)
        request.addOption("--no-warnings")
        // The user's own proxy wins. Otherwise, with encrypted DNS on, go through the browser's local
        // gateway so sites the network's DNS blocks still resolve, as they do in the browser.
        (proxyUrl() ?: BrowserDnsProxy.encryptedDnsProxyUrl())?.let { request.addOption("--proxy", it) }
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
