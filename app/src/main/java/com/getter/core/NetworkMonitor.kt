package com.getter.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException
import kotlin.math.min
import kotlin.random.Random

data class NetworkSnapshot(
    val isConnected: Boolean = true,
    val isWifi: Boolean = false,
    val isCellular: Boolean = false,
    val isEthernet: Boolean = false,
    val isMetered: Boolean = false,
    val networkGeneration: Long = 0L
) {
    val transportLabel: String
        get() = when {
            !isConnected -> "Offline"
            isWifi -> if (isMetered) "Metered Wi-Fi" else "Wi-Fi"
            isEthernet -> "Ethernet"
            isCellular -> "Mobile Data"
            else -> "Online"
        }
}

/**
 * Live Android network intelligence monitor.
 * Tracks Wi-Fi <-> Cellular transitions, metered status, and dead-zone drops in real time
 * using ConnectivityManager.registerDefaultNetworkCallback without polling overhead.
 */
object NetworkMonitor {

    private val initialized = AtomicBoolean(false)
    private val generationCounter = AtomicLong(0L)

    @Volatile
    private var appContext: Context? = null

    private val _networkState = MutableStateFlow(NetworkSnapshot())
    val networkState: StateFlow<NetworkSnapshot> = _networkState.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!initialized.compareAndSet(false, true)) return

        refreshSnapshot(ctx, bumpGeneration = false)

        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    refreshSnapshot(ctx, bumpGeneration = true)
                }

                override fun onLost(network: Network) {
                    refreshSnapshot(ctx, bumpGeneration = true)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    val prev = _networkState.value
                    val next = buildSnapshotFromCapabilities(cm, networkCapabilities, prev.networkGeneration)
                    val transportChanged = prev.isWifi != next.isWifi ||
                        prev.isCellular != next.isCellular ||
                        prev.isConnected != next.isConnected
                    val updated = if (transportChanged) {
                        next.copy(networkGeneration = generationCounter.incrementAndGet())
                    } else {
                        next
                    }
                    _networkState.value = updated
                }
            })
        }
    }

    fun currentSnapshot(context: Context? = null): NetworkSnapshot {
        val ctx = context?.applicationContext ?: appContext
        if (ctx != null) {
            return refreshSnapshot(ctx, bumpGeneration = false)
        }
        return _networkState.value
    }

    fun refreshSnapshot(context: Context, bumpGeneration: Boolean = false): NetworkSnapshot {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            val fallback = NetworkSnapshot(isConnected = true)
            _networkState.value = fallback
            return fallback
        }

        val activeNetwork = runCatching { cm.activeNetwork }.getOrNull()
        val caps = activeNetwork?.let { runCatching { cm.getNetworkCapabilities(it) }.getOrNull() }
        val gen = if (bumpGeneration) generationCounter.incrementAndGet() else generationCounter.get()
        val snap = buildSnapshotFromCapabilities(cm, caps, gen)
        _networkState.value = snap
        return snap
    }

    private fun buildSnapshotFromCapabilities(
        cm: ConnectivityManager,
        caps: NetworkCapabilities?,
        generation: Long
    ): NetworkSnapshot {
        if (caps == null) {
            return NetworkSnapshot(
                isConnected = false,
                isWifi = false,
                isCellular = false,
                isEthernet = false,
                isMetered = false,
                networkGeneration = generation
            )
        }
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        val isCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val isEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val notMeteredCap = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val isMetered = when {
            notMeteredCap -> false
            isCellular -> true
            else -> runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
        }

        return NetworkSnapshot(
            isConnected = hasInternet,
            isWifi = isWifi,
            isCellular = isCellular,
            isEthernet = isEthernet,
            isMetered = isMetered,
            networkGeneration = generation
        )
    }

    /**
     * Suspends cleanly without busy-looping until connectivity is restored or [timeoutMs] expires.
     * Returns true if connected, false if timed out while still offline.
     */
    suspend fun awaitConnectivity(timeoutMs: Long): Boolean {
        val ctx = appContext
        if (ctx != null && refreshSnapshot(ctx, bumpGeneration = false).isConnected) {
            return true
        }
        if (_networkState.value.isConnected) return true

        val recovered = withTimeoutOrNull(timeoutMs.coerceAtLeast(500L)) {
            _networkState.first { it.isConnected }
            true
        } ?: false

        if (recovered) return true
        return ctx?.let { refreshSnapshot(it, bumpGeneration = false).isConnected } ?: _networkState.value.isConnected
    }

    /**
     * Exponential backoff with jitter for flaky mobile/Wi-Fi handoffs and dead zones.
     * Attempt 1 -> ~1.2s..1.9s, Attempt 2 -> ~2.4s..3.2s, Attempt 3 -> ~4.8s..5.8s, capped at [maxMs].
     */
    fun computeBackoffWithJitterMs(
        attempt: Int,
        baseMs: Long = 1_200L,
        maxMs: Long = 20_000L
    ): Long {
        val safeAttempt = attempt.coerceIn(1, 10)
        val shift = (safeAttempt - 1).coerceAtMost(5)
        val exponential = min(maxMs, baseMs * (1L shl shift))
        val jitterBound = (exponential / 3L).coerceIn(250L, 2_500L)
        val jitter = Random.nextLong(0L, jitterBound)
        return min(maxMs, exponential + jitter)
    }

    /**
     * Distinguishes transient connection drops, carrier handoffs, and server hiccups from fatal errors.
     */
    /**
     * Local storage failures (device full, read-only or vanished storage). They arrive as IOExceptions
     * just like dropped connections, but retrying or "auto-resuming" them can never succeed.
     */
    fun isLocalStorageError(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 6) {
            val msg = current.message?.lowercase(Locale.ROOT).orEmpty()
            if (msg.contains("enospc") ||
                msg.contains("no space left") ||
                msg.contains("not enough storage space") ||
                msg.contains("edquot") ||
                msg.contains("disk quota exceeded") ||
                msg.contains("erofs") ||
                msg.contains("read-only file system") ||
                msg.contains("efbig") ||
                msg.contains("file too large")
            ) {
                return true
            }
            // RandomAccessFile/FileOutputStream open failures ("…: open failed: EACCES/ENOENT …").
            // HttpURLConnection's 404 FileNotFoundException carries just the URL, so it never matches.
            if (current is java.io.FileNotFoundException && msg.contains("open failed")) return true
            val next = current.cause
            current = if (next === current) null else next
            depth++
        }
        return false
    }

    fun isTransientNetworkError(error: Throwable): Boolean {
        if (error is ExpiredDownloadUrlException) return false
        if (isLocalStorageError(error)) return false
        if (error is UnknownHostException ||
            error is SocketTimeoutException ||
            error is SocketException ||
            error is ConnectException ||
            error is NoRouteToHostException ||
            error is EOFException ||
            error is InterruptedIOException ||
            error is SSLException
        ) {
            return true
        }

        val msg = error.message?.lowercase(Locale.ROOT).orEmpty()
        if (msg.contains("timed out") ||
            msg.contains("timeout") ||
            msg.contains("connection reset") ||
            msg.contains("connection abort") ||
            msg.contains("broken pipe") ||
            msg.contains("network is unreachable") ||
            msg.contains("software caused connection abort") ||
            msg.contains("unexpected end of stream") ||
            msg.contains("unable to resolve host") ||
            msg.contains("eai_nodata") ||
            msg.contains("enetunreach") ||
            msg.contains("econnreset") ||
            msg.contains("slice ended early") ||
            msg.contains("ended early") ||
            msg.contains("http 429") ||
            msg.contains("http 500") ||
            msg.contains("http 502") ||
            msg.contains("http 503") ||
            msg.contains("http 504")
        ) {
            return true
        }

        if (error is IOException) return true
        val cause = error.cause
        return cause != null && cause !== error && isTransientNetworkError(cause)
    }
}
