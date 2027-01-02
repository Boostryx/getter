package com.getter.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getter.core.DownloadCategory
import com.getter.core.NetworkConnectionFactory
import com.getter.core.NetworkMonitor
import com.getter.core.SystemFileIntegration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import com.getter.core.tr

private val IMAGE_EXTENSIONS = setOf(
    "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif"
)
private val VIDEO_EXTENSIONS = setOf(
    "mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "ts", "flv", "wmv", "m3u8"
)
private val AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "flac", "aac", "ogg", "opus", "wav", "wma", "amr"
)
private val ARCHIVE_EXTENSIONS = setOf(
    "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "iso"
)
private val SPREADSHEET_EXTENSIONS = setOf(
    "xls", "xlsx", "csv", "ods"
)
private val CODE_EXTENSIONS = setOf(
    "json", "xml", "html", "htm", "js", "ts", "kt", "java", "py", "cpp", "c", "sh", "yaml", "yml", "md"
)
private val DOCUMENT_EXTENSIONS = setOf(
    "doc", "docx", "txt", "rtf", "odt", "ppt", "pptx", "epub"
)
private val PROGRAM_EXTENSIONS = setOf(
    "exe", "msi", "dmg", "deb", "rpm", "appimage", "bin"
)

data class FileTypeVisualSpec(
    val icon: ImageVector,
    val badgeLabel: String,
    val tintColor: Color,
    val isVideo: Boolean = false,
    val isAudio: Boolean = false,
    val isImage: Boolean = false
)

fun extractNormalizedExtension(fileName: String, url: String? = null, mimeType: String? = null): String {
    val namePart = fileName.trim().substringBefore("?").substringBefore("#")
    val fromName = if (namePart.contains('.')) {
        namePart.substringAfterLast('.').lowercase(Locale.ROOT).takeIf { it.length in 1..8 && it.all(Char::isLetterOrDigit) }
    } else {
        null
    }
    if (!fromName.isNullOrBlank()) return fromName

    val urlPart = url?.trim()?.substringBefore("?")?.substringBefore("#").orEmpty()
    val urlTail = urlPart.substringAfterLast('/')
    val fromUrl = if (urlTail.contains('.')) {
        urlTail.substringAfterLast('.').lowercase(Locale.ROOT).takeIf { it.length in 1..8 && it.all(Char::isLetterOrDigit) }
    } else {
        null
    }
    if (!fromUrl.isNullOrBlank()) return fromUrl

    val cleanMime = mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim().orEmpty()
    return when {
        cleanMime == "application/pdf" -> "pdf"
        cleanMime == "application/vnd.android.package-archive" -> "apk"
        cleanMime.startsWith("image/") -> cleanMime.substringAfter("image/").take(4).ifBlank { "img" }
        cleanMime.startsWith("video/") -> cleanMime.substringAfter("video/").take(4).ifBlank { "mp4" }
        cleanMime.startsWith("audio/") -> cleanMime.substringAfter("audio/").take(4).ifBlank { "mp3" }
        cleanMime.contains("zip") -> "zip"
        cleanMime.contains("rar") -> "rar"
        cleanMime.contains("7z") -> "7z"
        else -> ""
    }
}

