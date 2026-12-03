package com.getter.core

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

object SystemFileIntegration {

    data class PickedFolderResult(
        val fileSystemPath: String?,
        val treeUriString: String,
        val displayLabel: String
    )

    fun persistAndResolvePickedFolder(
        context: Context,
        treeUri: Uri,
        releaseUnusedPriorGrants: Boolean = true
    ): PickedFolderResult {
        val resolver = context.contentResolver
        val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        if (releaseUnusedPriorGrants) {
            runCatching {
                val activePrefsTree = UserPreferencesManager.downloadDirectoryTreeUri.value
                val persisted = resolver.persistedUriPermissions
                if (persisted.size > 32) {
                    persisted.forEach { perm ->
                        val pStr = perm.uri.toString()
                        if (pStr != treeUri.toString() && pStr != activePrefsTree) {
                            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            runCatching { resolver.releasePersistableUriPermission(perm.uri, flags) }
                        }
                    }
                }
            }
        }
        runCatching {
            resolver.takePersistableUriPermission(treeUri, takeFlags)
        }

        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        val externalRoot = runCatching {
            android.os.Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        }.getOrDefault("/storage/emulated/0")

        val resolvedPath: String? = when {
            docId.startsWith("primary:", ignoreCase = true) -> {
                val rel = docId.substringAfter(":").trim('/')
                if (rel.isEmpty()) externalRoot else "$externalRoot/$rel"
            }
            docId.startsWith("home:", ignoreCase = true) -> {
                val rel = docId.substringAfter(":").trim('/')
                if (rel.isEmpty()) "$externalRoot/Documents" else "$externalRoot/Documents/$rel"
            }
            docId.startsWith("raw:", ignoreCase = true) -> {
                docId.substringAfter(":").takeIf { it.isNotBlank() }
            }
            docId.contains(":") -> {
                val volId = docId.substringBefore(":").trim()
                val rel = docId.substringAfter(":").trim('/')
                if (volId.isNotEmpty() && !volId.equals("msf", ignoreCase = true)) {
                    if (rel.isEmpty()) "/storage/$volId" else "/storage/$volId/$rel"
                } else {
                    null
                }
            }
            else -> null
        }

        val label = formatFolderDisplayName(
            path = resolvedPath.orEmpty(),
            treeUriString = treeUri.toString()
        )
        return PickedFolderResult(
            fileSystemPath = resolvedPath,
            treeUriString = treeUri.toString(),
            displayLabel = label
        )
    }

    fun formatFolderDisplayName(path: String, treeUriString: String? = null): String {
        val externalRoot = runCatching {
            android.os.Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        }.getOrDefault("/storage/emulated/0")

        val trimmed = path.trim().trimEnd('/')
        if (trimmed.isNotEmpty()) {
            return when {
                trimmed == externalRoot || trimmed == "/storage/emulated/0" -> "Internal Storage"
                trimmed.startsWith("$externalRoot/") -> {
                    trimmed.removePrefix("$externalRoot/").split("/").filter { it.isNotBlank() }.joinToString(" / ")
                }
                trimmed.startsWith("/storage/emulated/0/") -> {
                    trimmed.removePrefix("/storage/emulated/0/").split("/").filter { it.isNotBlank() }.joinToString(" / ")
                }
                trimmed.startsWith("/storage/") -> {
                    val afterStorage = trimmed.removePrefix("/storage/")
                    val segments = afterStorage.split("/").filter { it.isNotBlank() }
                    if (segments.size > 1) {
                        "SD Card / " + segments.drop(1).joinToString(" / ")
                    } else {
                        "SD Card"
                    }
                }
                else -> trimmed
            }
        }

        if (!treeUriString.isNullOrBlank()) {
            val docId = runCatching {
                DocumentsContract.getTreeDocumentId(Uri.parse(treeUriString))
            }.getOrNull().orEmpty()
            if (docId.isNotBlank()) {
                val rel = docId.substringAfter(":", docId).trim('/')
                return when {
                    docId.startsWith("primary:", ignoreCase = true) -> {
                        if (rel.isEmpty()) "Internal Storage" else rel.replace("/", " / ")
                    }
                    docId.startsWith("home:", ignoreCase = true) -> {
                        if (rel.isEmpty()) "Documents" else "Documents / ${rel.replace("/", " / ")}"
                    }
                    else -> if (rel.isEmpty()) "Selected Folder" else rel.replace("/", " / ")
                }
            }
        }

        return "Download / Getter"
    }

