package com.getter.media

import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Lets FFmpeg pick what it needs out of files on the internet, while Getter does the loading, with its own cookies,
 * DNS, proxy and speed limit. Only this phone can reach it, and only with the address from [addressOf].
 */
internal class PartServer(
    private val sizes: List<Long>,
    private val connections: Int,
    private val read: suspend (file: Int, range: LongRange) -> ByteArray
) : Closeable {
    private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    private val secret = UUID.randomUUID().toString()

    /** Why something couldn't be loaded. FFmpeg only sees a file that ends early, and may be content with it. */
    @Volatile var failure: Exception? = null
        private set

    fun addressOf(file: Int): String = "http://127.0.0.1:${socket.localPort}/$secret/$file"

    fun start(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            while (true) {
                val client = try {
                    socket.accept()
                } catch (e: IOException) {
                    break
                }
                launch { client.use { answer(it) } }
            }
        }
    }

    override fun close() = socket.close()

    private suspend fun answer(client: Socket) {
        try {
            client.soTimeout = 10_000
            val lines = client.getInputStream().bufferedReader(Charsets.ISO_8859_1).let { reader ->
                generateSequence { reader.readLine()?.takeIf { it.isNotEmpty() } }.take(50).toList()
            }
            val out = client.getOutputStream()
            val file = lines.firstOrNull()?.split(' ')?.getOrNull(1)?.removePrefix("/$secret/")?.toIntOrNull()
            val size = file?.let(sizes::getOrNull)
            if (size == null) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                return
            }
            val range = lines.firstNotNullOfOrNull { rangeHeader.matchEntire(it) }?.groupValues
            val from = range?.get(1)?.toLongOrNull() ?: 0L
            val to = minOf(range?.get(2)?.toLongOrNull() ?: Long.MAX_VALUE, size - 1)
            if (from > to) {
                out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$size\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                return
            }
            out.write(
                ("HTTP/1.1 206 Partial Content\r\nAccept-Ranges: bytes\r\nContent-Range: bytes $from-$to/$size\r\n" +
                    "Content-Length: ${to - from + 1}\r\nConnection: close\r\n\r\n").toByteArray()
            )
            send(file, from, to, out)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // FFmpeg hangs up as soon as it has what it needs. Real problems are in [failure].
        }
    }

    /** Starts small, as FFmpeg often only looks at the start of a file, and then loads ahead with more connections. */
    private suspend fun send(file: Int, from: Long, to: Long, out: OutputStream) = coroutineScope {
        val ahead = ArrayDeque<Deferred<ByteArray>>()
        var next = from
        var length = FIRST_BYTES
        var most = 1
        try {
            while (true) {
                while (ahead.size < most && next <= to) {
                    val range = next..minOf(next + length - 1, to)
                    ahead += async(Dispatchers.IO) { load(file, range) }
                    next = range.last + 1
                    length = minOf(length * 2, MOST_BYTES)
                }
                val bytes = ahead.removeFirstOrNull()?.await() ?: break
                out.write(bytes)
                if (length == MOST_BYTES && most < connections) most++
            }
        } finally {
            ahead.forEach { it.cancel() }
        }
    }

    private suspend fun load(file: Int, range: LongRange): ByteArray = try {
        read(file, range)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        failure = e
        throw e
    }

    private companion object {
        const val FIRST_BYTES = 128L * 1024
        const val MOST_BYTES = 1024L * 1024
        val rangeHeader = Regex("range: *bytes=(\\d+)-(\\d*) *", RegexOption.IGNORE_CASE)
    }
}
