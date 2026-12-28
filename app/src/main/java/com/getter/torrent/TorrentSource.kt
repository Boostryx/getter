package com.getter.torrent

import android.content.Context
import android.net.Uri
import android.util.Log
import com.getter.core.NetworkConnectionFactory
import com.getter.search.added.SiteAsker
import com.getter.core.UserPreferencesManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.SessionManager
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.string_vector

suspend fun TorrentEngineManager.parseTorrentSource(
    context: Context,
    magnetOrUrl: String? = null,
    contentUri: Uri? = null,
    cookies: String? = null,
    userAgent: String? = null,
    onStageUpdate: (String) -> Unit = {}
): Result<TorrentMetadataPreview> = withContext(Dispatchers.IO) {
    runCatching {
        init(context)

        if (contentUri != null) {
            onStageUpdate("Reading .torrent file…")
            val rawBytes = context.contentResolver.openInputStream(contentUri)?.use {
                readBytesLimited(it, MAX_TORRENT_FILE_BYTES)
            } ?: throw IllegalStateException("Could not read .torrent file from storage")
            if (rawBytes.isEmpty()) throw IllegalStateException("Selected .torrent file is empty")
            return@runCatching decodeTorrentBytesToPreview(
                rawBytes = rawBytes,
                magnetUri = null,
                sourceLabel = contentUri.lastPathSegment ?: "Local .torrent"
            )
        }

        val raw = magnetOrUrl?.trim().orEmpty()
        if (raw.isBlank()) throw IllegalArgumentException("Empty torrent source")

        if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
            onStageUpdate("Downloading .torrent metadata…")
            // Goes through the user's proxy/DoH, and drops cookies on redirects to other sites.
            val conn = NetworkConnectionFactory.openFollowingRedirects(
                rawUrl = raw,
                method = "GET",
                rangeHeader = null,
                cookies = cookies,
                userAgent = userAgent,
                refererUrl = null,
                readTimeoutMs = 20_000
            )
            val bytes = try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    SiteAsker.fileFrom(context, raw) ?: throw IllegalStateException("Server returned HTTP $code for .torrent file")
                } else {
                    val contentLen = conn.contentLengthLong
                    if (contentLen > MAX_TORRENT_FILE_BYTES) {
                        throw IllegalStateException(".torrent file exceeds 25 MB safety limit")
                    }
                    conn.inputStream.use { readBytesLimited(it, MAX_TORRENT_FILE_BYTES) }
                }
            } finally {
                conn.disconnect()
            }
            return@runCatching decodeTorrentBytesToPreview(
                rawBytes = bytes,
                magnetUri = null,
                sourceLabel = raw.takeIf { TorrentFileHelper.isTorrentUrl(it) }
                    ?.substringBefore('?')?.substringAfterLast('/')?.ifBlank { null } ?: "Remote .torrent"
            )
        }

        if (!TorrentFileHelper.isMagnetUri(raw)) {
            throw IllegalArgumentException("Unsupported torrent link. Paste a magnet:? link or pick a .torrent file.")
        }

        onStageUpdate("Starting torrent core & DHT…")
        val sm = ensureSessionStarted()
            ?: throw IllegalStateException(_engineError.value ?: "Unable to start native torrent engine")

        val fetchedPreview = fetchMagnetMetadata(
            sm = sm,
            magnetUri = raw,
            timeoutSeconds = 40,
            onStageUpdate = onStageUpdate
        )
        if (fetchedPreview != null) {
            return@runCatching fetchedPreview
        }

        val parsedParams = runCatching { AddTorrentParams.parseMagnetUri(raw) }.getOrNull()
        val hash = runCatching { parsedParams?.infoHashes?.best?.toHex()?.lowercase(Locale.ROOT) }.getOrNull()
            ?: TorrentFileHelper.extractInfoHashFromMagnet(raw)
            ?: throw IllegalStateException("Invalid magnet link (missing btih info-hash)")
        val name = parsedParams?.name?.takeIf { it.isNotBlank() }
            ?: TorrentFileHelper.extractDisplayNameFromMagnet(raw)

        TorrentMetadataPreview(
            infoHash = hash,
            name = name,
            totalSizeBytes = 0L,
            pieceCount = 0,
            pieceLength = 0,
            files = emptyList(),
            torrentBytes = null,
            magnetUri = raw,
            sourceLabel = "Magnet (Metadata pending peers)"
        )
    }
}

