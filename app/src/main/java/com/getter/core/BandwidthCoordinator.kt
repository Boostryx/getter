package com.getter.core

object BandwidthCoordinator {

    private const val TICK_MS = 1_000L
    private const val TICK_SLACK_MS = 60L
    private const val TORRENT_SAMPLE_TTL_MS = 4_500L
    private const val CAPS_TTL_MS = 3_500L
    private const val DIRECT = "direct"
    private const val TORRENT = "torrent"

    /** One engine's combined demand: summed priority weights, measured rate and own speed limit. */
    data class Group(
        val weight: Int,
        val measuredBps: Long,
        val ownCapBps: Long = 0L
    )

    data class Caps(
        val directBps: Long,
        val torrentBps: Long,
        val balancing: Boolean
    ) {
        companion object {
            val NONE = Caps(0L, 0L, false)
        }
    }

    private data class TorrentSample(val group: Group, val atMs: Long)

    private val balancer = ShareBalancer()

    @Volatile
    private var torrentSample: TorrentSample? = null

    @Volatile
    private var caps: Caps = Caps.NONE

    @Volatile
    private var capsAtMs = 0L

    private var lastTickMs = 0L
    private var directBytesSum = 0.0
    private var directSamples = 0

    fun reportTorrent(weight: Int, measuredBps: Long, ownCapBps: Long, nowMs: Long = System.currentTimeMillis()) {
        torrentSample = if (weight > 0) {
            TorrentSample(Group(weight, measuredBps.coerceAtLeast(0L), ownCapBps.coerceAtLeast(0L)), nowMs)
        } else {
            null
        }
    }

    /**
     * Called on every direct-download fair-share tick (about every 500 ms). Rebalances at most once a
     * second, averaging the direct rate over the samples since the last rebalance because single
     * samples of a direct download swing widely. Returns true when the caps were recomputed.
     */
    @Synchronized
    fun tick(direct: Group?, hardCapBps: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (direct != null) {
            directBytesSum += direct.measuredBps.coerceAtLeast(0L).toDouble()
            directSamples++
        }
        if (lastTickMs != 0L && nowMs - lastTickMs < TICK_MS - TICK_SLACK_MS) return false
        lastTickMs = nowMs
        val directAvg = direct?.copy(measuredBps = (directBytesSum / directSamples.coerceAtLeast(1)).toLong())
        directBytesSum = 0.0
        directSamples = 0
        val torrent = torrentSample?.takeIf { nowMs - it.atMs <= TORRENT_SAMPLE_TTL_MS }?.group
        val members = ArrayList<FairShareAllocator.Input>(2)
        directAvg?.takeIf { it.weight > 0 }?.let {
            members += FairShareAllocator.Input(DIRECT, it.weight, it.measuredBps, it.ownCapBps)
        }
        torrent?.let { members += FairShareAllocator.Input(TORRENT, it.weight, it.measuredBps, it.ownCapBps) }
        val shares = balancer.tick(members, hardCapBps.coerceAtLeast(0L))
        // Without a global limit only direct downloads are held to their share. They open many
        // connections and take bandwidth aggressively, while torrents ramp slowly and back off (uTP),
        // so capping the torrent side as well only costs speed. The balancer still sees the torrent
        // rate: when torrents are limited by their swarm, direct downloads get the spare room.
        caps = if (shares.isEmpty()) {
            Caps.NONE
        } else {
            val torrentBps = if (hardCapBps > 0L) shares[TORRENT] ?: 0L else 0L
            Caps(shares[DIRECT] ?: 0L, torrentBps, true)
        }
        capsAtMs = nowMs
        return true
    }

    @Synchronized
    fun reset() {
        balancer.reset()
        caps = Caps.NONE
        capsAtMs = 0L
        lastTickMs = 0L
        directBytesSum = 0.0
        directSamples = 0
    }

    private fun liveCaps(nowMs: Long): Caps? {
        val c = caps
        return if (c.balancing && nowMs - capsAtMs <= CAPS_TTL_MS) c else null
    }

    fun directLimitKbps(globalKbps: Int, torrentsActive: Boolean, nowMs: Long = System.currentTimeMillis()): Int {
        val c = liveCaps(nowMs)
        if (c != null) return if (c.directBps > 0L) FairShareAllocator.toKbps(c.directBps) else 0
        return staticSplitKbps(globalKbps, torrentsActive)
    }

    fun torrentLimitKbps(globalKbps: Int, directActive: Boolean, nowMs: Long = System.currentTimeMillis()): Int {
        val c = liveCaps(nowMs)
        if (c != null) return if (c.torrentBps > 0L) FairShareAllocator.toKbps(c.torrentBps) else 0
        return staticSplitKbps(globalKbps, directActive)
    }

    private fun staticSplitKbps(globalKbps: Int, otherEngineActive: Boolean): Int = when {
        globalKbps <= 0 -> 0
        otherEngineActive -> (globalKbps / 2).coerceAtLeast(1)
        else -> globalKbps
    }

    /**
     * Decreases apply at once. Increases apply from [MIN_RAISE_PERCENT]: this must stay below the
     * balancer's smallest growth step, or a raise the balancer counts on would never reach the limiter
     * and the next tick would read the transfer as not filling its cap.
     */
    fun shouldApplyLimit(currentKbps: Int, targetKbps: Int): Boolean = when {
        currentKbps == targetKbps -> false
        currentKbps <= 0 || targetKbps <= 0 -> true
        targetKbps < currentKbps -> true
        else -> (targetKbps - currentKbps) * 100 >= currentKbps * MIN_RAISE_PERCENT
    }

    private const val MIN_RAISE_PERCENT = 2
}