fun resolveFileTypeVisualSpec(
    fileName: String,
    mimeType: String? = null,
    url: String? = null,
    category: DownloadCategory = DownloadCategory.GENERAL
): FileTypeVisualSpec {
    val ext = extractNormalizedExtension(fileName, url, mimeType)
    val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()

    return when {
        ext == "pdf" || mime == "application/pdf" -> FileTypeVisualSpec(
            icon = Icons.Default.PictureAsPdf,
            badgeLabel = "PDF",
            tintColor = Color(0xFFEF4444)
        )
        ext == "apk" || ext == "xapk" || ext == "apks" || mime == "application/vnd.android.package-archive" -> FileTypeVisualSpec(
            icon = Icons.Default.Android,
            badgeLabel = ext.uppercase(Locale.ROOT).ifBlank { "APK" },
            tintColor = Color(0xFF22C55E)
        )
        ext in IMAGE_EXTENSIONS || mime.startsWith("image/") -> FileTypeVisualSpec(
            icon = Icons.Default.Image,
            badgeLabel = ext.uppercase(Locale.ROOT).ifBlank { "IMG" }.take(4),
            tintColor = Color(0xFFEC4899),
            isImage = true
        )
        ext in VIDEO_EXTENSIONS || mime.startsWith("video/") || category == DownloadCategory.VIDEO -> FileTypeVisualSpec(
            icon = Icons.Default.Movie,
            badgeLabel = ext.uppercase(Locale.ROOT).ifBlank { "VID" }.take(4),
            tintColor = Color(0xFF6366F1),
            isVideo = true
        )
        ext in AUDIO_EXTENSIONS || mime.startsWith("audio/") || category == DownloadCategory.MUSIC -> FileTypeVisualSpec(
            icon = Icons.Default.MusicNote,
            badgeLabel = ext.uppercase(Locale.ROOT).ifBlank { "AUD" }.take(4),
            tintColor = Color(0xFF14B8A6),
            isAudio = true
        )
        ext in ARCHIVE_EXTENSIONS || category == DownloadCategory.COMPRESSED -> FileTypeVisualSpec(
            icon = Icons.Default.FolderZip,
            badgeLabel = ext.uppercase(Locale.ROOT).ifBlank { "ZIP" }.take(4),
            tintColor = Color(0xFFF59E0B)
        )
        ext in SPREADSHEET_EXTENSIONS -> FileTypeVisualSpec(
            icon = Icons.Default.TableChart,
            badgeLabel = ext.uppercase(Locale.ROOT).take(4),
            tintColor = Color(0xFF10B981)
        )
        ext in CODE_EXTENSIONS -> FileTypeVisualSpec(
            icon = Icons.Default.Code,
            badgeLabel = ext.uppercase(Locale.ROOT).take(4),
            tintColor = Color(0xFF8B5CF6)
        )
        ext in DOCUMENT_EXTENSIONS || category == DownloadCategory.DOCUMENTS -> FileTypeVisualSpec(
            icon = Icons.Default.Description,
            badgeLabel = ext.uppercase(Locale.ROOT).ifBlank { "DOC" }.take(4),
            tintColor = Color(0xFF3B82F6)
        )
        ext in PROGRAM_EXTENSIONS || category == DownloadCategory.PROGRAMS -> FileTypeVisualSpec(
            icon = Icons.Default.Apps,
            badgeLabel = ext.uppercase(Locale.ROOT).ifBlank { "APP" }.take(4),
            tintColor = Color(0xFF0EA5E9)
        )
        else -> FileTypeVisualSpec(
            icon = Icons.AutoMirrored.Filled.InsertDriveFile,
            badgeLabel = ext.uppercase(Locale.ROOT).ifBlank { "FILE" }.take(4),
            tintColor = Color(0xFF64748B)
        )
    }
}

object MediaPreviewLoader {
    private val cacheKb: Int = ((Runtime.getRuntime().maxMemory() / 1024L) / 20L)
        .toInt()
        .coerceIn(4 * 1024, 16 * 1024)

    private val decodeSemaphore = Semaphore(3)
    private val failedKeys = ConcurrentHashMap<String, Long>()
    private const val LOCAL_FAILED_COOLDOWN_MS = 2_000L
    private const val REMOTE_FAILED_COOLDOWN_MS = 30_000L

