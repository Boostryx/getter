package com.getter.core

import android.content.Context
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URL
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
import kotlin.math.min

enum class DirectStreamKind {
    PROGRESSIVE
}

data class DirectStreamSession(
    val token: String,
    val taskId: String,
    val kind: DirectStreamKind = DirectStreamKind.PROGRESSIVE,
    val fileName: String,
    val mimeType: String,
    val finalFilePath: String,
    val videoUrl: String,
    val videoPartPath: String,
    val videoTotalBytes: Long,
    val audioUrl: String? = null,
    val audioPartPath: String? = null,
    val audioTotalBytes: Long = -1L,
    val cookies: String? = null,
    val userAgent: String? = null,
    val refererUrl: String? = null,
    val extraHeaders: Map<String, String> = emptyMap()
)

/**
 * Loopback-only (`127.0.0.1`) HTTP/1.1 streaming bridge for direct HTTP downloads that are still in progress.
 *
 * - **Direct progressive downloads (`PROGRESSIVE`):** Serves `HEAD` + full/byte-range `GET` (`206 Partial Content`)
 *   by reading already-downloaded segments directly from `.part` on disk and transparently proxying any
 *   not-yet-downloaded gaps or seeks upstream via `NetworkConnectionFactory`.
 *
 * Bytes proxied upstream are real network traffic: they are counted toward the mobile-data caps, obey the
 * Wi-Fi-only / metered rules, and are throttled by the same global and per-task speed limits as the downloader.
 */
object DirectMediaStreamServer {

    private const val TAG = "OPDirectStream"
    private const val PREFERRED_PORT = 8081
    private const val CHUNK_SIZE_BYTES = 128 * 1024
    // Bytes fetched here are *not* written into the download's .part file, so every byte may later be
    // fetched a second time by the downloader. Keep each proxied window small to bound that overlap.
    private const val UPSTREAM_SLICE_BYTES = 16L * 1024L * 1024L
    private const val DISK_HANDOFF_WAIT_MS = 220L
    // How long a read may wait for the (re-steered) segment workers before falling back to an upstream fetch.
    // Covers the scheduler's reaction (≤ ~1.4 s) plus one reconnect on a slow link.
    private const val STEERED_DISK_WAIT_MS = 5_000L

    private val lock = Any()
    private val running = AtomicBoolean(false)
    private val secureRandom = SecureRandom()

    private val sessionsByToken = ConcurrentHashMap<String, DirectStreamSession>()
    private val tokenByTaskId = ConcurrentHashMap<String, String>()
    private val activeSocketsByTask = ConcurrentHashMap<String, MutableSet<Socket>>()
    private val resolvedLengthCache = ConcurrentHashMap<String, Long>()
    private val resolvedUpstreamUrls = ConcurrentHashMap<String, String>()
    private val lastUrlRefreshAtMs = AtomicLong(0L)

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var activePort: Int = 0

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var clientExecutor: ExecutorService? = null

    @Volatile
    var appContext: Context? = null

    fun registerAndGetStreamTarget(
        context: Context,
        sessionInput: DirectStreamSession
    ): Pair<String, String>? {
        appContext = context.applicationContext
        val port = ensureStarted()
        if (port <= 0) return null

        val token = tokenByTaskId[sessionInput.taskId]
            ?: generateSecureToken().also { tokenByTaskId[sessionInput.taskId] = it }

        val session = sessionInput.copy(token = token)
        sessionsByToken[token] = session
        resolvedLengthCache.remove("${token}:video")
        resolvedLengthCache.remove("${token}:audio")

        val encodedName = runCatching {
            URLEncoder.encode(session.fileName.ifBlank { "stream" }, "UTF-8").replace("+", "%20")
        }.getOrDefault("stream")

        return "http://127.0.0.1:$port/direct/$token/$encodedName" to session.mimeType
    }

