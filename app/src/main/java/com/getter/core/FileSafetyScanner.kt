package com.getter.core

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.zip.ZipFile

enum class SafetyVerdict(private val displayNameSource: String) {
    SCANNING("Scanning…"),
    SAFE("Safe"),
    CAUTION("Caution"),
    DANGEROUS("Harmful");

    val displayName: String get() = tr(displayNameSource)

    companion object {
        fun fromName(raw: String?): SafetyVerdict {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SAFE
        }
    }
}

enum class FindingSeverity(private val labelSource: String) {
    INFO("Info"),
    WARNING("Caution"),
    HIGH("High Risk");

    val label: String get() = tr(labelSource)

    companion object {
        fun fromName(raw: String?): FindingSeverity {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: INFO
        }
    }
}

data class SafetyFinding(
    val severity: FindingSeverity,
    val title: String,
    val detail: String,
    val fileName: String? = null
)

data class FileScanReport(
    val key: String,
    val targetName: String,
    val verdict: SafetyVerdict,
    val summary: String,
    val findings: List<SafetyFinding> = emptyList(),
    val scannedFilesCount: Int = 1,
    val flaggedFilesCount: Int = 0,
    val scanDurationMs: Long = 0L,
    val scannedAtMs: Long = System.currentTimeMillis()
)

object FileSafetyScanner {
    private const val TAG = "FileSafetyScanner"
    private const val PREFS_NAME = "getter_safety_scanner_v1"
    private const val KEY_REPORTS_JSON = "cached_scan_reports_v1"
    private const val MAX_CACHED_REPORTS = 200
    private const val HEAD_READ_BYTES = 65_536
    private const val TAIL_READ_BYTES = 16_384
    private const val MAX_ZIP_ENTRIES_INSPECTED = 25_000
    private const val MAX_PDF_SCAN_BYTES = 2 * 1024 * 1024
    private const val MAX_TORRENT_FILES_INSPECTED = 300
    private const val MAX_FINDINGS_PER_REPORT = 25
    private val PDF_JS_REGEX = Regex("""/JS(?:\s|[\(<]|$)""")
    private val PDF_AA_REGEX = Regex("""/AA(?:\s|<<|\[|$)""")

    private val HIGH_RISK_EXEC_EXTENSIONS = setOf(
        "exe", "msi", "scr", "bat", "cmd", "vbs", "vbe", "ps1", "hta", "pif",
        "com", "lnk", "wsf", "jse", "msp", "mst", "reg", "cpl", "dll", "sys",
        "dex", "elf", "jar", "sh", "bash", "csh", "run", "appimage", "deb", "rpm"
    )

    private val ARCHIVE_HIDDEN_RISK_EXTENSIONS = setOf(
        "exe", "msi", "scr", "bat", "cmd", "vbs", "vbe", "ps1", "hta", "pif",
        "com", "lnk", "wsf", "jse", "apk", "dex", "sh", "jar"
    )