    private val bitmapCache = object : LruCache<String, Bitmap>(cacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    /** They are read again when they are needed. */
    fun clear() = bitmapCache.evictAll()

    fun getCached(key: String): Bitmap? = bitmapCache.get(key)?.takeIf { !it.isRecycled }

    private fun isKeyInFailedCooldown(cacheKey: String, cooldownMs: Long): Boolean {
        val lastFailedAt = failedKeys[cacheKey] ?: return false
        return (System.currentTimeMillis() - lastFailedAt) < cooldownMs
    }

    private fun markKeyFailed(cacheKey: String) {
        if (failedKeys.size > 256) failedKeys.clear()
        failedKeys[cacheKey] = System.currentTimeMillis()
    }

    suspend fun loadPreviewBitmap(
        context: Context,
        localFilePath: String?,
        isLocalFileReady: Boolean,
        remoteThumbnailUrl: String?,
        directUrl: String?,
        fileName: String,
        mimeType: String?,
        maxDimensionPx: Int = 320
    ): Bitmap? {
        val ext = extractNormalizedExtension(fileName, directUrl, mimeType)
        val isDirectImageUrl = !directUrl.isNullOrBlank() &&
            (directUrl.startsWith("http://", true) || directUrl.startsWith("https://", true)) &&
            (ext in IMAGE_EXTENSIONS || mimeType?.startsWith("image/", true) == true)

        val safeLocalReady = isLocalFileReady &&
            !localFilePath.isNullOrBlank() &&
            !localFilePath.endsWith(".part", ignoreCase = true) &&
            !localFilePath.endsWith(".vpart", ignoreCase = true) &&
            !localFilePath.endsWith(".apart", ignoreCase = true)

        // Finished files copied into Downloads through the media library are "content://" addresses.
        val localContentUri = if (safeLocalReady && localFilePath?.startsWith("content://", ignoreCase = true) == true) {
            Uri.parse(localFilePath)
        } else null
        val localFile = if (safeLocalReady && !localFilePath.isNullOrBlank() && localContentUri == null) {
            File(localFilePath).takeIf { it.exists() && it.isFile && it.length() > 0L }
        } else null
        val localKey = localFile?.let { file ->
            "$maxDimensionPx|local:${file.absolutePath}|${file.length()}|${file.lastModified()}"
        } ?: localContentUri?.let { "$maxDimensionPx|content:$it" }
        val remoteKey = when {
            !remoteThumbnailUrl.isNullOrBlank() -> "$maxDimensionPx|thumb:$remoteThumbnailUrl"
            isDirectImageUrl && !directUrl.isNullOrBlank() -> "$maxDimensionPx|img:$directUrl"
            else -> null
        }

        if (localKey == null && remoteKey == null) return null

        if (localKey != null) {
            getCached(localKey)?.let { return it }
        } else if (remoteKey != null) {
            getCached(remoteKey)?.let { return it }
        }

        val tryLocal = localKey != null && !isKeyInFailedCooldown(localKey, LOCAL_FAILED_COOLDOWN_MS)
        // A direct image link is the file itself (up to a few MB, maybe a one-time link), so only
        // fetch it for a preview on an unmetered connection. Real thumbnails are always fine.
        val remoteFetchAllowed = !remoteThumbnailUrl.isNullOrBlank() ||
            NetworkMonitor.currentSnapshot(context).let { it.isConnected && !it.isMetered }
        val tryRemote = remoteKey != null && remoteFetchAllowed &&
            !isKeyInFailedCooldown(remoteKey, REMOTE_FAILED_COOLDOWN_MS)
        if (!tryLocal && !tryRemote) {
            return if (remoteKey != null) getCached(remoteKey) else null
        }

        return decodeSemaphore.withPermit {
            if (!currentCoroutineContext().isActive) return@withPermit null

            if (localKey != null) {
                getCached(localKey)?.let { return@withPermit it }
            }

            if (tryLocal && (localFile != null || localContentUri != null)) {
                val localBmp = withContext(Dispatchers.IO) {
                    if (!currentCoroutineContext().isActive) return@withContext null
                    val setSource: (MediaMetadataRetriever) -> Unit = { retriever ->
                        if (localFile != null) retriever.setDataSource(localFile.absolutePath)
                        else retriever.setDataSource(context, localContentUri)
                    }
                    when {
                        ext in IMAGE_EXTENSIONS || mimeType?.startsWith("image/", true) == true ->
                            if (localFile != null) decodeDownsampledFile(localFile, maxDimensionPx)
                            else decodeDownsampledUri(context, localContentUri!!, maxDimensionPx)
                        ext in VIDEO_EXTENSIONS || mimeType?.startsWith("video/", true) == true ->
                            decodeLocalVideoFrame(setSource, maxDimensionPx)
                        ext in AUDIO_EXTENSIONS || mimeType?.startsWith("audio/", true) == true ->
                            decodeLocalAudioArtwork(setSource, maxDimensionPx)
                        ext == "apk" && localFile != null ->
                            decodeLocalApkIcon(context, localFile, maxDimensionPx)
                        else -> null
                    }?.takeIf { !it.isRecycled }
                }
                if (localBmp != null) {
                    failedKeys.remove(localKey)
                    bitmapCache.put(localKey, localBmp)
                    return@withPermit localBmp
                }
                markKeyFailed(localKey)
            }

            if (!currentCoroutineContext().isActive) return@withPermit null

            if (remoteKey != null) {
                getCached(remoteKey)?.let { return@withPermit it }
                if (tryRemote) {
                    val targetUrl = remoteThumbnailUrl?.takeIf { it.isNotBlank() }
                        ?: directUrl?.takeIf { isDirectImageUrl && it.isNotBlank() }
                    val remoteBmp = if (targetUrl != null) {
                        withContext(Dispatchers.IO) {
                            if (!currentCoroutineContext().isActive) null
                            else fetchRemoteBitmap(targetUrl, maxDimensionPx)?.takeIf { !it.isRecycled }
                        }
                    } else null
                    if (remoteBmp != null) {
                        failedKeys.remove(remoteKey)
                        bitmapCache.put(remoteKey, remoteBmp)
                        return@withPermit remoteBmp
                    }
                    markKeyFailed(remoteKey)
                }
            }
            null
        }
    }

    private fun calculateInSampleSize(rawWidth: Int, rawHeight: Int, maxDim: Int): Int {
        var sample = 1
        if (rawHeight > maxDim || rawWidth > maxDim) {
            val halfH = rawHeight / 2
            val halfW = rawWidth / 2
            while ((halfH / sample) >= maxDim && (halfW / sample) >= maxDim) {
                sample *= 2
            }
        }
        return sample.coerceAtLeast(1)
    }

    private fun decodeDownsampledFile(file: File, maxDim: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth < 8 || bounds.outHeight < 8) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    private fun decodeDownsampledUri(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        return runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth < 8 || bounds.outHeight < 8) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()
    }

