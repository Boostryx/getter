package com.getter.torrent

import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class TorrentStreamSession(
    val token: String,
    val infoHash: String,
    val fileIndex: Int,
    val filePath: String,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val fileOffsetInTorrent: Long,
    val pieceLength: Int,
    val firstPiece: Int,
    val lastPiece: Int
)

/**
 * Lightweight, loopback-only (127.0.0.1) HTTP/1.1 streaming bridge for sequential torrent playback.
 * Serves HTTP Range requests (206 Partial Content / 200 OK / HEAD) with immediate response headers
 * and cooperates with [TorrentEngineManager] to prioritize upcoming pieces and wait smoothly when
 * a player (such as VLC) probes EOF headers or seeks into not-yet-downloaded video regions.
 */
object TorrentStreamServer {

    private const val TAG = "OPTorrentStream"
    private const val PREFERRED_PORT = 8080
    private const val CHUNK_SIZE_BYTES = 64 * 1024
    private const val PIECE_WAIT_TIMEOUT_MS = 60_000L
    private const val PRE_HEADER_PIECE_WAIT_MS = 4_500L
    private const val PIECE_POLL_MS = 100L
    private const val SUPERSEDE_GRACE_MS = 12_000L
    private const val MAX_CONCURRENT_PER_STREAM_BEFORE_PRUNE = 4

    private data class ActiveStreamConnection(
        val socket: Socket,
        val infoHash: String,
        val token: String,
        val startOffset: Long,
        val startedAtMs: Long,
        val waitingStartedAtMs: AtomicLong = AtomicLong(0L)
    )

    private val lock = Any()
    private val running = AtomicBoolean(false)
    private val secureRandom = SecureRandom()

    private val sessionsByToken = ConcurrentHashMap<String, TorrentStreamSession>()
    private val tokenByKey = ConcurrentHashMap<String, String>()
    private val activeConnections = ConcurrentHashMap<Socket, ActiveStreamConnection>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var activePort: Int = 0

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var clientExecutor: ExecutorService? = null

    fun registerAndGetUrl(
        infoHash: String,
        fileIndex: Int,
        filePath: String,
        fileName: String,
        fileSize: Long,
        mimeType: String,
        fileOffsetInTorrent: Long,
        pieceLength: Int,
        firstPiece: Int,
        lastPiece: Int
    ): String? {
        val port = ensureStarted()
        if (port <= 0) return null

        val normalizedHash = infoHash.lowercase(Locale.ROOT)
        val key = "$normalizedHash:$fileIndex"
        val existingToken = tokenByKey[key]
        val token = existingToken ?: generateSecureToken().also { tokenByKey[key] = it }

        val session = TorrentStreamSession(
            token = token,
            infoHash = normalizedHash,
            fileIndex = fileIndex,
            filePath = filePath,
            fileName = fileName,
            fileSize = fileSize.coerceAtLeast(0L),
            mimeType = mimeType.ifBlank { "application/octet-stream" },
            fileOffsetInTorrent = fileOffsetInTorrent.coerceAtLeast(0L),
            pieceLength = pieceLength.coerceAtLeast(16 * 1024),
            firstPiece = firstPiece.coerceAtLeast(0),
            lastPiece = lastPiece.coerceAtLeast(firstPiece.coerceAtLeast(0))
        )
        sessionsByToken[token] = session

        val encodedName = runCatching {
            URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
        }.getOrDefault("stream.bin")

        return "http://127.0.0.1:$port/stream/$token/$encodedName"
    }

