package com.getter.core

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException

object SystemFileIntegration {

    /** Where other apps hand over downloads. It takes videos too, so it must be left out when choosing a player. */
    fun downloadEntry(context: Context) = ComponentName(context.packageName, "com.getter.DownloadLink")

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
                val activeTrees = UserPreferencesManager.categoryFolders.value.values.map { it.treeUri } +
                    UserPreferencesManager.downloadDirectoryTreeUri.value
                val persisted = resolver.persistedUriPermissions
                if (persisted.size > 32) {
                    persisted.forEach { perm ->
                        val pStr = perm.uri.toString()
                        if (pStr != treeUri.toString() && pStr !in activeTrees) {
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
        val resolvedPath = pathOfDocument(docId)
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

    /** Where the document [docId] of Android's own storage is, or null when it's somewhere else, such as in a cloud. */
    private fun pathOfDocument(docId: String): String? {
        val externalRoot = runCatching {
            android.os.Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        }.getOrDefault("/storage/emulated/0")

        return when {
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
    }

    fun formatFolderDisplayName(path: String, treeUriString: String? = null): String {
        val externalRoot = runCatching {
            android.os.Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        }.getOrDefault("/storage/emulated/0")

        val trimmed = path.trim().trimEnd('/')
        if (trimmed.isNotEmpty()) {
            return when {
                trimmed == externalRoot || trimmed == "/storage/emulated/0" -> tr("Internal Storage")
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
                        tr("SD Card") + " / " + segments.drop(1).joinToString(" / ")
                    } else {
                        tr("SD Card")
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
                        if (rel.isEmpty()) tr("Internal Storage") else rel.replace("/", " / ")
                    }
                    docId.startsWith("home:", ignoreCase = true) -> {
                        if (rel.isEmpty()) tr("Documents") else "Documents / ${rel.replace("/", " / ")}"
                    }
                    else -> if (rel.isEmpty()) tr("Selected Folder") else rel.replace("/", " / ")
                }
            }
        }

        return "Download / Getter"
    }

    /** The name of the file behind a content link, or null when it can't be read. */
    fun displayNameOf(context: Context, uri: String): String? = runCatching {
        context.contentResolver.query(Uri.parse(uri), arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    fun exportFileToSafTree(
        context: Context,
        sourceFile: File,
        treeUriString: String,
        displayName: String,
        mimeType: String,
        // The folders in the picked one, such as "Video/My playlist". They are made when they are missing.
        inside: String = ""
    ): Uri? {
        if (!sourceFile.exists() || !sourceFile.isFile) return null
        val resolver = context.contentResolver
        var createdUri: Uri? = null
        return try {
            val treeUri = Uri.parse(treeUriString)
            val parentDocUri = resolveOrCreateSafSubfolder(context, treeUri, inside.split('/'))
                ?: DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
            val resolvedMime = typeThatKeepsName(displayName, mimeType)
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
     * Android only keeps a name as it is when the type belongs to its ending. Otherwise a second "film.mkv" becomes
     * "film.mkv (1)", which no player finds.
     */
    private fun typeThatKeepsName(name: String, mimeType: String): String {
        val ending = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        if (ending.isEmpty()) return mimeType.ifBlank { "application/octet-stream" }
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ending) ?: "application/octet-stream"
    }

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
                    typeThatKeepsName(displayName, mimeType)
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

    // One at a time: two files that finish together would each make the folder.
    @Synchronized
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

    /**
     * Deletes a file Getter copied into a picked folder, without creating any folders on the way.
     * Only a file with this exact name and size is removed. Returns true if one was deleted.
     */
    fun deleteSafFile(
        context: Context,
        rootTreeUri: Uri,
        relativeSubfolders: List<String>,
        displayName: String,
        expectedSize: Long
    ): Boolean {
        val resolver = context.contentResolver
        return runCatching {
            var docId = DocumentsContract.getTreeDocumentId(rootTreeUri)
            for (segment in relativeSubfolders) {
                val clean = segment.trim()
                if (clean.isEmpty() || clean == "." || clean == "..") continue
                docId = findChildDocumentId(resolver, rootTreeUri, docId, clean) ?: return false
            }
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(rootTreeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            val fileId = resolver.query(childrenUri, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val isDir = c.getString(3) == DocumentsContract.Document.MIME_TYPE_DIR
                    if (!isDir && c.getString(1) == displayName && c.getLong(2) == expectedSize) {
                        return@use c.getString(0)
                    }
                }
                null
            } ?: return false
            DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, fileId))
        }.getOrDefault(false)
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
                context.startActivity(Intent.createChooser(viewIntent, tr("Open {0}", task.title)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }.onFailure {
                Toast.makeText(context, tr("No app installed to open this file"), Toast.LENGTH_SHORT).show()
            }
            return
        }

        val file = File(task.destinationPath)
        if (!file.exists()) {
            Toast.makeText(context, tr("File missing: {0}", file.name), Toast.LENGTH_SHORT).show()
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

            context.startActivity(Intent.createChooser(viewIntent, tr("Open {0}", task.title)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.onFailure {
            Toast.makeText(
                context,
                tr("No app installed to open {0} files", file.extension.uppercase()),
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
            return Intent.createChooser(viewIntent, tr("Open {0}", title)).apply {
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
            Intent.createChooser(viewIntent, tr("Open {0}", title)).apply {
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
            return Intent.createChooser(shareIntent, tr("Share {0}", title)).apply {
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
            Intent.createChooser(shareIntent, tr("Share {0}", title)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
    }

    fun shareDownloadedFile(context: Context, task: DownloadTask) {
        if (!task.destinationPath.startsWith("content://", ignoreCase = true)) {
            val file = File(task.destinationPath)
            if (!file.exists()) {
                Toast.makeText(context, tr("File missing: {0}", file.name), Toast.LENGTH_SHORT).show()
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
                .onFailure { Toast.makeText(context, tr("Unable to share file"), Toast.LENGTH_SHORT).show() }
        } else {
            Toast.makeText(context, tr("Unable to share file"), Toast.LENGTH_SHORT).show()
        }
    }

    /** Several files in one share sheet. */
    fun shareDownloadedFiles(context: Context, tasks: List<DownloadTask>) {
        val uris = ArrayList(tasks.mapNotNull { task ->
            if (task.destinationPath.startsWith("content://", ignoreCase = true)) return@mapNotNull Uri.parse(task.destinationPath)
            File(task.destinationPath).takeIf { it.exists() }?.let { file ->
                runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) }.getOrNull()
            }
        })
        val chooser = uris.firstOrNull()?.let { first ->
            val kinds = tasks.map { it.mimeType.substringBefore('/') }.distinct()
            val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = kinds.singleOrNull()?.takeIf { it in setOf("image", "video", "audio") }?.let { "$it/*" } ?: "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                clipData = ClipData.newRawUri(null, first).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(shareIntent, null).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
        val shown = chooser != null && runCatching { context.startActivity(chooser) }.isSuccess
        if (!shown) Toast.makeText(context, tr("Unable to share file"), Toast.LENGTH_SHORT).show()
    }

    // "Download/Getter/" for an item in Android's media library; null when it can't be read.
    private fun mediaStoreRelativePath(context: Context, contentUri: String): String? {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return null
        return runCatching {
            context.contentResolver.query(
                Uri.parse(contentUri),
                arrayOf(android.provider.MediaStore.MediaColumns.RELATIVE_PATH),
                null,
                null,
                null
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** The folder of a file that was copied into a picked folder. Only the phone's own storage and SD cards name it in the id. */
    private fun parentDocumentId(path: String): String? {
        val uri = Uri.parse(path)
        if (uri.authority != STORAGE_AUTHORITY) return null
        return DocumentsContract.getDocumentId(uri).takeIf { '/' in it }?.substringBeforeLast('/')
    }

    /** The place of a finished file in words that people can follow. Files in picked folders only have an address for apps. */
    fun readablePath(context: Context, task: DownloadTask): String {
        val path = task.destinationPath
        if (!path.startsWith("content://", ignoreCase = true)) return path
        val uri = Uri.parse(path)
        if (uri.authority == STORAGE_AUTHORITY) {
            runCatching { pathOfDocument(DocumentsContract.getDocumentId(uri)) }.getOrNull()?.let { return it }
        }
        val name = displayNameOf(context, path) ?: task.title
        mediaStoreRelativePath(context, path)?.let { folder ->
            return File(android.os.Environment.getExternalStorageDirectory(), folder.trim('/') + "/" + name).path
        }
        return listOf(formatFolderDisplayName("", task.destinationTreeUri), name).filter { it.isNotBlank() }.joinToString(" / ")
    }

    /** What the folder picker calls a folder in the phone's own storage, or null for others. */
    fun documentUriOf(path: String): Uri? {
        val root = android.os.Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
        if (!path.startsWith("$root/")) return null
        return DocumentsContract.buildDocumentUri(STORAGE_AUTHORITY, "primary:" + path.removePrefix("$root/").trimEnd('/'))
    }

    private const val STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    fun openContainingFolder(context: Context, task: DownloadTask) {
        if (!task.destinationTreeUri.isNullOrBlank()) {
            val openedPickedTree = runCatching {
                val treeUri = Uri.parse(task.destinationTreeUri)
                val docUri = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    parentDocumentId(task.destinationPath) ?: DocumentsContract.getTreeDocumentId(treeUri)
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
                // Copied into Downloads through the media library: ask it which folder the file is in.
                task.destinationPath.startsWith("content://", ignoreCase = true) ->
                    mediaStoreRelativePath(context, task.destinationPath) ?: "Download/Getter"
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
            context.startActivity(Intent.createChooser(shareIntent, tr("Share Link")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.onFailure {
            Toast.makeText(context, tr("Unable to share link"), Toast.LENGTH_SHORT).show()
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
            Toast.makeText(context, tr("{0} copied", label), Toast.LENGTH_SHORT).show()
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

    /** Null when the file can't be read. */
    suspend fun checksumsOf(context: Context, filePath: String, kinds: Set<ChecksumKind>): Map<ChecksumKind, String>? = withContext(Dispatchers.IO) {
        try {
            // Files copied into Downloads through the media library are "content://" addresses, not paths.
            val stream = if (filePath.startsWith("content://", ignoreCase = true)) {
                context.contentResolver.openInputStream(Uri.parse(filePath))
            } else {
                FileInputStream(File(filePath))
            }
            stream?.use { Checksums.of(it, kinds) { ensureActive() } }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }
}