    private fun decodeDownsampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth < 8 || bounds.outHeight < 8) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }

    private fun decodeLocalVideoFrame(setSource: (MediaMetadataRetriever) -> Unit, maxDim: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return runCatching {
            setSource(retriever)
            val rawFrame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxDim,
                    maxDim
                ) ?: retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxDim,
                    maxDim
                )
            } else {
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            scaleDownIfNeeded(rawFrame, maxDim)
        }.getOrNull().also {
            runCatching { retriever.release() }
        }
    }

    private fun decodeLocalAudioArtwork(setSource: (MediaMetadataRetriever) -> Unit, maxDim: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return runCatching {
            setSource(retriever)
            val artBytes = retriever.embeddedPicture ?: return null
            decodeDownsampledBytes(artBytes, maxDim)
        }.getOrNull().also {
            runCatching { retriever.release() }
        }
    }

    private fun decodeLocalApkIcon(context: Context, file: File, maxDim: Int): Bitmap? {
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(file.absolutePath, 0)
            } ?: return null
            val appInfo = pkgInfo.applicationInfo ?: return null
            appInfo.sourceDir = file.absolutePath
            appInfo.publicSourceDir = file.absolutePath
            val drawable = appInfo.loadIcon(pm) ?: return null
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                return@runCatching scaleDownIfNeeded(drawable.bitmap, maxDim, recycleSource = false)
            }
            val size = maxDim.coerceIn(72, 160)
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bmp
        }.getOrNull()
    }

    private fun fetchRemoteBitmap(imageUrl: String, maxDim: Int): Bitmap? {
        if (!imageUrl.startsWith("http://", true) && !imageUrl.startsWith("https://", true)) {
            return null
        }
        var connection: HttpURLConnection? = null
        return runCatching {
            val conn = NetworkConnectionFactory.openFollowingRedirects(
                rawUrl = imageUrl,
                method = "GET",
                rangeHeader = null,
                cookies = null,
                userAgent = "Mozilla/5.0 (Android 14; Mobile) Getter/1.0",
                refererUrl = null,
                readTimeoutMs = 6_000,
                maxRedirects = 4
            )
            connection = conn
            val code = conn.responseCode
            if (code !in 200..299) return null
            val maxBytes = 3 * 1024 * 1024
            if (conn.contentLengthLong > maxBytes) return null

            val buffer = ByteArray(16 * 1024)
            val out = ByteArrayOutputStream()
            var total = 0
            conn.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) return null
                    out.write(buffer, 0, read)
                }
            }
            decodeDownsampledBytes(out.toByteArray(), maxDim)
        }.getOrNull().also {
            runCatching { connection?.disconnect() }
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap?, maxDim: Int, recycleSource: Boolean = true): Bitmap? {
        if (bitmap == null || bitmap.isRecycled) return null
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return runCatching {
            val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            if (recycleSource && scaled !== bitmap) {
                runCatching { bitmap.recycle() }
            }
            scaled
        }.getOrNull()
    }
}