    private val HARMLESS_MEDIA_OR_DOC_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "flv", "wmv", "ts", "m2ts",
        "mp3", "m4a", "flac", "wav", "ogg", "opus", "aac", "wma",
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "svg",
        "pdf", "txt", "srt", "ass", "vtt", "csv", "json", "xml",
        "doc", "docx", "xls", "xlsx", "ppt", "pptx", "epub"
    )

    private val SCRIPT_OR_TEXT_EXTENSIONS = setOf(
        "sh", "bash", "bat", "cmd", "ps1", "vbs", "vbe", "js", "jse", "wsf",
        "hta", "py", "pl", "rb", "php", "html", "htm", "svg", "txt", "reg", "inf"
    )

    private val ZIP_LIKE_EXTENSIONS = setOf(
        "zip", "jar", "docx", "xlsx", "pptx", "docm", "xlsm", "pptm", "odt", "ods", "epub"
    )

    private val OFFICE_ARCHIVE_EXTENSIONS = setOf(
        "docx", "xlsx", "pptx", "docm", "xlsm", "pptm"
    )

    private val APK_HIGH_RISK_PERMISSIONS = mapOf(
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to "Accessibility control (can read screen & automate taps)",
        "android.permission.BIND_DEVICE_ADMIN" to "Device Administrator control (hard to uninstall)",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "Can install other APK apps silently or via prompts",
        "android.permission.SYSTEM_ALERT_WINDOW" to "Can draw overlays over other apps (phishing risk)",
        "android.permission.READ_SMS" to "Can read SMS / OTP messages",
        "android.permission.RECEIVE_SMS" to "Can intercept incoming SMS / OTP messages",
        "android.permission.SEND_SMS" to "Can send SMS messages (premium SMS risk)",
        "android.permission.READ_CALL_LOG" to "Can read call history",
        "android.permission.PROCESS_OUTGOING_CALLS" to "Can monitor or redirect outgoing calls",
        "android.permission.WRITE_SETTINGS" to "Can modify system settings",
        "android.permission.PACKAGE_USAGE_STATS" to "Can track which apps you open"
    )

    private val SUSPICIOUS_SCRIPT_PATTERNS: List<Pair<Regex, String>> by lazy {
        val raw = listOf(
            Pair("cG93ZXJzaGVsbChcLmV4ZSk/XHMrW15cbl17MCwxMjB9KC1lbmN8LWVuY29kZWRjb21tYW5kfC1lXHMrW0EtWmEtejAtOSsvPV17MjAsfSk=", "Encoded script execution command"),
            Pair("KGludm9rZS1leHByZXNzaW9ufFxiaWV4XGIpXHMqXCg/W15cbl17MCwxMjB9KGRvd25sb2Fkc3RyaW5nfHdlYmNsaWVudHxodHRwKQ==", "Remote script execution payload"),
            Pair("KGN1cmx8d2dldClccytbXlxufF17NCwyMDB9XHxccyooc2h8YmFzaHx6c2h8cHl0aG9uKQ==", "Pipes remote script directly into shell interpreter"),
            Pair("Y2VydHV0aWwoXC5leGUpP1xzK1teXG5dezAsMTAwfSgtdXJsY2FjaGV8LWRlY29kZSk=", "Encoded payload downloader pattern"),
            Pair("bXNodGEoXC5leGUpP1xzK2h0dHBzPzovLw==", "Remote HTML Application loader"),
            Pair("d3NjcmlwdFwuc2hlbGx8c2hlbGxcLmFwcGxpY2F0aW9ufGFjdGl2ZXhvYmplY3RccypcKFxzKlsiJ113c2NyaXB0", "Windows Script Host shell execution object"),
            Pair("cm1ccystcmZccysoLyhcc3wkKXwvXCp8fi8/KFxzfCQpfFwkSE9NRSk=", "Destructive recursive filesystem deletion command"),
            Pair("ZXZhbFxzKlwoXHMqKGF0b2J8dW5lc2NhcGV8ZGVjb2RldXJpY29tcG9uZW50KVxzKlwo", "Obfuscated dynamic script evaluation")
        )
        raw.map {
            val decoded = String(android.util.Base64.decode(it.first, android.util.Base64.DEFAULT), Charsets.UTF_8)
            Regex(decoded, RegexOption.IGNORE_CASE) to it.second
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanSemaphore = Semaphore(2)
    private val persistenceMutex = Mutex()
    private val initialLoadComplete = CompletableDeferred<Unit>()
    private val persistenceDispatcher = Dispatchers.IO.limitedParallelism(1)

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var initialized = false

    private val _scanReports = MutableStateFlow<Map<String, FileScanReport>>(emptyMap())
    val scanReports: StateFlow<Map<String, FileScanReport>> = _scanReports.asStateFlow()

    fun downloadKey(taskId: String): String = "dl:$taskId"

    fun torrentKey(infoHash: String): String = "torrent:${infoHash.trim().lowercase(Locale.ROOT)}"

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            initialized = true
        }
        scope.launch(persistenceDispatcher) {
            persistenceMutex.withLock {
                try {
                    loadPersistedReports()
                } finally {
                    initialLoadComplete.complete(Unit)
                }
            }
        }
    }

    fun getReport(key: String): FileScanReport? = _scanReports.value[key]

    fun removeReport(key: String) {
        _scanReports.update { it - key }
        persistReportsAsync()
    }

    fun clearAllReports() {
        _scanReports.value = emptyMap()
        scope.launch(persistenceDispatcher) {
            initialLoadComplete.await()
            persistenceMutex.withLock {
                prefs?.edit()?.remove(KEY_REPORTS_JSON)?.apply()
            }
        }
    }

    fun scanDownloadAsync(
        context: Context,
        taskId: String,
        file: File,
        displayTitle: String? = null,
        mimeType: String? = null
    ) {
        init(context)
        val key = downloadKey(taskId)
        val name = displayTitle?.takeIf { it.isNotBlank() } ?: file.name
        publishScanningState(key, name)
        scope.launch {
            scanSemaphore.withPermit {
                val report = scanSingleFileInternal(
                    context = context.applicationContext,
                    key = key,
                    file = file,
                    displayName = name,
                    mimeType = mimeType
                )
                publishReport(report)
            }
        }
    }

    /**
     * Re-scans a finished download wherever it lives. Files copied into Downloads through Android's media
     * library ("content://…") can't be opened as plain files, so a temporary copy in the app cache is
     * scanned and then deleted.
     */
    fun scanDownloadSourceAsync(
        context: Context,
        taskId: String,
        path: String,
        displayTitle: String,
        mimeType: String? = null
    ) {
        if (!path.startsWith("content://", ignoreCase = true)) {
            scanDownloadAsync(context, taskId, File(path), displayTitle, mimeType)
            return
        }
        init(context)
        val app = context.applicationContext
        val key = downloadKey(taskId)
        val name = displayTitle.ifBlank { "download" }
        publishScanningState(key, name)
        scope.launch {
            scanSemaphore.withPermit {
                val startNs = System.nanoTime()
                val workDir = File(app.cacheDir, "rescan/" + taskId.replace(Regex("[^A-Za-z0-9_-]"), "_"))
                val report = try {
                    val uri = android.net.Uri.parse(path)
                    val size = runCatching {
                        app.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
                    }.getOrNull() ?: -1L
                    val spare = app.cacheDir.usableSpace - 64L * 1024 * 1024
                    if (size > 0L && size > spare) {
                        FileScanReport(
                            key = key,
                            targetName = name,
                            verdict = SafetyVerdict.CAUTION,
                            summary = "Not enough free space to re-scan this file.",
                            scannedFilesCount = 0,
                            scanDurationMs = elapsedMs(startNs)
                        )
                    } else {
                        workDir.deleteRecursively()
                        workDir.mkdirs()
                        val safeName = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim('.').ifBlank { "download" }
                        val copy = File(workDir, safeName)
                        val copied = runCatching {
                            app.contentResolver.openInputStream(uri)?.use { input ->
                                copy.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                            } != null
                        }.getOrDefault(false)
                        // A failed copy leaves no file, which the scan reports as "File unavailable".
                        if (!copied) copy.delete()
                        scanSingleFileInternal(app, key, copy, name, mimeType)
                    }
                } finally {
                    workDir.deleteRecursively()
                }
                publishReport(report)
            }
        }
    }

    fun scanTorrentAsync(
        context: Context,
        infoHash: String,
        savePath: String,
        torrentName: String,
        explicitFilePaths: List<String> = emptyList()
    ) {
        init(context)
        val key = torrentKey(infoHash)
        publishScanningState(key, torrentName)
        scope.launch {
            scanSemaphore.withPermit {
                val report = scanTorrentFilesInternal(
                    context = context.applicationContext,
                    key = key,
                    savePath = savePath,
                    torrentName = torrentName,
                    explicitFilePaths = explicitFilePaths
                )
                publishReport(report)
            }
        }
    }

    suspend fun scanFileNow(
        context: Context,
        key: String,
        file: File,
        displayName: String? = null,
        mimeType: String? = null
    ): FileScanReport = withContext(Dispatchers.IO) {
        init(context)
        val name = displayName?.takeIf { it.isNotBlank() } ?: file.name
        publishScanningState(key, name)
        scanSemaphore.withPermit {
            val report = scanSingleFileInternal(
                context = context.applicationContext,
                key = key,
                file = file,
                displayName = name,
                mimeType = mimeType
            )
            publishReport(report)
            report
        }
    }

    private fun publishScanningState(key: String, targetName: String) {
        _scanReports.update { current ->
            current + (
                key to FileScanReport(
                    key = key,
                    targetName = targetName,
                    verdict = SafetyVerdict.SCANNING,
                    summary = "Scanning file offline…",
                    findings = emptyList(),
                    scannedFilesCount = 0,
                    flaggedFilesCount = 0,
                    scanDurationMs = 0L,
                    scannedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    private fun publishReport(report: FileScanReport) {
        _scanReports.update { current ->
            val updated = current + (report.key to report)
            if (updated.size > MAX_CACHED_REPORTS) {
                updated.entries
                    .sortedByDescending { it.value.scannedAtMs }
                    .take(MAX_CACHED_REPORTS)
                    .associate { it.key to it.value }
            } else {
                updated
            }
        }
        persistReportsAsync()
    }

    private fun scanSingleFileInternal(
        context: Context,
        key: String,
        file: File,
        displayName: String,
        mimeType: String?
    ): FileScanReport {
        val startNs = System.nanoTime()
        val findings = mutableListOf<SafetyFinding>()

        try {
            if (!file.exists() || !file.isFile) {
                return FileScanReport(
                    key = key,
                    targetName = displayName,
                    verdict = SafetyVerdict.CAUTION,
                    summary = "File not found on disk to scan.",
                    findings = listOf(
                        SafetyFinding(
                            severity = FindingSeverity.WARNING,
                            title = "File unavailable",
                            detail = "The file could not be read at ${file.name}. It may have been moved or deleted.",
                            fileName = displayName
                        )
                    ),
                    scannedFilesCount = 0,
                    flaggedFilesCount = 1,
                    scanDurationMs = elapsedMs(startNs)
                )
            }

            inspectFile(
                context = context,
                file = file,
                logicalName = displayName,
                mimeType = mimeType,
                outFindings = findings
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Scan error for $displayName: ${t.message}")
            findings.add(
                SafetyFinding(
                    severity = FindingSeverity.INFO,
                    title = "Partial scan completed",
                    detail = "Could not inspect all file structures (${t.message ?: "I/O limit"}).",
                    fileName = displayName
                )
            )
        }

        val cappedFindings = findings.take(MAX_FINDINGS_PER_REPORT)
        val verdict = computeVerdict(cappedFindings)
        val flagged = if (verdict == SafetyVerdict.SAFE) 0 else 1
        val summary = buildSummary(verdict, cappedFindings, scannedFiles = 1, flaggedFiles = flagged)

        return FileScanReport(
            key = key,
            targetName = displayName,
            verdict = verdict,
            summary = summary,
            findings = cappedFindings,
            scannedFilesCount = 1,
            flaggedFilesCount = flagged,
            scanDurationMs = elapsedMs(startNs),
            scannedAtMs = System.currentTimeMillis()
        )
    }

    private fun scanTorrentFilesInternal(
        context: Context,
        key: String,
        savePath: String,
        torrentName: String,
        explicitFilePaths: List<String>
    ): FileScanReport {
        val startNs = System.nanoTime()
        val allFindings = mutableListOf<SafetyFinding>()
        var scannedCount = 0
        var flaggedFilesCount = 0

        try {
            val candidateFiles = collectTorrentFiles(savePath, torrentName, explicitFilePaths)
            if (candidateFiles.isEmpty()) {
                return FileScanReport(
                    key = key,
                    targetName = torrentName,
                    verdict = SafetyVerdict.CAUTION,
                    summary = "No downloaded torrent files found on disk yet.",
                    findings = listOf(
                        SafetyFinding(
                            severity = FindingSeverity.INFO,
                            title = "No files on disk",
                            detail = "Wait until torrent files finish writing to storage, then tap Re-scan."
                        )
                    ),
                    scannedFilesCount = 0,
                    flaggedFilesCount = 0,
                    scanDurationMs = elapsedMs(startNs)
                )
            }

            val prioritized = candidateFiles
                .sortedByDescending { fileRiskPriority(it) }
                .take(MAX_TORRENT_FILES_INSPECTED)

            for (file in prioritized) {
                val fileFindings = mutableListOf<SafetyFinding>()
                runCatching {
                    inspectFile(
                        context = context,
                        file = file,
                        logicalName = file.name,
                        mimeType = null,
                        outFindings = fileFindings
                    )
                }
                scannedCount++
                val fileVerdict = computeVerdict(fileFindings)
                if (fileVerdict == SafetyVerdict.CAUTION || fileVerdict == SafetyVerdict.DANGEROUS) {
                    flaggedFilesCount++
                }
                if (allFindings.size < MAX_FINDINGS_PER_REPORT) {
                    val remaining = MAX_FINDINGS_PER_REPORT - allFindings.size
                    allFindings.addAll(fileFindings.take(remaining))
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Torrent scan error for $torrentName: ${t.message}")
        }

        val sortedFindings = allFindings
            .sortedByDescending { it.severity.ordinal }
            .take(MAX_FINDINGS_PER_REPORT)
        val verdict = computeVerdict(sortedFindings)
        val summary = buildSummary(verdict, sortedFindings, scannedFiles = scannedCount, flaggedFiles = flaggedFilesCount)

        return FileScanReport(
            key = key,
            targetName = torrentName,
            verdict = verdict,
            summary = summary,
            findings = sortedFindings,
            scannedFilesCount = scannedCount,
            flaggedFilesCount = flaggedFilesCount,
            scanDurationMs = elapsedMs(startNs),
            scannedAtMs = System.currentTimeMillis()
        )
    }

    private fun collectTorrentFiles(
        savePath: String,
        torrentName: String,
        explicitFilePaths: List<String>
    ): List<File> {
        val result = LinkedHashMap<String, File>()
        for (raw in explicitFilePaths) {
            val f = File(raw)
            if (f.exists() && f.isFile && !f.name.endsWith(".parts", ignoreCase = true)) {
                result[f.absolutePath] = f
            }
        }
        if (result.isNotEmpty()) return result.values.toList()

        val root = File(savePath)
        val namedTarget = File(root, torrentName)
        val scanRoot = when {
            namedTarget.exists() -> namedTarget
            root.exists() -> root
            else -> return emptyList()
        }

        if (scanRoot.isFile) {
            return listOf(scanRoot)
        }

        scanRoot.walkTopDown()
            .maxDepth(6)
            .filter { it.isFile && !it.name.endsWith(".parts", ignoreCase = true) }
            .take(MAX_TORRENT_FILES_INSPECTED * 2)
            .forEach { f -> result[f.absolutePath] = f }

        return result.values.toList()
    }

    private fun fileRiskPriority(file: File): Int {
        val ext = file.extension.lowercase(Locale.ROOT)
        return when {
            ext == "apk" -> 100
            ext in HIGH_RISK_EXEC_EXTENSIONS -> 95
            ext in SCRIPT_OR_TEXT_EXTENSIONS -> 80
            ext in ZIP_LIKE_EXTENSIONS -> 70
            ext == "pdf" -> 60
            else -> 10
        }
    }

    private fun inspectFile(
        context: Context,
        file: File,
        logicalName: String,
        mimeType: String?,
        outFindings: MutableList<SafetyFinding>
    ) {
        val fileName = logicalName.ifBlank { file.name }
        val lowerName = fileName.lowercase(Locale.ROOT)
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val fileLength = file.length()

        if (containsBidiOverride(fileName)) {
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.HIGH,
                    title = "Spoofed filename (Unicode RTLO)",
                    detail = "Filename contains hidden bidirectional control characters commonly used to disguise executables as media or documents.",
                    fileName = fileName
                )
            )
        }

        val doubleExtIssue = detectDeceptiveDoubleExtension(lowerName)
        if (doubleExtIssue != null) {
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.HIGH,
                    title = "Deceptive double extension",
                    detail = doubleExtIssue,
                    fileName = fileName
                )
            )
        }

        val (headBytes, tailBytes) = readHeadAndTailBytes(file, fileLength)
        if (headBytes.isEmpty()) return
        val headAscii = String(headBytes, Charsets.ISO_8859_1)

        val detectedMagic = detectMagicType(headBytes)
        if (detectedMagic != null) {
            val isDisguisedExec = ext in HARMLESS_MEDIA_OR_DOC_EXTENSIONS &&
                (detectedMagic == MagicKind.PE_EXECUTABLE ||
                    detectedMagic == MagicKind.ELF_BINARY ||
                    detectedMagic == MagicKind.DALVIK_DEX ||
                    detectedMagic == MagicKind.SHEBANG_SCRIPT)

            if (isDisguisedExec) {
                outFindings.add(
                    SafetyFinding(
                        severity = FindingSeverity.HIGH,
                        title = "Disguised executable (${detectedMagic.label})",
                        detail = "File claims to be '.$ext', but its binary header is actually ${detectedMagic.label}.",
                        fileName = fileName
                    )
                )
            }
        }

        if (ext in HIGH_RISK_EXEC_EXTENSIONS && doubleExtIssue == null) {
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.WARNING,
                    title = "Executable / script file (.$ext)",
                    detail = "Executable programs and scripts can run code on your device or PC. Only run if you trust the source.",
                    fileName = fileName
                )
            )
        }

        val isZipHeader = detectedMagic == MagicKind.ZIP_ARCHIVE
        val isApkByExt = ext == "apk" || mimeType?.contains("android.package-archive", ignoreCase = true) == true
        if (isZipHeader || isApkByExt || ext in ZIP_LIKE_EXTENSIONS) {
            val looksLikeApk = inspectZipAndDetectApk(
                file = file,
                fileName = fileName,
                ext = ext,
                isApkByExt = isApkByExt,
                outFindings = outFindings
            )
            if (looksLikeApk) {
                if (!isApkByExt && ext in HARMLESS_MEDIA_OR_DOC_EXTENSIONS) {
                    outFindings.add(
                        SafetyFinding(
                            severity = FindingSeverity.HIGH,
                            title = "Disguised Android APK",
                            detail = "File is named '.$ext' but contains an AndroidManifest.xml app package.",
                            fileName = fileName
                        )
                    )
                }
                inspectApkPermissionsNative(context, file, fileName, outFindings)
            }
        }

        if (ext == "pdf" || detectedMagic == MagicKind.PDF_DOCUMENT) {
            val tailAscii = if (tailBytes.isNotEmpty()) String(tailBytes, Charsets.ISO_8859_1) else ""
            inspectPdfHeuristics(file, headAscii, tailAscii, fileName, outFindings)
        }

        if (ext in SCRIPT_OR_TEXT_EXTENSIONS || detectedMagic == MagicKind.SHEBANG_SCRIPT) {
            inspectScriptHeuristics(headAscii, fileName, outFindings)
        }
    }

    private fun inspectZipAndDetectApk(
        file: File,
        fileName: String,
        ext: String,
        isApkByExt: Boolean,
        outFindings: MutableList<SafetyFinding>
    ): Boolean {
        var hasAndroidManifest = false
        var hasClassesDex = false
        var zipSlipDetected = false
        var zipBombDetected = false
        var hasOfficeMacros = false
        var hiddenExecCount = 0
        var firstHiddenExec: String? = null
        var hiddenDoubleExtExec: String? = null
        var totalUncompressed = 0L
        var totalCompressed = 0L

        runCatching {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                var inspected = 0
                while (entries.hasMoreElements() && inspected < MAX_ZIP_ENTRIES_INSPECTED) {
                    val entry = entries.nextElement()
                    inspected++
                    val entryName = entry.name ?: continue
                    val lowerEntry = entryName.lowercase(Locale.ROOT)

                    if (lowerEntry == "androidmanifest.xml") hasAndroidManifest = true
                    if (lowerEntry == "classes.dex") hasClassesDex = true

                    if (!zipSlipDetected && (entryName.startsWith("/") || entryName.startsWith("\\") ||
                            entryName.split('/', '\\').any { it == ".." })
                    ) {
                        zipSlipDetected = true
                    }

                    val uncomp = entry.size
                    val comp = entry.compressedSize
                    if (uncomp > 0L) totalUncompressed += uncomp
                    if (comp > 0L) totalCompressed += comp
                    if (!zipBombDetected && uncomp > 100L * 1024L * 1024L && comp > 0L && (uncomp / comp) >= 100L) {
                        zipBombDetected = true
                    }

                    if (ext in OFFICE_ARCHIVE_EXTENSIONS && lowerEntry.endsWith("vbaproject.bin")) {
                        hasOfficeMacros = true
                    }

                    if (!isApkByExt && !hasAndroidManifest && !entry.isDirectory) {
                        val baseEntry = lowerEntry.substringAfterLast('/')
                        val entryExt = baseEntry.substringAfterLast('.', "")
                        if (entryExt in ARCHIVE_HIDDEN_RISK_EXTENSIONS) {
                            hiddenExecCount++
                            if (firstHiddenExec == null) firstHiddenExec = baseEntry
                            if (hiddenDoubleExtExec == null && detectDeceptiveDoubleExtension(baseEntry) != null) {
                                hiddenDoubleExtExec = baseEntry
                            }
                        }
                    }
                }
            }
        }

        if (!zipBombDetected && totalUncompressed > 2L * 1024L * 1024L * 1024L &&
            totalCompressed in 1L..(15L * 1024L * 1024L)
        ) {
            zipBombDetected = true
        }

        if (zipSlipDetected) {
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.HIGH,
                    title = "Zip Slip path traversal detected",
                    detail = "Archive contains '../' or absolute paths that could overwrite files outside the extract folder.",
                    fileName = fileName
                )
            )
        }
        if (zipBombDetected) {
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.HIGH,
                    title = "Potential Zip Bomb detected",
                    detail = "Archive has an extreme compression ratio that expands to a massive size and can crash or fill device storage.",
                    fileName = fileName
                )
            )
        }
        if (hasOfficeMacros) {
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.WARNING,
                    title = "Office document contains VBA macros",
                    detail = "Contains vbaProject.bin macro code. Only enable macros if you trust the sender.",
                    fileName = fileName
                )
            )
        }
        if (hiddenDoubleExtExec != null) {
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.HIGH,
                    title = "Spoofed executable inside archive",
                    detail = "Archive hides '$hiddenDoubleExtExec' using a deceptive double extension.",
                    fileName = fileName
                )
            )
        } else if (hiddenExecCount > 0 && !hasAndroidManifest) {
            val label = if (hiddenExecCount == 1) {
                "Contains executable/script '$firstHiddenExec'."
            } else {
                "Contains $hiddenExecCount executable/script files (e.g. '$firstHiddenExec')."
            }
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.WARNING,
                    title = "Executable files inside archive",
                    detail = "$label Review carefully before extracting or running.",
                    fileName = fileName
                )
            )
        }

        return hasAndroidManifest || (isApkByExt && hasClassesDex)
    }

    @Suppress("DEPRECATION")
    private fun inspectApkPermissionsNative(
        context: Context,
        file: File,
        fileName: String,
        outFindings: MutableList<SafetyFinding>
    ) {
        val pm = context.packageManager ?: return
        // Accessibility services and device admins are declared as components guarded by a
        // BIND_* permission, not as <uses-permission>, so components have to be read too.
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS
        val pkgInfo: PackageInfo? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                pm.getPackageArchiveInfo(file.absolutePath, flags)
            }
        }.getOrNull()

        if (pkgInfo == null) {
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.WARNING,
                    title = "Unreadable or corrupted APK package",
                    detail = "Android PackageManager could not parse this APK's manifest. It may be corrupted or tampered with.",
                    fileName = fileName
                )
            )
            return
        }

        val declaredAccessibility = pkgInfo.services.orEmpty()
            .any { it.permission == "android.permission.BIND_ACCESSIBILITY_SERVICE" }
        val declaredDeviceAdmin = pkgInfo.receivers.orEmpty()
            .any { it.permission == "android.permission.BIND_DEVICE_ADMIN" }
        val requested = buildSet {
            pkgInfo.requestedPermissions?.let { addAll(it) }
            if (declaredAccessibility) add("android.permission.BIND_ACCESSIBILITY_SERVICE")
            if (declaredDeviceAdmin) add("android.permission.BIND_DEVICE_ADMIN")
        }
        val matchedRisky = requested.mapNotNull { perm ->
            APK_HIGH_RISK_PERMISSIONS[perm]?.let { desc -> perm to desc }
        }

        val hasAccessibility = "android.permission.BIND_ACCESSIBILITY_SERVICE" in requested
        val hasDeviceAdmin = "android.permission.BIND_DEVICE_ADMIN" in requested
        val hasSms = "android.permission.READ_SMS" in requested ||
            "android.permission.RECEIVE_SMS" in requested ||
            "android.permission.SEND_SMS" in requested
        val hasOverlay = "android.permission.SYSTEM_ALERT_WINDOW" in requested
        val hasInstallPackages = "android.permission.REQUEST_INSTALL_PACKAGES" in requested

        if ((hasAccessibility && (hasOverlay || hasSms || hasInstallPackages)) ||
            (hasDeviceAdmin && (hasSms || hasInstallPackages)) ||
            (hasSms && hasOverlay && hasInstallPackages)
        ) {
            val names = matchedRisky.joinToString(", ") { it.first.substringAfterLast('.') }
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.HIGH,
                    title = "High-risk APK permission combination",
                    detail = "Requests dangerous malware-associated permissions together: $names.",
                    fileName = fileName
                )
            )
        } else if (matchedRisky.isNotEmpty()) {
            val preview = matchedRisky.take(4).joinToString("; ") { (p, desc) ->
                "${p.substringAfterLast('.')}: $desc"
            }
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.WARNING,
                    title = "APK requests ${matchedRisky.size} sensitive permission(s)",
                    detail = preview,
                    fileName = fileName
                )
            )
        }
    }

    private fun inspectPdfHeuristics(
        file: File,
        headAscii: String,
        tailAscii: String,
        fileName: String,
        outFindings: MutableList<SafetyFinding>
    ) {
        var hasLaunch = false
        var hasJs = false
        var hasOpenAction = false
        var hasEmbeddedFile = false

        fun scanSlice(slice: String) {
            if (!hasLaunch && slice.contains("/Launch", ignoreCase = false)) hasLaunch = true
            if (!hasJs && (slice.contains("/JavaScript", ignoreCase = false) || PDF_JS_REGEX.containsMatchIn(slice))) {
                hasJs = true
            }
            if (!hasOpenAction && (slice.contains("/OpenAction", ignoreCase = false) || PDF_AA_REGEX.containsMatchIn(slice))) {
                hasOpenAction = true
            }
            if (!hasEmbeddedFile && slice.contains("/EmbeddedFile", ignoreCase = false)) hasEmbeddedFile = true
        }

        scanSlice(headAscii)
        scanSlice(tailAscii)

        val fileLen = file.length()
        if (fileLen > (HEAD_READ_BYTES + TAIL_READ_BYTES) && (!hasLaunch || !hasJs || !hasOpenAction || !hasEmbeddedFile)) {
            runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val chunkSize = 128 * 1024
                    val overlap = 32
                    val buf = ByteArray(chunkSize)
                    var offset = HEAD_READ_BYTES.toLong()
                    val endLimit = minOf(fileLen - TAIL_READ_BYTES, MAX_PDF_SCAN_BYTES.toLong())
                    while (offset < endLimit && (!hasLaunch || !(hasJs && hasOpenAction))) {
                        raf.seek(maxOf(0L, offset - overlap))
                        val read = raf.read(buf)
                        if (read <= 0) break
                        scanSlice(String(buf, 0, read, Charsets.ISO_8859_1))
                        offset += chunkSize
                    }
                }
            }
        }

        if (hasLaunch) {
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.HIGH,
                    title = "PDF contains /Launch command",
                    detail = "PDF includes a /Launch action that can attempt to execute external programs.",
                    fileName = fileName
                )
            )
        } else if (hasJs && hasOpenAction) {
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.HIGH,
                    title = "PDF auto-runs embedded JavaScript",
                    detail = "PDF combines /OpenAction with embedded /JavaScript, a common PDF exploit vector.",
                    fileName = fileName
                )
            )
        } else if (hasJs || hasEmbeddedFile) {
            val what = if (hasJs) "embedded JavaScript" else "embedded files"
            outFindings.add(
                SafetyFinding(
                    severity = FindingSeverity.WARNING,
                    title = "PDF contains $what",
                    detail = "Review with a trusted PDF reader before interacting with prompts.",
                    fileName = fileName
                )
            )
        }
    }

    private fun inspectScriptHeuristics(
        headAscii: String,
        fileName: String,
        outFindings: MutableList<SafetyFinding>
    ) {
        for ((regex, description) in SUSPICIOUS_SCRIPT_PATTERNS) {
            if (regex.containsMatchIn(headAscii)) {
                outFindings.add(
                    SafetyFinding(
                        severity = FindingSeverity.HIGH,
                        title = "Suspicious script payload",
                        detail = description,
                        fileName = fileName
                    )
                )
                break
            }
        }
    }

    private fun containsBidiOverride(name: String): Boolean {
        for (ch in name) {
            if (ch == '\u202E' || ch == '\u202D' || ch == '\u202A' || ch == '\u202B' ||
                ch == '\u202C' || ch in '\u2066'..'\u2069'
            ) {
                return true
            }
        }
        return false
    }

    private fun detectDeceptiveDoubleExtension(lowerName: String): String? {
        val parts = lowerName.split('.')
        if (parts.size < 3) return null
        val finalExt = parts.last()
        val prevExt = parts[parts.size - 2]
        if ((finalExt in HIGH_RISK_EXEC_EXTENSIONS || finalExt == "apk") &&
            prevExt in HARMLESS_MEDIA_OR_DOC_EXTENSIONS
        ) {
            return "File ends with '.$prevExt.$finalExt' — disguised as a '.$prevExt' file while actually executable ('.$finalExt')."
        }
        return null
    }

    private fun readHeadAndTailBytes(file: File, fileLength: Long): Pair<ByteArray, ByteArray> {
        if (fileLength <= 0L) return ByteArray(0) to ByteArray(0)
        return RandomAccessFile(file, "r").use { raf ->
            val headLen = minOf(fileLength, HEAD_READ_BYTES.toLong()).toInt()
            val head = ByteArray(headLen)
            raf.seek(0L)
            raf.readFully(head)

            val tail = if (fileLength > HEAD_READ_BYTES.toLong()) {
                val tailLen = minOf(fileLength - HEAD_READ_BYTES.toLong(), TAIL_READ_BYTES.toLong()).toInt()
                val buf = ByteArray(tailLen)
                raf.seek(fileLength - tailLen)
                raf.readFully(buf)
                buf
            } else {
                ByteArray(0)
            }
            head to tail
        }
    }

    private enum class MagicKind(val label: String) {
        PE_EXECUTABLE("Windows PE Executable (EXE/DLL)"),
        ELF_BINARY("Linux/Android ELF Binary"),
        DALVIK_DEX("Android Dalvik DEX Bytecode"),
        ZIP_ARCHIVE("ZIP/APK Archive"),
        PDF_DOCUMENT("PDF Document"),
        SHEBANG_SCRIPT("Shell Script")
    }

    private fun detectMagicType(head: ByteArray): MagicKind? {
        if (head.size < 4) return null
        val b0 = head[0].toInt() and 0xFF
        val b1 = head[1].toInt() and 0xFF
        val b2 = head[2].toInt() and 0xFF
        val b3 = head[3].toInt() and 0xFF

        if (b0 == 0x4D && b1 == 0x5A) {
            if (head.size >= 64) {
                val peOffset = (head[60].toInt() and 0xFF) or
                    ((head[61].toInt() and 0xFF) shl 8) or
                    ((head[62].toInt() and 0xFF) shl 16) or
                    ((head[63].toInt() and 0xFF) shl 24)
                if (peOffset in 64..(head.size - 4) &&
                    head[peOffset] == 'P'.code.toByte() &&
                    head[peOffset + 1] == 'E'.code.toByte() &&
                    head[peOffset + 2] == 0.toByte() &&
                    head[peOffset + 3] == 0.toByte()
                ) {
                    return MagicKind.PE_EXECUTABLE
                }
            }
        }
        if (b0 == 0x7F && b1 == 0x45 && b2 == 0x4C && b3 == 0x46) {
            return MagicKind.ELF_BINARY
        }
        if (b0 == 0x64 && b1 == 0x65 && b2 == 0x78 && b3 == 0x0A) {
            return MagicKind.DALVIK_DEX
        }
        if (b0 == 0x50 && b1 == 0x4B && b2 == 0x03 && b3 == 0x04) {
            return MagicKind.ZIP_ARCHIVE
        }
        if (b0 == 0x25 && b1 == 0x50 && b2 == 0x44 && b3 == 0x46) {
            return MagicKind.PDF_DOCUMENT
        }
        if (b0 == 0x23 && b1 == 0x21 && head.size >= 6) {
            val lineEnd = head.indexOf('\n'.code.toByte()).let { if (it in 3..80) it else minOf(head.size, 64) }
            val shebang = String(head, 0, lineEnd, Charsets.ISO_8859_1)
            if (shebang.contains("/sh") || shebang.contains("/bash") ||
                shebang.contains("/env") || shebang.contains("python")
            ) {
                return MagicKind.SHEBANG_SCRIPT
            }
        }
        return null
    }

    private fun computeVerdict(findings: List<SafetyFinding>): SafetyVerdict {
        if (findings.any { it.severity == FindingSeverity.HIGH }) return SafetyVerdict.DANGEROUS
        if (findings.any { it.severity == FindingSeverity.WARNING }) return SafetyVerdict.CAUTION
        return SafetyVerdict.SAFE
    }

    private fun buildSummary(
        verdict: SafetyVerdict,
        findings: List<SafetyFinding>,
        scannedFiles: Int,
        flaggedFiles: Int
    ): String {
        return when (verdict) {
            SafetyVerdict.SAFE -> if (scannedFiles <= 1) {
                "No threats, spoofed extensions, or harmful payloads detected."
            } else {
                "All $scannedFiles scanned files passed offline safety checks."
            }
            SafetyVerdict.CAUTION -> {
                val top = findings.firstOrNull()?.title ?: "Review recommended before opening"
                if (flaggedFiles > 1) "$flaggedFiles files need review • $top" else top
            }
            SafetyVerdict.DANGEROUS -> {
                val top = findings.firstOrNull { it.severity == FindingSeverity.HIGH }?.title
                    ?: "Potentially harmful file detected"
                if (flaggedFiles > 1) "$flaggedFiles harmful files flagged • $top" else top
            }
            SafetyVerdict.SCANNING -> "Scanning offline…"
        }
    }

    private fun elapsedMs(startNs: Long): Long =
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

    private fun persistReportsAsync() {
        scope.launch(persistenceDispatcher) {
            initialLoadComplete.await()
            persistenceMutex.withLock {
                val snapshot = _scanReports.value.values
                    .filter { it.verdict != SafetyVerdict.SCANNING }
                    .sortedByDescending { it.scannedAtMs }
                    .take(MAX_CACHED_REPORTS)
                runCatching {
                    val arr = JSONArray()
                    for (r in snapshot) {
                        val obj = JSONObject().apply {
                            put("key", r.key)
                            put("targetName", r.targetName)
                            put("verdict", r.verdict.name)
                            put("summary", r.summary)
                            put("scannedFilesCount", r.scannedFilesCount)
                            put("flaggedFilesCount", r.flaggedFilesCount)
                            put("scanDurationMs", r.scanDurationMs)
                            put("scannedAtMs", r.scannedAtMs)
                            val fArr = JSONArray()
                            for (f in r.findings) {
                                fArr.put(
                                    JSONObject().apply {
                                        put("severity", f.severity.name)
                                        put("title", f.title)
                                        put("detail", f.detail)
                                        if (f.fileName != null) put("fileName", f.fileName)
                                    }
                                )
                            }
                            put("findings", fArr)
                        }
                        arr.put(obj)
                    }
                    prefs?.edit()?.putString(KEY_REPORTS_JSON, arr.toString())?.apply()
                }
            }
        }
    }

    private fun loadPersistedReports() {
        runCatching {
            val raw = prefs?.getString(KEY_REPORTS_JSON, null) ?: return
            if (raw.isBlank()) return
            val arr = JSONArray(raw)
            val restored = LinkedHashMap<String, FileScanReport>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("key").takeIf { it.isNotBlank() } ?: continue
                val fArr = obj.optJSONArray("findings")
                val findings = buildList {
                    if (fArr != null) {
                        for (j in 0 until fArr.length()) {
                            val fObj = fArr.optJSONObject(j) ?: continue
                            add(
                                SafetyFinding(
                                    severity = FindingSeverity.fromName(fObj.optString("severity")),
                                    title = fObj.optString("title"),
                                    detail = fObj.optString("detail"),
                                    fileName = fObj.optString("fileName").takeIf { it.isNotBlank() }
                                )
                            )
                        }
                    }
                }
                restored[key] = FileScanReport(
                    key = key,
                    targetName = obj.optString("targetName"),
                    verdict = SafetyVerdict.fromName(obj.optString("verdict")),
                    summary = obj.optString("summary"),
                    findings = findings,
                    scannedFilesCount = obj.optInt("scannedFilesCount", 1),
                    flaggedFilesCount = obj.optInt("flaggedFilesCount", 0),
                    scanDurationMs = obj.optLong("scanDurationMs", 0L),
                    scannedAtMs = obj.optLong("scannedAtMs", System.currentTimeMillis())
                )
            }
            if (restored.isNotEmpty()) {
                _scanReports.update { current -> restored + current }
            }
        }
    }
}