    fun unregisterTask(taskId: String) {
        val token = tokenByTaskId.remove(taskId)
        if (token != null) {
            sessionsByToken.remove(token)
            resolvedLengthCache.remove("$token:video")
            resolvedLengthCache.remove("$token:audio")
        }
        resolvedUpstreamUrls.keys.removeIf { it.startsWith("$taskId:") }
        DownloadManagerCore.clearStreamPlayhead(taskId)
        activeSocketsByTask.remove(taskId)?.let { set ->
            val snap = synchronized(set) { set.toList() }
            snap.forEach { sock -> runCatching { sock.close() } }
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
            activeSocketsByTask.values.toList().forEach { set ->
                synchronized(set) { set.toList() }.forEach { s -> runCatching { s.close() } }
            }
            activeSocketsByTask.clear()
            runCatching { clientExecutor?.shutdownNow() }
            clientExecutor = null
            sessionsByToken.clear()
            tokenByTaskId.clear()
            resolvedLengthCache.clear()
            resolvedUpstreamUrls.clear()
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
                    Log.e(TAG, "Failed to bind loopback direct stream server", err)
                }.getOrNull()
            } ?: return 0

            serverSocket = sock
            activePort = sock.localPort
            running.set(true)
            val exec = ThreadPoolExecutor(
                4,
                48,
                60L,
                TimeUnit.SECONDS,
                SynchronousQueue()
            ) { r ->
                Thread(r, "OPDirectStreamWorker").apply { isDaemon = true }
            }.apply {
                allowCoreThreadTimeOut(true)
            }
            clientExecutor = exec

