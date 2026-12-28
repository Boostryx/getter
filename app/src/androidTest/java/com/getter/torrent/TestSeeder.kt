package com.getter.torrent

import com.getter.core.testByte
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentBuilder
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.swig.settings_pack

class TestTorrent(val info: TorrentInfo, val bytes: ByteArray, val folder: File) {
    val hash: String = info.infoHash().toHex().lowercase()
}

/**
 * A second torrent client inside the test, with its own small tracker, so torrents can be tested
 * without the internet. The torrents are private, so the engine asks only this tracker about them,
 * except for magnet links: clients never send the file list of a private torrent.
 */
class TestSeeder(private val root: File) : Closeable {
    private val session = SessionManager(false)
    private val tracker = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val port = ServerSocket(0).use { it.localPort }
    private val shared = CopyOnWriteArrayList<TestTorrent>()
    private val nextAddress = AtomicInteger()
    @Volatile private var uploadLimit = 0

    /** The announces the tracker got, as sent. */
    val announces = CopyOnWriteArrayList<String>()

    val trackerUrl = "http://127.0.0.1:${tracker.localPort}/announce"

    init {
        val settings = SettingsPack()
        // Many addresses, because a client waits a minute before it connects to the same one again.
        settings.listenInterfaces((1..ADDRESSES).joinToString(",") { "127.0.0.$it:$port" })
        settings.setEnableDht(false)
        settings.setEnableLsd(false)
        settings.setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), false)
        settings.setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), false)
        settings.setBoolean(settings_pack.bool_types.allow_multiple_connections_per_ip.swigValue(), true)
        // The library's threads take the name of the one that starts them, so a crash log shows whose they are.
        thread(name = "TestSeeder") { session.start(SessionParams(settings)) }.join()
        thread(isDaemon = true) { runTracker() }
    }

    /** Makes a torrent with generated files (path to size) and starts sharing it. */
    fun share(name: String, files: Map<String, Long>, isPrivate: Boolean = true, pieceSize: Int = 16 * 1024): TestTorrent {
        val folder = File(root, name)
        files.entries.forEachIndexed { index, (path, size) ->
            val file = File(folder, path)
            file.parentFile?.mkdirs()
            file.writeBytes(ByteArray(size.toInt()) { testByte(index + 1, it.toLong()) })
        }
        var bytes = ByteArray(0)
        // The library sometimes crashes here, while it hashes the files on threads of its own. A crash log that names
        // "TestBuilder" is that, and not the app, which never makes torrents: run the test again.
        thread(name = "TestBuilder") {
            bytes = TorrentBuilder()
                .path(folder)
                .pieceSize(pieceSize)
                .addTracker(trackerUrl)
                .setPrivate(isPrivate)
                .generate()
                .entry()
                .bencode()
        }.join()
        val info = TorrentInfo(bytes)
        session.download(info, root)
        val torrent = TestTorrent(info, bytes, folder)
        shared.add(torrent)
        repeat(100) {
            if (session.find(info.infoHash())?.status()?.isSeeding == true) return torrent.also { limitUpload(uploadLimit) }
            Thread.sleep(50)
        }
        error("The test seeder didn't start sharing")
    }

    /** Per torrent, because limits of the whole session don't count for local connections. 0 is no limit. */
    fun limitUpload(bytesPerSecond: Int) {
        uploadLimit = bytesPerSecond
        shared.forEach { session.find(it.info.infoHash())?.setUploadLimit(bytesPerSecond) }
    }

    private fun runTracker() {
        while (!tracker.isClosed) {
            val client = runCatching { tracker.accept() }.getOrNull() ?: break
            runCatching {
                client.use {
                    val input = it.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    announces.add(input.readLine().orEmpty())
                    while (input.readLine().orEmpty().isNotEmpty()) Unit
                    val address = (nextAddress.getAndIncrement() % ADDRESSES + 1).toByte()
                    val peer = byteArrayOf(127, 0, 0, address, (port shr 8).toByte(), port.toByte())
                    val body = "d8:completei1e10:incompletei0e8:intervali60e12:min intervali1e5:peers6:".toByteArray() + peer + "e".toByteArray()
                    val head = "HTTP/1.0 200 OK\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\n\r\n"
                    it.getOutputStream().write(head.toByteArray() + body)
                }
            }
        }
    }

    override fun close() {
        tracker.close()
        session.stop()
    }

    private companion object {
        const val ADDRESSES = 30
    }
}