private suspend fun TorrentEngineManager.fetchMagnetMetadata(
    sm: SessionManager,
    magnetUri: String,
    timeoutSeconds: Int,
    onStageUpdate: (String) -> Unit
): TorrentMetadataPreview? {
    val ec = error_code()
    val parsed = libtorrent.parse_magnet_uri(magnetUri, ec)
    if (ec.failed()) {
        Log.w(TAG, "parse_magnet_uri failed: ${ec.message()}")
        return null
    }

    val hash = runCatching {
        AddTorrentParams(parsed).infoHashes?.best?.toHex()?.lowercase(Locale.ROOT)
    }.getOrNull()
        ?: TorrentFileHelper.extractInfoHashFromMagnet(magnetUri)
        ?: return null

    val cachedMetaFile = File(metaDir(), "$hash.torrent")
    if (cachedMetaFile.exists() && cachedMetaFile.length() in 1L..MAX_TORRENT_FILE_BYTES) {
        val cachedBytes = runCatching {
            cachedMetaFile.inputStream().use { readBytesLimited(it, MAX_TORRENT_FILE_BYTES) }
        }.getOrNull()
        if (cachedBytes != null && cachedBytes.isNotEmpty()) {
            val decoded = runCatching {
                decodeTorrentBytesToPreview(cachedBytes, magnetUri, "Magnet Link")
            }.getOrNull()
            if (decoded != null) return decoded
        }
    }

    val existingHandle = findHandle(sm, hash)
    if (existingHandle != null && existingHandle.isValid) {
        val existingTi = TorrentInfoCopies.of(hash)
        if (existingTi != null && existingTi.isValid) {
            return buildPreviewFromTorrentInfo(
                ti = existingTi,
                rawBytes = null,
                magnetUri = magnetUri,
                sourceLabel = "Magnet Link"
            )
        }
        val deadline = System.currentTimeMillis() + timeoutSeconds * 1000L
        while (coroutineContext.isActive && System.currentTimeMillis() < deadline) {
            val ti = TorrentInfoCopies.of(hash)
            if (ti != null && ti.isValid) {
                return buildPreviewFromTorrentInfo(
                    ti = ti,
                    rawBytes = null,
                    magnetUri = magnetUri,
                    sourceLabel = "Magnet Link"
                )
            }
            val st = runCatching { existingHandle.status() }.getOrNull()
            onStageUpdate("Fetching metadata… (${st?.numPeers() ?: 0} peers · DHT ${sm.dhtNodes()} nodes)")
            delay(250L)
        }
        return null
    }

    val mergedTrackers = mergeTrackersList(
        existingTrackers = parsed.getTrackers().toList(),
        magnetUri = magnetUri,
        includePublicFallbacks = true
    )
    parsed.setTrackers(string_vector(mergedTrackers))
    parsed.setSave_path(tempFetchDir().absolutePath)
    val fetchFlags = TorrentFlags.UPLOAD_MODE
        .or_(TorrentFlags.STOP_WHEN_READY)
        .or_(TorrentFlags.UPDATE_SUBSCRIBE)
    parsed.setFlags(fetchFlags)

    pendingMetadataFetchHashes.add(hash)
    var addedTempHandle: TorrentHandle? = null
    try {
        val addEc = error_code()
        val swigHandle = sm.swig().add_torrent(parsed, addEc)
        if (addEc.failed() || !swigHandle.is_valid()) {
            Log.w(TAG, "Temp magnet fetch add_torrent failed: ${addEc.message()}")
            return null
        }
        val handle = TorrentHandle(swigHandle)
        addedTempHandle = handle
        stripWebTorrentTrackers(handle)

        runCatching {
            handle.resume()
            handle.forceReannounce()
            handle.forceDHTAnnounce()
        }

        val startMs = System.currentTimeMillis()
        val deadlineMs = startMs + timeoutSeconds * 1000L
        var lastReannounceMs = startMs

        while (coroutineContext.isActive && System.currentTimeMillis() < deadlineMs) {
            val ti = TorrentInfoCopies.of(hash)
            if (ti != null && ti.isValid && ti.numFiles() > 0) {
                onStageUpdate("Metadata received! Building file list…")
                val deferred = CompletableDeferred<ByteArray?>()
                pendingMetadataSaveMap[hash] = deferred
                runCatching { handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT) }
                val rawBytes = withTimeoutOrNull(2_500L) { deferred.await() }
                pendingMetadataSaveMap.remove(hash)

                if (rawBytes != null && rawBytes.isNotEmpty()) {
                    val decoded = runCatching {
                        decodeTorrentBytesToPreview(rawBytes, magnetUri, "Magnet Link")
                    }.getOrNull()
                    if (decoded != null && decoded.files.isNotEmpty()) {
                        return decoded
                    }
                }
                return buildPreviewFromTorrentInfo(
                    ti = ti,
                    rawBytes = rawBytes,
                    magnetUri = magnetUri,
                    sourceLabel = "Magnet Link"
                )
            }

            val now = System.currentTimeMillis()
            val st = runCatching { handle.status() }.getOrNull()
            val peers = st?.numPeers() ?: 0
            val dhtNodes = runCatching { sm.dhtNodes() }.getOrDefault(0L)
            val elapsedSec = ((now - startMs) / 1000L).coerceAtLeast(1L)
            onStageUpdate(
                if (peers > 0) {
                    "Downloading metadata from $peers peer${if (peers == 1) "" else "s"}… (${elapsedSec}s)"
                } else {
                    "Searching swarm… (DHT: $dhtNodes nodes · ${elapsedSec}s)"
                }
            )

            if (peers == 0 && now - lastReannounceMs >= 6_000L) {
                lastReannounceMs = now
                runCatching {
                    handle.forceReannounce()
                    handle.forceDHTAnnounce()
                }
            }
            delay(200L)
        }
        return null
    } finally {
        try {
            pendingMetadataSaveMap.remove(hash)?.cancel()
            val toRemove = addedTempHandle
            if (toRemove != null) {
                withContext(NonCancellable) {
                    runCatching {
                        if (toRemove.isValid) {
                            TorrentInfoCopies.whileRemoving(hash) { sm.swig().remove_torrent(toRemove.swig()) }
                        }
                    }
                    val waitDeadline = System.currentTimeMillis() + 600L
                    while (System.currentTimeMillis() < waitDeadline) {
                        if (findHandle(sm, hash) == null) break
                        delay(40L)
                    }
                }
            }
        } finally {
            pendingMetadataFetchHashes.remove(hash)
        }
    }
}

