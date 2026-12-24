package com.getter.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import com.getter.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.security.MessageDigest
import java.util.Locale

data class AppUpdateRelease(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val apkSha256: String? = null,
    val changelog: String = "",
    val mandatory: Boolean = false,
    val releasePageUrl: String? = null
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val checkedAtMs: Long) : AppUpdateState
    data class Available(val release: AppUpdateRelease, val fromAutoCheck: Boolean = false) : AppUpdateState
    data class Downloading(
        val release: AppUpdateRelease,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateState {
        val progressFraction: Float
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
    }
    data class ReadyToInstall(val release: AppUpdateRelease, val apkFile: File) : AppUpdateState
    data class Error(val message: String, val lastRelease: AppUpdateRelease? = null) : AppUpdateState
}

object AppUpdateManager {

    private const val AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val MAX_REDIRECTS = 5
    private val updateMutex = Mutex()

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    fun isUpdateFeedConfigured(): Boolean = BuildConfig.UPDATE_MANIFEST_URL.isNotBlank()

    fun primaryDeviceAbi(): String = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "universal" }

    fun resetToIdle() {
        val cur = _state.value
        if (cur !is AppUpdateState.Downloading && cur !is AppUpdateState.Checking) {
            _state.value = AppUpdateState.Idle
        }
    }

    fun skipRelease(release: AppUpdateRelease) {
        if (release.versionCode > 0) {
            UserPreferencesManager.setSkippedUpdateVersionCode(release.versionCode)
        }
        _state.value = AppUpdateState.Idle
    }

    suspend fun checkForUpdates(context: Context, manual: Boolean) {
        updateMutex.withLock {
            val current = _state.value
            if (current is AppUpdateState.Checking || current is AppUpdateState.Downloading) return

            val manifestUrl = BuildConfig.UPDATE_MANIFEST_URL.trim()
            if (manifestUrl.isBlank()) {
                if (manual) {
                    _state.value = AppUpdateState.Error(
                        tr("Update feed URL is not configured for this build yet.")
                    )
                }
                return
            }

            if (!manual) {
                if (!UserPreferencesManager.autoCheckAppUpdates.value) return
                val elapsed = System.currentTimeMillis() - UserPreferencesManager.lastAppUpdateCheckAtMs.value
                if (elapsed in 0 until AUTO_CHECK_INTERVAL_MS) return
            }

            _state.value = AppUpdateState.Checking
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val payload = fetchJsonString(manifestUrl)
                    parseManifestJson(payload)
                }
            }

            result.fold(
                onSuccess = { release ->
                    val now = System.currentTimeMillis()
                    UserPreferencesManager.recordAppUpdateCheckedNow(now)

                    if (release == null || !isNewerRelease(release)) {
                        _state.value = AppUpdateState.UpToDate(now)
                        return
                    }

                    val skippedCode = UserPreferencesManager.skippedUpdateVersionCode.value
                    if (!manual && !release.mandatory && release.versionCode > 0 && release.versionCode == skippedCode) {
                        _state.value = AppUpdateState.UpToDate(now)
                        return
                    }

                    _state.value = AppUpdateState.Available(release = release, fromAutoCheck = !manual)
                },
                onFailure = { error ->
                    if (manual) {
                        _state.value = AppUpdateState.Error(
                            error.message?.ifBlank { tr("Unable to check for updates") } ?: tr("Unable to check for updates")
                        )
                    } else {
                        _state.value = AppUpdateState.Idle
                    }
                }
            )
        }
    }

    suspend fun downloadAndVerifyUpdate(context: Context, release: AppUpdateRelease) {
        updateMutex.withLock {
            if (_state.value is AppUpdateState.Downloading) return
            if (release.apkUrl.isBlank()) {
                _state.value = AppUpdateState.Error(tr("No APK download link provided for v{0}.", release.versionName), release)
                return
            }

            val safeVersion = release.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val updatesDir = File(context.cacheDir, "updates")
            val destFile = File(updatesDir, "Getter-v$safeVersion.apk")

            _state.value = AppUpdateState.Downloading(release, 0L, -1L)

            val result = withContext(Dispatchers.IO) {
                runCatching {
                    updatesDir.mkdirs()
                    updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
                    streamDownloadApk(release, destFile)
                    verifyDownloadedApk(context, release, destFile)
                    destFile
                }
            }

            result.fold(
                onSuccess = { verifiedApk ->
                    _state.value = AppUpdateState.ReadyToInstall(release, verifiedApk)
                },
                onFailure = { err ->
                    withContext(Dispatchers.IO) { runCatching { destFile.delete() } }
                    _state.value = AppUpdateState.Error(
                        message = err.message?.ifBlank { tr("Failed to download update APK") }
                            ?: tr("Failed to download update APK"),
                        lastRelease = release
                    )
                }
            )
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            Toast.makeText(context, tr("Downloaded update APK is missing"), Toast.LENGTH_SHORT).show()
            return false
        }

        if (!context.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(
                context,
                tr("Allow 'Install unknown apps' for Getter, then tap Install APK again"),
                Toast.LENGTH_LONG
            ).show()
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(settingsIntent) }
            return false
        }

        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            true
        }.getOrElse {
            Toast.makeText(context, tr("Unable to launch package installer"), Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun fetchJsonString(url: String): String {
        val conn = openFollowingRedirects(
            rawUrl = url,
            headers = mapOf(
                "Accept" to "application/json",
                "User-Agent" to "Getter/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})"
            )
        )
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Update server returned HTTP $code")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun streamDownloadApk(release: AppUpdateRelease, destFile: File) {
        val conn = openFollowingRedirects(
            rawUrl = release.apkUrl,
            headers = mapOf(
                "Accept" to "*/*",
                "User-Agent" to "Getter/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})"
            )
        )
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("APK download failed with HTTP $code")
            }
            val totalBytes = conn.contentLengthLong
            val digest = if (!release.apkSha256.isNullOrBlank()) {
                MessageDigest.getInstance("SHA-256")
            } else {
                null
            }
            val buffer = ByteArray(16 * 1024)
            var downloaded = 0L
            var lastEmitMs = 0L

            conn.inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest?.update(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 120L) {
                            lastEmitMs = now
                            _state.value = AppUpdateState.Downloading(release, downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }
            _state.value = AppUpdateState.Downloading(release, downloaded, totalBytes)

            if (totalBytes > 0L && downloaded != totalBytes) {
                throw IllegalStateException("APK download incomplete ($downloaded of $totalBytes bytes)")
            }

            val expectedSha = release.apkSha256?.trim()?.replace(":", "")?.lowercase(Locale.ROOT).orEmpty()
            if (expectedSha.isNotEmpty() && digest != null) {
                val actualSha = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
                if (actualSha != expectedSha) {
                    throw IllegalStateException("APK checksum verification failed")
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun verifyDownloadedApk(context: Context, release: AppUpdateRelease, apkFile: File) {
        if (!apkFile.exists() || apkFile.length() < 100_000L) {
            throw IllegalStateException("Downloaded file is not a valid APK package")
        }
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
        } ?: throw IllegalStateException("Downloaded APK appears corrupted or unreadable")

        if (!pkgInfo.packageName.equals(context.packageName, ignoreCase = false)) {
            throw IllegalStateException(
                "APK package mismatch (${pkgInfo.packageName} != ${context.packageName})"
            )
        }

        val installedCert = AppIntegrityGuard.getCurrentSigningSha256(context)
        if (!installedCert.isNullOrBlank()) {
            val archiveCerts = AppIntegrityGuard.readArchiveCertSha256List(context, apkFile.absolutePath)
            if (archiveCerts.isEmpty()) {
                throw IllegalStateException("Update APK is unsigned or its signature can't be read")
            }
            if (archiveCerts.none { it.equals(installedCert, ignoreCase = true) }) {
                throw IllegalStateException("Update APK signature does not match the official Getter certificate")
            }
        }

        if (release.versionCode > 0) {
            val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            if (archiveVersionCode < BuildConfig.VERSION_CODE.toLong()) {
                throw IllegalStateException("Downloaded APK version ($archiveVersionCode) is older than installed")
            }
        }
    }

    private fun openFollowingRedirects(rawUrl: String, headers: Map<String, String>): HttpURLConnection {
        var currentUrl = rawUrl
        var redirects = 0
        val recovery = NetworkConnectionFactory.ConnectRecovery()
        while (redirects < MAX_REDIRECTS) {
            val conn = NetworkConnectionFactory.openConnection(currentUrl).apply {
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 20_000
                requestMethod = "GET"
                setRequestProperty("Accept-Encoding", "identity")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val code = try {
                conn.connect()
                conn.responseCode
            } catch (t: Throwable) {
                runCatching { conn.disconnect() }
                if (recovery.canRetry(conn, currentUrl, t)) continue
                throw t
            }
            val isRedirect = code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            if (isRedirect) {
                val loc = conn.getHeaderField("Location").orEmpty()
                runCatching { conn.disconnect() }
                if (loc.isBlank()) {
                    throw IllegalStateException("Redirect location missing ($code)")
                }
                val resolvedUrl = java.net.URL(java.net.URL(currentUrl), loc).toString()
                if (currentUrl.startsWith("https://", ignoreCase = true) &&
                    resolvedUrl.startsWith("http://", ignoreCase = true)
                ) {
                    throw IllegalStateException("Blocked insecure HTTPS to HTTP redirect during update")
                }
                currentUrl = resolvedUrl
                redirects++
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects while contacting update server")
    }

    private fun parseManifestJson(rawJson: String): AppUpdateRelease? {
        val json = JSONObject(rawJson.trim())
        if (json.has("versionCode") || json.has("apkUrl")) {
            val versionName = json.optString("versionName", "").trim().ifBlank { "0.0.0" }
            val versionCode = json.optInt("versionCode", 0)
            val apk = chooseManifestApk(json, Build.SUPPORTED_ABIS.toList()) ?: return null
            return AppUpdateRelease(
                versionCode = versionCode,
                versionName = versionName.removePrefix("v").removePrefix("V"),
                apkUrl = apk.url,
                apkSha256 = apk.sha256,
                changelog = json.optString("changelog", "").trim(),
                mandatory = json.optBoolean("mandatory", false),
                releasePageUrl = json.optString("releasePageUrl", "").trim().takeIf { it.isNotEmpty() }
            )
        }

        if (json.has("tag_name") && json.has("assets")) {
            val tagName = json.optString("tag_name", "").trim().removePrefix("v").removePrefix("V")
            val body = json.optString("body", "").trim()
            val htmlUrl = json.optString("html_url", "").trim().takeIf { it.isNotEmpty() }
            val assets = json.optJSONArray("assets") ?: return null
            val apkCandidates = buildList {
                for (i in 0 until assets.length()) {
                    val item = assets.optJSONObject(i) ?: continue
                    val name = item.optString("name", "")
                    val dlUrl = item.optString("browser_download_url", "")
                    if (name.endsWith(".apk", ignoreCase = true) && dlUrl.isNotBlank()) {
                        add(name to dlUrl)
                    }
                }
            }
            if (apkCandidates.isEmpty()) return null
            val abis = Build.SUPPORTED_ABIS.toList()
            val chosenUrl = abis.firstNotNullOfOrNull { abi ->
                // Match the ABI as a whole word so an x86 device never picks the x86_64 APK.
                val abiToken = Regex("(^|[-_.])${Regex.escape(abi)}([-_.]|$)", RegexOption.IGNORE_CASE)
                apkCandidates.firstOrNull { (name, _) -> abiToken.containsMatchIn(name) }?.second
            } ?: apkCandidates.firstOrNull { (name, _) ->
                name.contains("universal", ignoreCase = true) ||
                    !name.contains("arm", ignoreCase = true) && !name.contains("x86", ignoreCase = true)
            }?.second ?: apkCandidates.first().second

            return AppUpdateRelease(
                versionCode = 0,
                versionName = tagName,
                apkUrl = chosenUrl,
                apkSha256 = null,
                changelog = body,
                mandatory = false,
                releasePageUrl = htmlUrl
            )
        }

        return null
    }

    internal data class ManifestApk(val url: String, val sha256: String?, val abi: String?)

    /**
     * Picks the APK for a device from an update manifest. The optional "apks" object maps
     * an ABI to {"url", "sha256"}; the first of [deviceAbis] (most preferred first) found
     * there wins. Without a match the universal "apkUrl" is used.
     */
    internal fun chooseManifestApk(json: JSONObject, deviceAbis: List<String>): ManifestApk? {
        val perAbi = json.optJSONObject("apks")
        if (perAbi != null) {
            for (abi in deviceAbis) {
                val entry = perAbi.optJSONObject(abi) ?: continue
                val url = entry.optString("url", "").trim()
                if (!url.startsWith("https://", ignoreCase = true)) continue
                val sha = entry.optString("sha256", "").trim().takeIf { it.isNotEmpty() }
                return ManifestApk(url, sha, abi)
            }
        }
        val universalUrl = json.optString("apkUrl", "").trim()
        if (!universalUrl.startsWith("https://", ignoreCase = true)) return null
        val universalSha = json.optString("apkSha256", "").trim().takeIf { it.isNotEmpty() }
        return ManifestApk(universalUrl, universalSha, null)
    }

    private fun isNewerRelease(remote: AppUpdateRelease): Boolean {
        if (remote.versionCode > 0) {
            return remote.versionCode > BuildConfig.VERSION_CODE
        }
        val installedBase = BuildConfig.VERSION_NAME.substringBefore("-")
        return compareSemVer(remote.versionName, installedBase) > 0
    }

    private fun compareSemVer(a: String, b: String): Int {
        val partsA = a.removePrefix("v").removePrefix("V").split(Regex("[^0-9]+")).filter { it.isNotEmpty() }
        val partsB = b.removePrefix("v").removePrefix("V").split(Regex("[^0-9]+")).filter { it.isNotEmpty() }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val numA = partsA.getOrNull(i)?.toIntOrNull() ?: 0
            val numB = partsB.getOrNull(i)?.toIntOrNull() ?: 0
            if (numA != numB) return numA.compareTo(numB)
        }
        return 0
    }
}