            val thread = Thread({
                acceptLoop(sock, exec)
            }, "OPDirectStreamAccept").apply {
                isDaemon = true
                start()
            }
            acceptThread = thread
            Log.i(TAG, "Loopback direct streaming bridge listening on http://127.0.0.1:$activePort")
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
                    if (running.get()) Log.w(TAG, "Client setup error", t)
                }
            } catch (_: SocketException) {
                break
            } catch (t: Throwable) {
                if (running.get()) Log.w(TAG, "Accept error on direct stream bridge", t)
            }
        }
    }

    private fun trackSocket(taskId: String, socket: Socket) {
        activeSocketsByTask.computeIfAbsent(taskId) {
            java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(java.util.IdentityHashMap()))
        }.add(socket)
    }

    private fun untrackSocket(taskId: String, socket: Socket) {
        activeSocketsByTask[taskId]?.let { set ->
            set.remove(socket)
            if (set.isEmpty()) {
                activeSocketsByTask.remove(taskId, set)
                DownloadManagerCore.clearStreamPlayhead(taskId)
            }
        }
    }

    private fun handleClient(socket: Socket) {
        var trackedTaskId: String? = null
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
                val rawPath = if (rawTarget.startsWith("http://", true) || rawTarget.startsWith("https://", true)) {
                    runCatching { URL(rawTarget).path }.getOrDefault(rawTarget)
                } else {
                    rawTarget
                }

                var rangeHeader: String? = null
                while (true) {
                    val headerLine = reader.readLine() ?: break
                    if (headerLine.isEmpty()) break
                    val colon = headerLine.indexOf(':')
                    if (colon > 0) {
                        val hName = headerLine.substring(0, colon).trim()
                        val hVal = headerLine.substring(colon + 1).trim()
                        if (hName.equals("Range", ignoreCase = true)) {
                            rangeHeader = hVal
                        }
                    }
                }

                if (method != "GET" && method != "HEAD") {
                    writeSimpleResponse(output, 405, "Method Not Allowed")
                    return
                }

                when {
                    rawPath.startsWith("/direct/") -> {
                        val token = extractToken(rawPath, "/direct/") ?: run {
                            writeSimpleResponse(output, 404, "Not Found")
                            return
                        }
                        val sess = sessionsByToken[token] ?: run {
                            writeSimpleResponse(output, 404, "Stream Session Ended")
                            return
                        }
                        trackedTaskId = sess.taskId
                        trackSocket(sess.taskId, client)
                        serveHybridRangeRequest(
                            client = client,
                            output = output,
                            method = method,
                            rangeHeader = rangeHeader,
                            sessionInput = sess,
                            isAudioTrack = false
                        )
                    }
                    else -> writeSimpleResponse(output, 404, "Not Found")
                }
            } catch (_: SocketException) {
                // Normal when player seeks or closes playback
            } catch (_: java.io.IOException) {
                // Normal on early abort
            } catch (t: Throwable) {
                Log.w(TAG, "Direct stream client error", t)
            } finally {
                trackedTaskId?.let { untrackSocket(it, client) }
            }
        }
    }

    private fun serveHybridRangeRequest(
        client: Socket,
        output: OutputStream,
        method: String,
        rangeHeader: String?,
        sessionInput: DirectStreamSession,
        isAudioTrack: Boolean
    ) {
        val session = sessionsByToken[sessionInput.token] ?: sessionInput
        val finalFile = if (!isAudioTrack) File(session.finalFilePath) else null
        val completedOnDisk = finalFile != null &&
            finalFile.exists() &&
            finalFile.isFile &&
            finalFile.length() > 0L &&
            !DownloadManagerCore.isTaskIncompleteForStreaming(session.taskId)

        val partFile = File(if (isAudioTrack) session.audioPartPath.orEmpty() else session.videoPartPath)
        val trackUrl = if (isAudioTrack) session.audioUrl.orEmpty() else session.videoUrl
        val cacheKey = "${session.token}:${if (isAudioTrack) "audio" else "video"}"

        var totalLength = when {
            completedOnDisk && finalFile != null -> finalFile.length()
            isAudioTrack && session.audioTotalBytes > 0L -> session.audioTotalBytes
            !isAudioTrack && session.videoTotalBytes > 0L -> session.videoTotalBytes
            else -> resolvedLengthCache[cacheKey] ?: -1L
        }

        if (totalLength <= 0L && trackUrl.startsWith("http", true)) {
            totalLength = probeUpstreamLength(session, trackUrl)
            if (totalLength > 0L) {
                resolvedLengthCache[cacheKey] = totalLength
            }
        }

        val mime = if (isAudioTrack) "audio/mp4" else session.mimeType

        if (totalLength <= 0L) {
            if (method == "HEAD") {
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $mime\r\n")
                    append("Accept-Ranges: none\r\n")
                    append("Cache-Control: no-store\r\n")
                    append("Connection: close\r\n\r\n")
                }
                output.write(headers.toByteArray(Charsets.ISO_8859_1))
                output.flush()
                return
            }
            // Unknown length upstream stream fallback
            streamUpstreamSequential(client, output, session, trackUrl, mime, startOffset = 0L, endOffset = Long.MAX_VALUE)
            return
        }

        val parsedRange = parseRangeHeader(rangeHeader, totalLength)
        if (rangeHeader != null && parsedRange == null) {
            val headers = buildString {
                append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                append("Content-Range: bytes */$totalLength\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(headers.toByteArray(Charsets.ISO_8859_1))
            output.flush()
            return
        }

        val isPartial = parsedRange != null
        val rangeStart = parsedRange?.first ?: 0L
        val rangeEnd = parsedRange?.second ?: (totalLength - 1L)
        val contentLength = (rangeEnd - rangeStart + 1L).coerceAtLeast(0L)

        val headers = buildString {
            if (isPartial) {
                append("HTTP/1.1 206 Partial Content\r\n")
                append("Content-Range: bytes $rangeStart-$rangeEnd/$totalLength\r\n")
            } else {
                append("HTTP/1.1 200 OK\r\n")
            }
            append("Content-Type: $mime\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: $contentLength\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.ISO_8859_1))
        output.flush()

        if (method == "HEAD") return

        if (completedOnDisk && finalFile != null) {
            streamLocalFileRange(client, output, finalFile, rangeStart, rangeEnd)
            return
        }

        val buffer = ByteArray(CHUNK_SIZE_BYTES)
        var currentPos = rangeStart
        var lastReportedPlayhead = -1L
        val trackType = "MAIN"

        while (currentPos <= rangeEnd && running.get() && !client.isClosed) {
            val activeSession = sessionsByToken[session.token] ?: break
            val activeUrl = (if (isAudioTrack) activeSession.audioUrl else activeSession.videoUrl).orEmpty()
            if (lastReportedPlayhead < 0L || currentPos - lastReportedPlayhead >= 256L * 1024L || currentPos < lastReportedPlayhead) {
                lastReportedPlayhead = currentPos
                DownloadManagerCore.reportStreamPlayhead(activeSession.taskId, trackType, currentPos)
            }

            // Refresh written segment snapshot dynamically so newly downloaded segments serve from disk too
            var diskRanges = DownloadManagerCore.getWrittenRangesSnapshot(
                taskId = activeSession.taskId,
                trackType = trackType,
                stagingFile = partFile
            )
            var matchingDiskRange = diskRanges.firstOrNull { currentPos in it }
            val diskWaitMs = when {
                matchingDiskRange != null -> 0L
                // The downloader is running and moves its workers to whatever we read next (reported as the
                // playhead above): wait for those bytes to land on disk rather than fetch them twice.
                DownloadManagerCore.canSteerSegmentsToPlayhead(activeSession.taskId) -> STEERED_DISK_WAIT_MS
                // A worker is already within 512 KB of currentPos
                DownloadManagerCore.isOffsetNearActiveWriteFrontier(activeSession.taskId, trackType, currentPos) ->
                    DISK_HANDOFF_WAIT_MS
                else -> 0L
            }
            if (diskWaitMs > 0L) {
                // Playback reads from disk instead of opening a competing upstream HTTP socket.
                val waitDeadline = System.currentTimeMillis() + diskWaitMs
                while (System.currentTimeMillis() < waitDeadline && running.get() && !client.isClosed) {
                    Thread.sleep(25L)
                    diskRanges = DownloadManagerCore.getWrittenRangesSnapshot(
                        taskId = activeSession.taskId,
                        trackType = trackType,
                        stagingFile = partFile
                    )
                    matchingDiskRange = diskRanges.firstOrNull { currentPos in it }
                    if (matchingDiskRange != null) break
                    // Download was paused/stopped meanwhile: nobody is coming, fetch upstream now
                    if (diskWaitMs == STEERED_DISK_WAIT_MS &&
                        !DownloadManagerCore.canSteerSegmentsToPlayhead(activeSession.taskId)
                    ) break
                }
            }
            if (matchingDiskRange != null && partFile.exists()) {
                val diskAvailableEnd = minOf(rangeEnd, matchingDiskRange.last, partFile.length() - 1L)
                if (diskAvailableEnd >= currentPos) {
                    val served = streamLocalFileRangeSlice(
                        client = client,
                        output = output,
                        file = partFile,
                        startOffset = currentPos,
                        endOffset = diskAvailableEnd,
                        buffer = buffer
                    )
                    if (served > 0L) {
                        currentPos += served
                        continue
                    }
                }
            }

            if (!activeUrl.startsWith("http", true)) break

            // Not yet written to disk: stream continuously upstream up to the next disk range (or 64 MB window)
            val nextDiskStart = diskRanges.map { it.first }.filter { it > currentPos }.minOrNull()
            val sliceCapEnd = currentPos + UPSTREAM_SLICE_BYTES - 1L
            val fetchEnd = listOfNotNull(rangeEnd, sliceCapEnd, nextDiskStart?.minus(1L)).minOrNull() ?: rangeEnd
            if (fetchEnd < currentPos) continue

            val fetched = streamUpstreamSlice(
                client = client,
                output = output,
                session = activeSession,
                url = activeUrl,
                trackType = trackType,
                startOffset = currentPos,
                endOffset = fetchEnd,
                buffer = buffer
            )
            if (fetched <= 0L) {
                break
            }
            currentPos += fetched
        }
        runCatching { output.flush() }
    }

    private fun streamLocalFileRange(
        client: Socket,
        output: OutputStream,
        file: File,
        startOffset: Long,
        endOffset: Long
    ) {
        val buf = ByteArray(CHUNK_SIZE_BYTES)
        streamLocalFileRangeSlice(client, output, file, startOffset, endOffset, buf)
        runCatching { output.flush() }
    }

    private fun streamLocalFileRangeSlice(
        client: Socket,
        output: OutputStream,
        file: File,
        startOffset: Long,
        endOffset: Long,
        buffer: ByteArray
    ): Long {
        if (endOffset < startOffset || !file.exists()) return 0L
        var totalSent = 0L
        RandomAccessFile(file, "r").use { raf ->
            var pos = startOffset
            while (pos <= endOffset && running.get() && !client.isClosed) {
                val toRead = min(buffer.size.toLong(), endOffset - pos + 1L).toInt()
                raf.seek(pos)
                val n = raf.read(buffer, 0, toRead)
                if (n <= 0) break
                output.write(buffer, 0, n)
                pos += n
                totalSent += n
            }
        }
        return totalSent
    }

    private fun streamUpstreamSequential(
        client: Socket,
        output: OutputStream,
        session: DirectStreamSession,
        url: String,
        mime: String,
        startOffset: Long,
        endOffset: Long
    ) {
        var conn: HttpURLConnection? = null
        if (!DownloadManagerCore.isStreamUpstreamAllowed(session.taskId)) {
            writeSimpleResponse(output, 503, "Blocked by data rules (Wi-Fi only / data limit)")
            return
        }
        try {
            conn = NetworkConnectionFactory.openFollowingRedirects(
                rawUrl = url,
                method = "GET",
                rangeHeader = if (startOffset > 0L) "bytes=$startOffset-" else null,
                cookies = session.cookies,
                userAgent = session.userAgent,
                refererUrl = session.refererUrl,
                readTimeoutMs = 15_000,
                extraHeaders = session.extraHeaders
            )
            val code = conn.responseCode
            if (code !in 200..299) {
                writeSimpleResponse(output, 502, "Upstream Error ($code)")
                return
            }
            val headers = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: $mime\r\n")
                if (conn.contentLengthLong > 0L) {
                    append("Content-Length: ${conn.contentLengthLong}\r\n")
                }
                append("Accept-Ranges: none\r\n")
                append("Cache-Control: no-store\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(headers.toByteArray(Charsets.ISO_8859_1))
            output.flush()
            val buf = ByteArray(CHUNK_SIZE_BYTES)
            var sent = 0L
            conn.inputStream.use { input ->
                while (running.get() && !client.isClosed && (endOffset == Long.MAX_VALUE || sent < (endOffset - startOffset + 1L))) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    if (!DownloadManagerCore.accountStreamUpstreamBytes(session.taskId, n)) break
                    output.write(buf, 0, n)
                    sent += n
                }
            }
            output.flush()
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private class ClientAbortException(cause: java.io.IOException) : java.io.IOException(cause)

    private fun streamUpstreamSlice(
        client: Socket,
        output: OutputStream,
        session: DirectStreamSession,
        url: String,
        trackType: String,
        startOffset: Long,
        endOffset: Long,
        buffer: ByteArray
    ): Long {
        var attemptUrl = url
        var activeSess = session
        var totalSent = 0L
        var refreshedUrlAlready = false
        val cacheKey = "${activeSess.taskId}:$trackType"

        for (attempt in 0..3) {
            if (!running.get() || client.isClosed) break
            val reqStart = startOffset + totalSent
            if (reqStart > endOffset) break
            // Honour Wi-Fi-only / metered / daily-cap rules: do not proxy bytes over a blocked network
            if (!DownloadManagerCore.isStreamUpstreamAllowed(activeSess.taskId)) break

            val targetConnectUrl = resolvedUpstreamUrls[cacheKey] ?: attemptUrl
            var conn: HttpURLConnection? = null
            try {
                conn = NetworkConnectionFactory.openFollowingRedirects(
                    rawUrl = targetConnectUrl,
                    method = "GET",
                    rangeHeader = "bytes=$reqStart-$endOffset",
                    cookies = activeSess.cookies,
                    userAgent = activeSess.userAgent,
                    refererUrl = activeSess.refererUrl,
                    readTimeoutMs = 18_000,
                    extraHeaders = activeSess.extraHeaders
                )
                val code = conn.responseCode
                if ((code == 401 || code == 403 || code == 404 || code == 410) && targetConnectUrl != attemptUrl) {
                    // Cached redirect URL may have expired; fall back to canonical URL immediately
                    resolvedUpstreamUrls.remove(cacheKey)
                    continue
                }
                if ((code == 401 || code == 403 || code == 410) && !refreshedUrlAlready) {
                    refreshedUrlAlready = true
                    resolvedUpstreamUrls.remove(cacheKey)
                    val now = System.currentTimeMillis()
                    if (now - lastUrlRefreshAtMs.get() >= 2_500L) {
                        lastUrlRefreshAtMs.set(now)
                        val refreshed = DownloadManagerCore.refreshSessionUrlsForStreaming(activeSess.taskId)
                        if (refreshed != null) {
                            sessionsByToken[activeSess.token] = refreshed.copy(token = activeSess.token)
                            activeSess = refreshed.copy(token = activeSess.token)
                            attemptUrl = if (trackType == "AUDIO" && activeSess.audioUrl != null) {
                                activeSess.audioUrl!!
                            } else {
                                activeSess.videoUrl
                            }
                            continue
                        }
                    }
                    break
                }
                if (code == 429 || code == HttpURLConnection.HTTP_UNAVAILABLE) {
                    resolvedUpstreamUrls.remove(cacheKey)
                    Thread.sleep((250L * (attempt + 1)).coerceAtMost(1_000L))
                    continue
                }
                if (code !in 200..299) break

                val finalUrl = NetworkConnectionFactory.finalUrlOf(conn)
                if (!finalUrl.isNullOrBlank() && finalUrl != targetConnectUrl) {
                    resolvedUpstreamUrls[cacheKey] = finalUrl
                }

                val expectedMax = (endOffset - reqStart + 1L).coerceAtLeast(1L)
                var readInConn = 0L
                var lastLoopPlayheadReport = startOffset + totalSent
                var dataLimitHit = false
                conn.inputStream.use { input ->
                    while (readInConn < expectedMax && running.get() && !client.isClosed) {
                        val toRead = min(buffer.size.toLong(), expectedMax - readInConn).toInt()
                        val n = input.read(buffer, 0, toRead)
                        if (n <= 0) break
                        // Upstream bytes are real network traffic: count them toward mobile data caps and
                        // apply the speed limits, and stop as soon as a cap is reached.
                        if (!DownloadManagerCore.accountStreamUpstreamBytes(activeSess.taskId, n)) {
                            dataLimitHit = true
                            break
                        }
                        try {
                            output.write(buffer, 0, n)
                        } catch (clientWriteErr: java.io.IOException) {
                            throw ClientAbortException(clientWriteErr)
                        }
                        readInConn += n
                        totalSent += n
                        val curPlayPos = startOffset + totalSent
                        if (curPlayPos - lastLoopPlayheadReport >= 512L * 1024L) {
                            lastLoopPlayheadReport = curPlayPos
                            DownloadManagerCore.reportStreamPlayhead(activeSess.taskId, trackType, curPlayPos)
                        }
                    }
                }
                if (dataLimitHit || startOffset + totalSent > endOffset || readInConn == 0L) {
                    break
                }
            } catch (clientAbort: ClientAbortException) {
                throw clientAbort
            } catch (_: java.io.IOException) {
                if (client.isClosed || !running.get()) break
                resolvedUpstreamUrls.remove(cacheKey)
                runCatching { Thread.sleep(200L) }
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return totalSent
    }

    private fun probeUpstreamLength(session: DirectStreamSession, url: String): Long {
        var conn: HttpURLConnection? = null
        return runCatching {
            conn = NetworkConnectionFactory.openFollowingRedirects(
                rawUrl = url,
                method = "GET",
                rangeHeader = "bytes=0-0",
                cookies = session.cookies,
                userAgent = session.userAgent,
                refererUrl = session.refererUrl,
                readTimeoutMs = 10_000,
                extraHeaders = session.extraHeaders
            )
            val cr = conn?.getHeaderField("Content-Range")?.trim()
            val fromCr = cr?.substringAfterLast('/')?.trim()?.toLongOrNull()
            when {
                fromCr != null && fromCr > 0L -> fromCr
                (conn?.contentLengthLong ?: -1L) > 0L -> conn!!.contentLengthLong
                else -> -1L
            }
        }.getOrDefault(-1L).also {
            runCatching { conn?.disconnect() }
        }
    }

    private fun extractToken(path: String, prefix: String): String? {
        if (!path.startsWith(prefix)) return null
        val token = path.removePrefix(prefix).substringBefore('/').trim()
        return token.takeIf { isValidToken(it) }
    }

    private fun isValidToken(token: String): Boolean {
        return token.length in 12..64 && token.all { it.isLetterOrDigit() }
    }

    private fun parseRangeHeader(header: String?, totalLength: Long): Pair<Long, Long>? {
        if (header.isNullOrBlank()) return null
        val trimmed = header.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
        val spec = trimmed.substring(6).trim()
        if (spec.contains(',')) return null
        val dash = spec.indexOf('-')
        if (dash < 0) return null

        val startStr = spec.substring(0, dash).trim()
        val endStr = spec.substring(dash + 1).trim()
        return if (startStr.isEmpty()) {
            val suffix = endStr.toLongOrNull() ?: return null
            if (suffix <= 0L) return null
            (totalLength - suffix).coerceAtLeast(0L) to (totalLength - 1L)
        } else {
            val start = startStr.toLongOrNull() ?: return null
            if (start < 0L || start >= totalLength) return null
            val end = if (endStr.isEmpty()) totalLength - 1L else (endStr.toLongOrNull() ?: return null).coerceAtMost(totalLength - 1L)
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