private fun TorrentEngineManager.readBytesLimited(stream: InputStream, maxBytes: Long): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
        val n = stream.read(buf)
        if (n < 0) break
        if (n == 0) continue
        total += n
        if (total > maxBytes) {
            throw IllegalStateException("Torrent file exceeds ${maxBytes / (1024 * 1024)} MB safety limit")
        }
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

private fun TorrentEngineManager.buildPreviewFromTorrentInfo(
    ti: TorrentInfo,
    rawBytes: ByteArray?,
    magnetUri: String?,
    sourceLabel: String
): TorrentMetadataPreview {
    val hash = ti.infoHash().toHex().lowercase(Locale.ROOT)
    val saveBase = UserPreferencesManager.downloadDirectory.value
    val files = buildFileItemsFromInfo(ti, saveBase, null, null)
    return TorrentMetadataPreview(
        infoHash = hash,
        name = ti.name().ifBlank { "Torrent ${hash.take(8)}" },
        totalSizeBytes = ti.totalSize(),
        pieceCount = ti.numPieces(),
        pieceLength = ti.pieceLength(),
        files = files,
        torrentBytes = rawBytes,
        magnetUri = magnetUri,
        sourceLabel = sourceLabel
    )
}

private fun TorrentEngineManager.decodeTorrentBytesToPreview(
    rawBytes: ByteArray,
    magnetUri: String?,
    sourceLabel: String
): TorrentMetadataPreview {
    val ti = TorrentInfo.bdecode(rawBytes)
    if (!ti.isValid) {
        throw IllegalStateException("Invalid or corrupted torrent metadata")
    }
    return buildPreviewFromTorrentInfo(
        ti = ti,
        rawBytes = rawBytes,
        magnetUri = magnetUri,
        sourceLabel = sourceLabel
    )
}

internal fun TorrentEngineManager.buildFileItemsFromInfo(
    ti: TorrentInfo,
    savePath: String,
    selectedSet: Set<Int>?,
    fileProgress: LongArray?,
    priorityMap: Map<Int, TorrentFilePriority> = emptyMap()
): List<TorrentFileItem> {
    val fs = ti.files()
    val count = fs.numFiles()
    val list = ArrayList<TorrentFileItem>(count)
    for (i in 0 until count) {
        if (fs.padFileAt(i)) continue
        val name = fs.fileName(i)
        val relPath = fs.filePath(i)
        val size = fs.fileSize(i).coerceAtLeast(0L)
        val done = fileProgress?.getOrNull(i)?.coerceIn(0L, size) ?: 0L
        val explicitPriority = priorityMap[i]
        val isWanted = when {
            explicitPriority != null -> explicitPriority.isWanted
            selectedSet == null -> true
            else -> i in selectedSet
        }
        val effectivePriority = explicitPriority
            ?: if (isWanted) TorrentFilePriority.NORMAL else TorrentFilePriority.SKIP
        list.add(
            TorrentFileItem(
                index = i,
                name = name,
                relativePath = relPath,
                fullPath = File(savePath, relPath).absolutePath,
                sizeBytes = size,
                downloadedBytes = done,
                selected = isWanted,
                isMediaFile = TorrentFileHelper.isPlayableMediaName(name),
                priority = effectivePriority
            )
        )
    }
    return list
}