@Composable
fun FilePreviewTile(
    fileName: String,
    category: DownloadCategory,
    mimeType: String? = null,
    directUrl: String? = null,
    remoteThumbnailUrl: String? = null,
    localFilePath: String? = null,
    isLocalFileReady: Boolean = false,
    showPreviews: Boolean = true,
    size: Dp = 46.dp,
    width: Dp = size,
    height: Dp = size,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val spec = remember(fileName, mimeType, directUrl, category) {
        resolveFileTypeVisualSpec(
            fileName = fileName,
            mimeType = mimeType,
            url = directUrl,
            category = category
        )
    }

    var imageBitmap by remember(
        localFilePath,
        isLocalFileReady,
        remoteThumbnailUrl,
        directUrl,
        showPreviews,
        fileName,
        mimeType,
        width,
        height
    ) {
        mutableStateOf<ImageBitmap?>(null)
    }

    LaunchedEffect(
        localFilePath,
        isLocalFileReady,
        remoteThumbnailUrl,
        directUrl,
        showPreviews,
        fileName,
        mimeType,
        width,
        height
    ) {
        if (!showPreviews) {
            imageBitmap = null
            return@LaunchedEffect
        }
        val maxPx = (maxOf(width.value, height.value) * 3.2f).toInt().coerceIn(144, 480)
        val bmp = MediaPreviewLoader.loadPreviewBitmap(
            context = context,
            localFilePath = localFilePath,
            isLocalFileReady = isLocalFileReady,
            remoteThumbnailUrl = remoteThumbnailUrl,
            directUrl = directUrl,
            fileName = fileName,
            mimeType = mimeType,
            maxDimensionPx = maxPx
        )
        if (isActive) {
            imageBitmap = bmp?.asImageBitmap()
        }
    }

    val shape = RoundedCornerShape(cornerRadius)

    Surface(
        modifier = modifier
            .width(width)
            .height(height),
        shape = shape,
        color = spec.tintColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, spec.tintColor.copy(alpha = 0.25f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape),
            contentAlignment = Alignment.Center
        ) {
            val loaded = imageBitmap
            if (showPreviews && loaded != null) {
                Image(
                    bitmap = loaded,
                    contentDescription = fileName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (spec.isVideo) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.58f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                if (spec.badgeLabel.isNotBlank() && width >= 44.dp) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp),
                        shape = RoundedCornerShape(4.dp),
                        color = Color.Black.copy(alpha = 0.68f)
                    ) {
                        Text(
                            text = spec.badgeLabel,
                            color = Color.White,
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                            maxLines = 1
                        )
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 3.dp)
                ) {
                    Icon(
                        imageVector = spec.icon,
                        contentDescription = spec.badgeLabel,
                        tint = spec.tintColor,
                        modifier = Modifier.size(if (height >= 54.dp) 22.dp else 18.dp)
                    )
                    if (showPreviews && spec.badgeLabel.isNotBlank() && height >= 46.dp) {
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = spec.badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 8.sp,
                            lineHeight = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = spec.tintColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SaveLocationSelectorRow(
    selectedDirectoryPath: String,
    selectedTreeUri: String?,
    isCustomLocation: Boolean,
    onPickFolderClick: () -> Unit,
    onResetDefaultClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val displayFolder = remember(selectedDirectoryPath, selectedTreeUri) {
        SystemFileIntegration.formatFolderDisplayName(
            path = selectedDirectoryPath,
            treeUriString = selectedTreeUri
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isCustomLocation) tr("Save to (Custom folder)") else tr("Save to"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = displayFolder,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPickFolderClick,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("Choose Folder"),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                if (isCustomLocation && onResetDefaultClick != null) {
                    TextButton(
                        onClick = onResetDefaultClick,
                        modifier = Modifier.heightIn(min = 36.dp)
                    ) {
                        Text(
                            text = tr("Use Default"),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