    fun unregisterTorrent(infoHash: String) {
        val normalized = infoHash.lowercase(Locale.ROOT)
        val iterator = sessionsByToken.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.infoHash == normalized) {
                tokenByKey.remove("${entry.value.infoHash}:${entry.value.fileIndex}")
                iterator.remove()
            }
        }
        val connIterator = activeConnections.entries.iterator()
        while (connIterator.hasNext()) {
            val entry = connIterator.next()
            if (entry.value.infoHash == normalized) {
                connIterator.remove()
                runCatching { entry.value.socket.close() }
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            running.set(false)
            runCatching { serverSocket?.close() }
            serverSocket = null
            activePort = 0
            runCatching { acceptThread?.interrupt() }
            acceptThread = null
            activeConnections.keys.toList().forEach { sock ->
                activeConnections.remove(sock)
                runCatching { sock.close() }
            }
            runCatching { clientExecutor?.shutdownNow() }
            clientExecutor = null
            sessionsByToken.clear()
            tokenByKey.clear()
        }
    }

    private fun ensureStarted(): Int {
        if (running.get() && activePort > 0 && serverSocket?.isClosed == false) {
            return activePort
        }
        synchronized(lock) {
            if (running.get() && activePort > 0 && serverSocket?.isClosed == false) {
                return activePort
            }
            val loopback = InetAddress.getByName("127.0.0.1")
            val sock = runCatching {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(loopback, PREFERRED_PORT), 32)
                }
            }.getOrElse {
                runCatching {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(loopback, 0), 32)
                    }
                }.onFailure { err ->
                    Log.e(TAG, "Failed to bind loopback streaming server", err)
                }.getOrNull()
            } ?: return 0

            serverSocket = sock
            activePort = sock.localPort
            running.set(true)
            val exec = ThreadPoolExecutor(
                4,
                32,
                60L,
                TimeUnit.SECONDS,
                SynchronousQueue()
            ) { r ->
                Thread(r, "OPTorrentStreamWorker").apply { isDaemon = true }
            }.apply {
                allowCoreThreadTimeOut(true)
            }
            clientExecutor = exec

            val thread = Thread({
                acceptLoop(sock, exec)
            }, "OPTorrentStreamAccept").apply {
                isDaemon = true
                start()
            }
            acceptThread = thread
            Log.i(TAG, "Loopback torrent streaming bridge listening on http://127.0.0.1:$activePort")
            return activePort
        }
    }

    private fun acceptLoop(sock: ServerSocket, exec: ExecutorService) {
        while (running.get() && !sock.isClosed) {
            try {
                val client = sock.accept()
                try {
                    client.tcpNoDelay = true
                    client.soTimeout = 30_000
                    exec.execute { handleClient(client) }
                } catch (_: RejectedExecutionException) {
                    runCatching { client.close() }
                } catch (t: Throwable) {
                    runCatching { client.close() }
                    if (running.get()) {
                        Log.w(TAG, "Client setup error on streaming bridge", t)
                    }
                }
            } catch (_: SocketException) {
                break
            } catch (t: Throwable) {
                if (running.get()) {
                    Log.w(TAG, "Accept error on streaming bridge", t)
                }
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                val input = BufferedInputStream(client.getInputStream())
                val reader = BufferedReader(InputStreamReader(input, Charsets.ISO_8859_1))
                val output = client.getOutputStream()

                val requestLine = reader.readLine() ?: return
                val parts = requestLine.trim().split(Regex("\\s+"))
                if (parts.size < 2) {
                    writeSimpleResponse(output, 400, "Bad Request")
                    return
                }

                val method = parts[0].uppercase(Locale.ROOT)
                val rawTarget = parts[1].substringBefore('?')
                val rawPath = if (rawTarget.startsWith("http://", ignoreCase = true) ||
                    rawTarget.startsWith("https://", ignoreCase = true)
                ) {
                    val slashIdx = rawTarget.indexOf('/', rawTarget.indexOf("://") + 3)
                    if (slashIdx >= 0) rawTarget.substring(slashIdx) else "/"
                } else {
                    rawTarget
                }

                if (method != "GET" && method != "HEAD") {
                    writeSimpleResponse(output, 405, "Method Not Allowed")
                    return
                }

                var rangeHeader: String? = null
                var headerCount = 0
                while (headerCount < 64) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    headerCount++
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val name = line.substring(0, colon).trim()
                        if (name.equals("Range", ignoreCase = true)) {
                            rangeHeader = line.substring(colon + 1).trim()
                        }
                    }
                }

                val token = extractTokenFromPath(rawPath)
                val session = token?.let { sessionsByToken[it] }
                if (session == null) {
                    writeSimpleResponse(output, 404, "Not Found")
                    return
                }

                val file = File(session.filePath)
                val totalLength = if (session.fileSize > 0L) session.fileSize else file.length()
                if (totalLength <= 0L) {
                    writeSimpleResponse(output, 404, "File Not Ready")
                    return
                }

                val isMultiRange = rangeHeader?.substringAfter('=', "")?.contains(',') == true
                val parsedRange = if (isMultiRange) null else parseRangeHeader(rangeHeader, totalLength)
                if (rangeHeader != null && !isMultiRange && parsedRange == null) {
                    val headers = buildString {
                        append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                        append("Content-Range: bytes */$totalLength\r\n")
                        append("Content-Length: 0\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    output.write(headers.toByteArray(Charsets.ISO_8859_1))
                    output.flush()
                    return
                }

                val rangeStart = parsedRange?.first ?: 0L
                val rangeEnd = parsedRange?.second ?: (totalLength - 1L)
                val contentLength = (rangeEnd - rangeStart + 1L).coerceAtLeast(0L)
                val isPartial = parsedRange != null

                if (method == "HEAD" || contentLength == 0L) {
                    val responseHeaders = buildString {
                        if (isPartial) {
                            append("HTTP/1.1 206 Partial Content\r\n")
                            append("Content-Range: bytes $rangeStart-$rangeEnd/$totalLength\r\n")
                        } else {
                            append("HTTP/1.1 200 OK\r\n")
                        }
                        append("Content-Type: ${session.mimeType}\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Content-Length: $contentLength\r\n")
                        append("Cache-Control: no-store\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    output.write(responseHeaders.toByteArray(Charsets.ISO_8859_1))
                    output.flush()
                    return
                }

                val nowMs = System.currentTimeMillis()
                val activeConn = ActiveStreamConnection(
                    socket = client,
                    infoHash = session.infoHash,
                    token = session.token,
                    startOffset = rangeStart,
                    startedAtMs = nowMs
                )
                activeConnections[client] = activeConn
                try {
                    // Only prune genuinely stalled older seek waiters when many connections pile up;
                    // VLC legitimately opens 2-3 concurrent connections (header + EOF moov/cues probe).
                    val sameStreamConns = activeConnections.values.filter { it.token == session.token }
                    if (sameStreamConns.size >= MAX_CONCURRENT_PER_STREAM_BEFORE_PRUNE) {
                        sameStreamConns.forEach { existing ->
                            if (existing.socket !== client) {
                                val waitingAt = existing.waitingStartedAtMs.get()
                                if (waitingAt > 0L &&
                                    nowMs - waitingAt >= SUPERSEDE_GRACE_MS &&
                                    kotlin.math.abs(existing.startOffset - rangeStart) >= 256L * 1024L
                                ) {
                                    activeConnections.remove(existing.socket)
                                    runCatching { existing.socket.close() }
                                }
                            }
                        }
                    }

                    val initStartPiece = computePieceIndex(session, rangeStart)
                    val initMissing = !TorrentEngineManager.isPieceReady(session.infoHash, initStartPiece)
                    Log.i(
                        TAG,
                        "Stream $method ${session.fileName} range=$rangeStart-$rangeEnd/$totalLength " +
                            "piece=$initStartPiece/${session.lastPiece} ready=${!initMissing}"
                    )
                    if (initMissing) {
                        TorrentEngineManager.prioritizeStreamWindow(
                            infoHash = session.infoHash,
                            currentPiece = initStartPiece,
                            fileLastPiece = session.lastPiece,
                            fileFirstPiece = session.firstPiece,
                            urgentWait = true
                        )
                        // Briefly wait (below VLC's HTTP header timeout) before writing 200/206 headers so
                        // short seek fetches immediately follow headers with payload bytes instead of triggering
                        // libVLC's empty-body read timeout.
                        waitForPiecesAndDiskBytes(
                            client = client,
                            session = session,
                            file = file,
                            startPiece = initStartPiece,
                            endPiece = initStartPiece,
                            requiredFileLength = minOf(rangeEnd + 1L, rangeStart + 1L),
                            activeConn = activeConn,
                            timeoutMs = PRE_HEADER_PIECE_WAIT_MS
                        )
                    }

                    // Send HTTP response headers immediately so VLC's HTTP header timeout never fires
                    // while waiting for pieces (e.g. during EOF moov/Cues probes or seeks).
                    val responseHeaders = buildString {
                        if (isPartial) {
                            append("HTTP/1.1 206 Partial Content\r\n")
                            append("Content-Range: bytes $rangeStart-$rangeEnd/$totalLength\r\n")
                        } else {
                            append("HTTP/1.1 200 OK\r\n")
                        }
                        append("Content-Type: ${session.mimeType}\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Content-Length: $contentLength\r\n")
                        append("Cache-Control: no-store\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    output.write(responseHeaders.toByteArray(Charsets.ISO_8859_1))
                    output.flush()

                    streamFileRange(
                        client = client,
                        output = output,
                        session = session,
                        file = file,
                        startOffset = rangeStart,
                        endOffset = rangeEnd,
                        activeConn = activeConn
                    )
                } finally {
                    activeConnections.remove(client)
                    if (activeConnections.values.none { it.infoHash == session.infoHash }) {
                        TorrentEngineManager.clearActiveStreamPlayhead(session.infoHash)
                    }
                }
            } catch (_: SocketException) {
                // Expected when video players abort a connection to seek to a new offset
            } catch (_: java.io.IOException) {
                // Expected when client closes stream early
            } catch (t: Throwable) {
                Log.w(TAG, "Streaming bridge client handler error", t)
            }
        }
    }

    private fun streamFileRange(
        client: Socket,
        output: OutputStream,
        session: TorrentStreamSession,
        file: File,
        startOffset: Long,
        endOffset: Long,
        activeConn: ActiveStreamConnection? = null
    ) {
        val buffer = ByteArray(CHUNK_SIZE_BYTES)
        var currentPos = startOffset
        var lastPrioritizedPiece = -1
        var consecutiveEofReads = 0
        var raf: RandomAccessFile? = null

        try {
            while (currentPos <= endOffset && running.get() && !client.isClosed) {
                val remaining = (endOffset - currentPos + 1L)
                val pieceIdx = computePieceIndex(session, currentPos)
                // Clamp each read to the current piece boundary so available bytes flush to VLC
                // immediately without stalling on the next piece.
                val pieceEndInTorrent = (pieceIdx.toLong() + 1L) * session.pieceLength.toLong() - 1L
                val pieceEndFileOffset = (pieceEndInTorrent - session.fileOffsetInTorrent)
                    .coerceIn(currentPos, endOffset)
                val bytesInThisPiece = (pieceEndFileOffset - currentPos + 1L).coerceAtLeast(1L)
                val toRead = minOf(buffer.size.toLong(), remaining, bytesInThisPiece).toInt()

                if (pieceIdx != lastPrioritizedPiece) {
                    // Only prioritize ahead when upcoming pieces are not yet downloaded so reading
                    // already-cached pieces at the front doesn't flood JNI or clobber EOF probe deadlines.
                    val lookaheadPiece = minOf(session.lastPiece, pieceIdx + 2)
                    if (!TorrentEngineManager.isPieceReady(session.infoHash, pieceIdx) ||
                        !TorrentEngineManager.isPieceReady(session.infoHash, lookaheadPiece)
                    ) {
                        TorrentEngineManager.prioritizeStreamWindow(
                            infoHash = session.infoHash,
                            currentPiece = pieceIdx,
                            fileLastPiece = session.lastPiece,
                            fileFirstPiece = session.firstPiece,
                            urgentWait = !TorrentEngineManager.isPieceReady(session.infoHash, pieceIdx)
                        )
                    }
                    lastPrioritizedPiece = pieceIdx
                }

                val ready = waitForPiecesAndDiskBytes(
                    client = client,
                    session = session,
                    file = file,
                    startPiece = pieceIdx,
                    endPiece = pieceIdx,
                    requiredFileLength = currentPos + toRead,
                    activeConn = activeConn
                )
                if (!ready) {
                    return
                }

                if (raf == null) {
                    if (!file.exists()) return
                    raf = RandomAccessFile(file, "r")
                }

                raf.seek(currentPos)
                val bytesRead = raf.read(buffer, 0, toRead)
                if (bytesRead <= 0) {
                    if (!TorrentEngineManager.isTorrentActiveForStreaming(session.infoHash)) {
                        return
                    }
                    consecutiveEofReads++
                    if (consecutiveEofReads >= 25) return
                    // Reopen descriptor in case Android FUSE cached a stale file size
                    runCatching { raf?.close() }
                    raf = null
                    Thread.sleep(PIECE_POLL_MS)
                    continue
                }
                consecutiveEofReads = 0

                output.write(buffer, 0, bytesRead)
                currentPos += bytesRead
            }
            output.flush()
        } finally {
            runCatching { raf?.close() }
        }
    }

    private fun waitForPiecesAndDiskBytes(
        client: Socket,
        session: TorrentStreamSession,
        file: File,
        startPiece: Int,
        endPiece: Int,
        requiredFileLength: Long,
        activeConn: ActiveStreamConnection? = null,
        timeoutMs: Long = PIECE_WAIT_TIMEOUT_MS
    ): Boolean {
        val startMs = System.currentTimeMillis()
        val deadline = startMs + timeoutMs
        var lastReaffirmMs = 0L
        var markedWaiting = false
        try {
            while (running.get() && !client.isClosed && System.currentTimeMillis() < deadline) {
                // Check if session was unregistered (torrent deleted)
                if (!sessionsByToken.containsKey(session.token)) return false

                val piecesReady = isPieceRangeReady(session.infoHash, startPiece, endPiece)
                val diskReady = file.exists() && file.length() >= requiredFileLength
                if (piecesReady && diskReady) {
                    return true
                }

                // Abort immediately if missing pieces cannot be fetched because the torrent is paused or errored
                if (!TorrentEngineManager.isTorrentActiveForStreaming(session.infoHash)) {
                    return false
                }

                val nowMs = System.currentTimeMillis()
                if (!markedWaiting && activeConn != null) {
                    activeConn.waitingStartedAtMs.set(nowMs)
                    markedWaiting = true
                }

                // Re-affirm urgent 0ms piece deadline at most every 1.5s to avoid hammering native JNI
                if (nowMs - lastReaffirmMs >= 1_500L) {
                    lastReaffirmMs = nowMs
                    Log.d(
                        TAG,
                        "Waiting for piece $startPiece..$endPiece (piecesReady=$piecesReady, " +
                            "diskLen=${if (file.exists()) file.length() else -1L}/$requiredFileLength)"
                    )
                    TorrentEngineManager.prioritizeStreamWindow(
                        infoHash = session.infoHash,
                        currentPiece = startPiece,
                        fileLastPiece = session.lastPiece,
                        fileFirstPiece = session.firstPiece,
                        urgentWait = true
                    )
                }
                try {
                    Thread.sleep(PIECE_POLL_MS)
                } catch (_: InterruptedException) {
                    return false
                }
            }
            return false
        } finally {
            if (markedWaiting) {
                activeConn?.waitingStartedAtMs?.set(0L)
            }
        }
    }

    private fun isPieceRangeReady(infoHash: String, startPiece: Int, endPiece: Int): Boolean {
        for (p in startPiece..endPiece) {
            if (!TorrentEngineManager.isPieceReady(infoHash, p)) {
                return false
            }
        }
        return true
    }

    private fun computePieceIndex(session: TorrentStreamSession, fileByteOffset: Long): Int {
        val absoluteTorrentOffset = session.fileOffsetInTorrent + fileByteOffset.coerceAtLeast(0L)
        val rawPiece = (absoluteTorrentOffset / session.pieceLength.toLong()).toInt()
        return rawPiece.coerceIn(session.firstPiece, session.lastPiece)
    }

    private fun extractTokenFromPath(path: String): String? {
        if (!path.startsWith("/stream/")) return null
        val remainder = path.removePrefix("/stream/")
        val token = remainder.substringBefore('/').trim()
        return token.takeIf { it.length in 12..64 && it.all { ch -> ch.isLetterOrDigit() } }
    }

    private fun parseRangeHeader(header: String?, totalLength: Long): Pair<Long, Long>? {
        if (header.isNullOrBlank()) return null
        val trimmed = header.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
        val rawSpec = trimmed.substring(6).trim()
        if (rawSpec.contains(',')) return null
        val rangeSpec = rawSpec
        val dash = rangeSpec.indexOf('-')
        if (dash < 0) return null

        val startStr = rangeSpec.substring(0, dash).trim()
        val endStr = rangeSpec.substring(dash + 1).trim()

        return if (startStr.isEmpty()) {
            // Suffix range: bytes=-500
            val suffixLen = endStr.toLongOrNull() ?: return null
            if (suffixLen <= 0L) return null
            val start = (totalLength - suffixLen).coerceAtLeast(0L)
            start to (totalLength - 1L)
        } else {
            val start = startStr.toLongOrNull() ?: return null
            if (start < 0L || start >= totalLength) return null
            val end = if (endStr.isEmpty()) {
                totalLength - 1L
            } else {
                (endStr.toLongOrNull() ?: return null).coerceAtMost(totalLength - 1L)
            }
            if (end < start) return null
            start to end
        }
    }

    private fun writeSimpleResponse(output: OutputStream, statusCode: Int, reason: String) {
        val body = "$statusCode $reason\n".toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $statusCode $reason\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.ISO_8859_1))
        output.write(body)
        output.flush()
    }

    private fun generateSecureToken(): String {
        val bytes = ByteArray(12)
        secureRandom.nextBytes(bytes)
        val sb = StringBuilder(24)
        for (b in bytes) {
            sb.append(String.format(Locale.US, "%02x", b))
        }
        return sb.toString()
    }
}
