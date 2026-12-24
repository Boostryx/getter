package com.getter.browser

import android.content.Context
import android.os.SystemClock
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Receives blob: downloads that the page script reads out in pieces, and holds the temporary files
 * for data: and blob: downloads until they are handed to the download manager.
 *
 * Every blob transfer starts from a real download event in the browser, which creates a session
 * with a random one-time token. The page script must quote that token; pieces for an unknown,
 * finished or out-of-order token are refused, so a page can't write files on its own.
 */
class WebFileSaver(context: Context) {

    enum class State { AWAITING_META, AWAITING_CONFIRM, RECEIVING }

    class BlobSession internal constructor(
        val token: String,
        val tabId: String,
        val sourceUrl: String,
        val pageUrl: String,
        val nameHint: String?,
        val mimeHint: String?
    ) {
        @Volatile var state: State = State.AWAITING_META
            internal set
        @Volatile var expectedSize: Long = -1L
            internal set
        @Volatile var fileName: String = ""
            internal set
        @Volatile var mimeType: String = ""
            internal set
        @Volatile var lastActivityMs: Long = SystemClock.elapsedRealtime()
            internal set
        internal var file: File? = null
        internal var out: OutputStream? = null
        internal var received: Long = 0L
        internal var nextIndex: Int = 0
    }

    data class FinishedBlob(val session: BlobSession, val file: File)

    private val appContext = context.applicationContext
    private val sessions = ConcurrentHashMap<String, BlobSession>()

    private val stagingDir: File
        get() = File(appContext.cacheDir, STAGING_DIR).apply { mkdirs() }

    fun newStagingFile(): File = File(stagingDir, "web-${UUID.randomUUID()}.tmp")

    fun hasSpaceFor(bytes: Long): Boolean {
        val needed = bytes.coerceAtLeast(0L) + SPACE_MARGIN_BYTES
        return stagingDir.usableSpace >= needed
    }

    fun newBlobSession(tabId: String, sourceUrl: String, pageUrl: String, nameHint: String?, mimeHint: String?): BlobSession {
        val session = BlobSession(UUID.randomUUID().toString(), tabId, sourceUrl, pageUrl, nameHint, mimeHint)
        sessions[session.token] = session
        return session
    }

    /** The page found the blob. Returns the session, now waiting for the user's Save/Cancel. */
    fun onMeta(token: String?, tabId: String, size: Long, type: String, pageName: String): BlobSession? {
        val session = sessions[token ?: return null] ?: return null
        synchronized(session) {
            if (session.tabId != tabId || session.state != State.AWAITING_META) return null
            if (size < 0L || size > MAX_BLOB_BYTES) {
                discard(session)
                return null
            }
            val mime = type.substringBefore(';').trim().ifBlank { session.mimeHint.orEmpty() }
                .ifBlank { DataUriParser.FALLBACK_MIME }
            session.mimeType = mime
            session.expectedSize = size
            session.fileName = WebFileNames.chooseName(pageName, session.nameHint, mimeType = mime)
            session.state = State.AWAITING_CONFIRM
            session.lastActivityMs = SystemClock.elapsedRealtime()
        }
        return session
    }

    /** The user tapped Save: opens the temporary file. Throws when it can't (no space, I/O error). */
    fun startReceiving(token: String) {
        val session = sessions[token] ?: throw IOException("Download expired")
        synchronized(session) {
            if (session.state != State.AWAITING_CONFIRM) throw IOException("Download expired")
            if (!hasSpaceFor(session.expectedSize)) {
                discard(session)
                throw IOException("Not enough storage space available")
            }
            val file = newStagingFile()
            session.file = file
            session.out = BufferedOutputStream(FileOutputStream(file), 256 * 1024)
            session.state = State.RECEIVING
            session.lastActivityMs = SystemClock.elapsedRealtime()
        }
    }

    /** One base64 piece from the page. Returns false to stop the page from sending more. */
    fun onChunk(token: String?, tabId: String, index: Int, base64: String?): Boolean {
        val session = sessions[token ?: return false] ?: return false
        synchronized(session) {
            if (session.tabId != tabId || session.state != State.RECEIVING || index != session.nextIndex) {
                discard(session)
                return false
            }
            return try {
                val bytes = Base64.getDecoder().decode(base64.orEmpty())
                if (session.received + bytes.size > session.expectedSize) throw IOException("More data than announced")
                session.out?.write(bytes) ?: throw IOException("Closed")
                session.received += bytes.size
                session.nextIndex++
                session.lastActivityMs = SystemClock.elapsedRealtime()
                true
            } catch (_: Exception) {
                discard(session)
                false
            }
        }
    }

    /** The page sent everything. Returns the finished file, or null if it didn't add up. */
    fun finish(token: String?, tabId: String): FinishedBlob? {
        val session = sessions[token ?: return null] ?: return null
        synchronized(session) {
            if (session.tabId != tabId || session.state != State.RECEIVING) return null
            val file = session.file
            val closed = runCatching { session.out?.close() }.isSuccess
            session.out = null
            sessions.remove(session.token)
            if (!closed || file == null || session.received != session.expectedSize) {
                file?.delete()
                return null
            }
            return FinishedBlob(session, file)
        }
    }

    /** Ends a session and deletes its file. Returns true if there was one to end. */
    fun abort(token: String?, tabId: String? = null): Boolean {
        val session = sessions[token ?: return false] ?: return false
        if (tabId != null && session.tabId != tabId) return false
        synchronized(session) { discard(session) }
        return true
    }

    /** Ends transfers that stopped (page closed or navigated away). Returns the ones that were receiving. */
    fun abortIdle(nowMs: Long = SystemClock.elapsedRealtime()): List<BlobSession> {
        val ended = mutableListOf<BlobSession>()
        sessions.values.forEach { session ->
            val limit = when (session.state) {
                State.AWAITING_META -> META_TIMEOUT_MS
                State.RECEIVING -> RECEIVE_IDLE_TIMEOUT_MS
                State.AWAITING_CONFIRM -> return@forEach // the Save prompt decides
            }
            if (nowMs - session.lastActivityMs > limit) {
                synchronized(session) { discard(session) }
                if (session.state == State.RECEIVING) ended += session
            }
        }
        return ended
    }

    fun abortAll() {
        sessions.values.forEach { session -> synchronized(session) { discard(session) } }
    }

    /** Deletes temporary files left behind by a crash or a killed process. */
    fun deleteStaleStagingFiles(maxAgeMs: Long = 60 * 60 * 1000L) {
        val now = System.currentTimeMillis()
        val active = sessions.values.mapNotNull { it.file?.absolutePath }.toSet()
        stagingDir.listFiles()?.forEach { f ->
            if (f.absolutePath !in active && now - f.lastModified() > maxAgeMs) f.delete()
        }
    }

    private fun discard(session: BlobSession) {
        sessions.remove(session.token)
        runCatching { session.out?.close() }
        session.out = null
        session.file?.delete()
        session.file = null
    }

    companion object {
        const val CHUNK_BYTES = 512 * 1024
        private const val STAGING_DIR = "web-downloads"
        private const val SPACE_MARGIN_BYTES = 32L * 1024 * 1024
        private const val MAX_BLOB_BYTES = 8L * 1024 * 1024 * 1024
        private const val META_TIMEOUT_MS = 60_000L
        private const val RECEIVE_IDLE_TIMEOUT_MS = 45_000L
    }
}