    fun exportFileToSafTree(
        context: Context,
        sourceFile: File,
        treeUriString: String,
        displayName: String,
        mimeType: String
    ): Uri? {
        if (!sourceFile.exists() || !sourceFile.isFile) return null
        val resolver = context.contentResolver
        var createdUri: Uri? = null
        return try {
            val treeUri = Uri.parse(treeUriString)
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val resolvedMime = mimeType.ifBlank {
                MdmFileUtils.guessMimeTypeFromExtension(sourceFile.extension)
            }
            createdUri = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                resolvedMime,
                displayName
            ) ?: return null

            val outStream = resolver.openOutputStream(createdUri, "w")
                ?: throw IllegalStateException("Unable to open SAF output stream")
            outStream.use { output ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
                output.flush()
            }
            createdUri
        } catch (_: Throwable) {
            createdUri?.let { orphan ->
                runCatching { DocumentsContract.deleteDocument(resolver, orphan) }
            }
            null
        }
    }

    /**
     * Copies [sourceFile] into the public `Download/<subFolder>` collection through MediaStore
     * (Android 10+), which needs no storage permission and survives uninstall. Used for files that had
     * to be downloaded into app-private storage because the configured folder was not writable.
     *
     * @return the new `content://media/...` Uri, or `null` when unsupported or the copy failed
     * (in which case the original file is left untouched).
     */
    fun exportFileToPublicDownloads(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        subFolder: String = "Getter"
    ): Uri? {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return null
        if (!sourceFile.exists() || !sourceFile.isFile) return null
        val resolver = context.contentResolver
        var createdUri: Uri? = null
        return try {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(
                    android.provider.MediaStore.Downloads.MIME_TYPE,
                    mimeType.ifBlank { MdmFileUtils.guessMimeTypeFromExtension(sourceFile.extension) }
                )
                put(
                    android.provider.MediaStore.Downloads.RELATIVE_PATH,
                    "${android.os.Environment.DIRECTORY_DOWNLOADS}/$subFolder"
                )
                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
            }
            val collection = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
            createdUri = resolver.insert(collection, values) ?: return null
            val out = resolver.openOutputStream(createdUri, "w")
                ?: throw IllegalStateException("Unable to open MediaStore output stream")
            out.use { output ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
                output.flush()
            }
            val publish = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(createdUri, publish, null, null)
            createdUri
        } catch (_: Throwable) {
            createdUri?.let { orphan -> runCatching { resolver.delete(orphan, null, null) } }
            null
        }
    }

    fun resolveOrCreateSafSubfolder(
        context: Context,
        rootTreeUri: Uri,
        relativeSubfolders: List<String>
    ): Uri? {
        val resolver = context.contentResolver
        return try {
            var currentDocId = DocumentsContract.getTreeDocumentId(rootTreeUri)
            var currentDocUri = DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, currentDocId)
            for (segment in relativeSubfolders) {
                val clean = segment.trim()
                if (clean.isEmpty() || clean == "." || clean == "..") continue
                val existingChildId = findChildDocumentId(resolver, rootTreeUri, currentDocId, clean)
                if (existingChildId != null) {
                    currentDocId = existingChildId
                    currentDocUri = DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, currentDocId)
                } else {
                    val created = DocumentsContract.createDocument(
                        resolver,
                        currentDocUri,
                        DocumentsContract.Document.MIME_TYPE_DIR,
                        clean
                    ) ?: return null
                    currentDocUri = created
                    currentDocId = DocumentsContract.getDocumentId(created)
                }
            }
            currentDocUri
        } catch (_: Throwable) {
            null
        }
    }

    private fun findChildDocumentId(
        resolver: android.content.ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        targetDisplayName: String
    ): String? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        return resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                if (name == targetDisplayName && mime == DocumentsContract.Document.MIME_TYPE_DIR && idIdx >= 0) {
                    return@use cursor.getString(idIdx)
                }
            }
            null
        }
    }

    fun openDownloadedFile(context: Context, task: DownloadTask) {
        if (task.destinationPath.startsWith("content://", ignoreCase = true)) {
            val contentUri = Uri.parse(task.destinationPath)
            runCatching {
                val resolvedMime = task.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                    ?: context.contentResolver.getType(contentUri)
                    ?: "*/*"
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(contentUri, resolvedMime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(viewIntent, "Open ${task.title}").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }.onFailure {
                Toast.makeText(context, "No app installed to open this file", Toast.LENGTH_SHORT).show()
            }
            return
        }

        val file = File(task.destinationPath)
        if (!file.exists()) {
            Toast.makeText(context, "File missing: ${file.name}", Toast.LENGTH_SHORT).show()
            return
        }

        runCatching {
            val contentUri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val resolvedMime = when {
                file.name.endsWith(".apk", ignoreCase = true) -> "application/vnd.android.package-archive"
                task.mimeType.isNotBlank() && task.mimeType != "application/octet-stream" -> task.mimeType
                else -> MdmFileUtils.guessMimeTypeFromExtension(file.extension)
            }

            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, resolvedMime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            context.startActivity(Intent.createChooser(viewIntent, "Open ${task.title}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.onFailure {
            Toast.makeText(
                context,
                "No app installed to open ${file.extension.uppercase()} files",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun buildOpenFileChooserIntent(
        context: Context,
        filePath: String,
        mimeType: String,
        title: String
    ): Intent? {
        if (filePath.startsWith("content://", ignoreCase = true)) {
            val uri = Uri.parse(filePath)
            val resolvedMime = mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: context.contentResolver.getType(uri)
                ?: "*/*"
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, resolvedMime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return Intent.createChooser(viewIntent, "Open $title").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val file = File(filePath)
        if (!file.exists()) return null
        return runCatching {
            val contentUri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val resolvedMime = when {
                file.name.endsWith(".apk", ignoreCase = true) -> "application/vnd.android.package-archive"
                mimeType.isNotBlank() && mimeType != "application/octet-stream" -> mimeType
                else -> MdmFileUtils.guessMimeTypeFromExtension(file.extension)
            }
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, resolvedMime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            Intent.createChooser(viewIntent, "Open $title").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
    }

    fun buildShareFileChooserIntent(
        context: Context,
        filePath: String,
        mimeType: String,
        title: String
    ): Intent? {
        if (filePath.startsWith("content://", ignoreCase = true)) {
            val contentUri = Uri.parse(filePath)
            val resolvedMime = mimeType.takeIf { it.isNotBlank() }
                ?: context.contentResolver.getType(contentUri)
                ?: "*/*"
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = resolvedMime
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_TITLE, title)
                clipData = ClipData.newRawUri(title, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            return Intent.createChooser(shareIntent, "Share $title").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val file = File(filePath)
        if (!file.exists()) return null
        return runCatching {
            val contentUri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val resolvedMime = mimeType.ifBlank { MdmFileUtils.guessMimeTypeFromExtension(file.extension) }
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = resolvedMime
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_TITLE, title)
                clipData = ClipData.newRawUri(title, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(shareIntent, "Share $title").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
    }

    fun shareDownloadedFile(context: Context, task: DownloadTask) {
        if (!task.destinationPath.startsWith("content://", ignoreCase = true)) {
            val file = File(task.destinationPath)
            if (!file.exists()) {
                Toast.makeText(context, "File missing: ${file.name}", Toast.LENGTH_SHORT).show()
                return
            }
        }

        val chooser = buildShareFileChooserIntent(
            context = context,
            filePath = task.destinationPath,
            mimeType = task.mimeType,
            title = task.title
        )
        if (chooser != null) {
            runCatching { context.startActivity(chooser) }
                .onFailure { Toast.makeText(context, "Unable to share file", Toast.LENGTH_SHORT).show() }
        } else {
            Toast.makeText(context, "Unable to share file", Toast.LENGTH_SHORT).show()
        }
    }

    fun openContainingFolder(context: Context, task: DownloadTask) {
        if (!task.destinationTreeUri.isNullOrBlank()) {
            val openedPickedTree = runCatching {
                val treeUri = Uri.parse(task.destinationTreeUri)
                val docUri = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri)
                )
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (openedPickedTree) return
        }

        val file = File(task.destinationPath)
        val parentFolder = file.parentFile

        val openedSpecificDir = runCatching {
            val externalRoot = runCatching {
                android.os.Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
            }.getOrDefault("/storage/emulated/0")
            val parentPath = parentFolder?.absolutePath.orEmpty()
            val relativePath = when {
                parentPath.startsWith("$externalRoot/") -> parentPath.removePrefix("$externalRoot/")
                parentPath.startsWith("/storage/emulated/0/") -> parentPath.removePrefix("/storage/emulated/0/")
                else -> "Download/Getter/${task.category.folderName}"
            }.trim('/')
            val docId = "primary:$relativePath"
            val treeUri = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                docId
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(treeUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        if (openedSpecificDir) return

        val openedDownloadsUi = runCatching {
            val downloadsIntent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(downloadsIntent)
            true
        }.getOrDefault(false)

        if (!openedDownloadsUi) {
            Toast.makeText(
                context,
                parentFolder?.absolutePath ?: task.destinationPath,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun shareWebUrl(context: Context, title: String, url: String) {
        if (url.isBlank()) return
        runCatching {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { url })
                putExtra(Intent.EXTRA_TEXT, url)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share Link").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.onFailure {
            Toast.makeText(context, "Unable to share link", Toast.LENGTH_SHORT).show()
        }
    }

    fun inspectClipboardForDownloadableUrl(context: Context): String? {
        return runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return null
            if (!clipboard.hasPrimaryClip()) return null
            val clip: ClipData = clipboard.primaryClip ?: return null
            if (clip.itemCount <= 0) return null
            val rawText = clip.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
            com.getter.torrent.TorrentFileHelper.extractMagnetFromText(rawText)
                ?: MdmFileUtils.extractCandidateHttpUrlFromText(rawText)
        }.getOrNull()
    }

    fun readAnyClipboardHttpUrl(context: Context): String? {
        return runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return null
            if (!clipboard.hasPrimaryClip()) return null
            val clip: ClipData = clipboard.primaryClip ?: return null
            if (clip.itemCount <= 0) return null
            val rawText = clip.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            com.getter.torrent.TorrentFileHelper.extractMagnetFromText(rawText)
                ?: Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE).find(rawText)?.value
        }.getOrNull()
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
            Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
        }
    }

    fun isOnUnmeteredWifi(context: Context): Boolean {
        val snap = NetworkMonitor.currentSnapshot(context)
        if (!snap.isConnected) return false
        return (snap.isWifi && !snap.isMetered) || snap.isEthernet
    }

    fun isOnWifi(context: Context): Boolean {
        val snap = NetworkMonitor.currentSnapshot(context)
        return snap.isConnected && (snap.isWifi || snap.isEthernet)
    }

    fun isConnectionMetered(context: Context): Boolean {
        val snap = NetworkMonitor.currentSnapshot(context)
        return snap.isConnected && (snap.isMetered || snap.isCellular)
    }

    fun scanMediaFile(context: Context, file: File, mimeType: String) {
        runCatching {
            if (file.exists()) {
                MediaScannerConnection.scanFile(
                    context.applicationContext,
                    arrayOf(file.absolutePath),
                    arrayOf(mimeType),
                    null
                )
            }
        }
    }

    data class FileChecksums(
        val sha256: String,
        val md5: String
    )

    suspend fun computeFileChecksums(filePath: String): FileChecksums? = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(filePath)
            if (!file.exists() || !file.isFile) return@withContext null
            val sha256Digest = MessageDigest.getInstance("SHA-256")
            val md5Digest = MessageDigest.getInstance("MD5")
            val buffer = ByteArray(64 * 1024)
            FileInputStream(file).use { fis ->
                var read = fis.read(buffer)
                while (read != -1) {
                    sha256Digest.update(buffer, 0, read)
                    md5Digest.update(buffer, 0, read)
                    read = fis.read(buffer)
                }
            }
            val sha256Hex = sha256Digest.digest().joinToString("") { "%02x".format(it) }
            val md5Hex = md5Digest.digest().joinToString("") { "%02x".format(it) }
            FileChecksums(sha256 = sha256Hex, md5 = md5Hex)
        }.getOrNull()
    }
}
