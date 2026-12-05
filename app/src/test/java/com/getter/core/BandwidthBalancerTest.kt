package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BandwidthBalancerTest {

    private val mb = 1024.0 * 1024.0

    /**
     * A transfer on a simulated link. [pull] is how hard it grabs a contended link (a multi-connection
     * direct download pulls far harder than a torrent). [rampBps] is how much faster it can get per
     * second: torrents speed up slowly while peers unchoke them. [noise] makes the measured rate swing
     * the way 500 ms samples of a direct download do.
     */
    private class Sim(
        val id: String,
        val weight: Int,
        var supplyBps: Double,
        val pull: Double,
        val rampBps: Double = Double.POSITIVE_INFINITY,
        val measureAlpha: Double = 1.0,
        val noise: Double = 0.0,
        var active: Boolean = true
    ) {
        var actualBps = 0.0
        var measuredBps = 0.0
        var capBps = 0L

        fun reach(): Double {
            val limit = if (capBps > 0L) minOf(supplyBps, capBps.toDouble()) else supplyBps
            return minOf(limit, actualBps + rampBps)
        }
    }

    private fun direct(weight: Int = 2, supply: Double = Double.POSITIVE_INFINITY) =
        Sim("direct", weight, supply, pull = 12.0, noise = 0.5)

    private fun torrent(id: String = "torrent", weight: Int = 2, supply: Double, pull: Double = 1.0, ramp: Double = 0.25 * mb) =
        Sim(id, weight, supply, pull, rampBps = ramp, measureAlpha = 0.35)

    private val random = Random(7)

    /** Shares the link by pull among transfers, each taking no more than it can reach. */
    private fun step(sims: List<Sim>, linkBps: Double) {
        val active = sims.filter { it.active }
        sims.filter { !it.active }.forEach { it.actualBps = 0.0; it.measuredBps = 0.0 }
        val reach = active.associateWith { it.reach().coerceAtLeast(0.0) }
        val got = HashMap<Sim, Double>()
        var left = linkBps
        val open = active.toMutableList()
        while (open.isNotEmpty() && left > 1.0) {
            val pulls = open.sumOf { it.pull }
            val done = open.filter { reach.getValue(it) - (got[it] ?: 0.0) <= left * it.pull / pulls }
            if (done.isEmpty()) {
                open.forEach { got[it] = (got[it] ?: 0.0) + left * it.pull / pulls }
                left = 0.0
            } else {
                done.forEach {
                    left -= reach.getValue(it) - (got[it] ?: 0.0)
                    got[it] = reach.getValue(it)
                }
                open.removeAll(done.toSet())
            }
        }
        for (s in active) {
            s.actualBps = got[s] ?: 0.0
            val sample = if (s.noise > 0.0) s.actualBps * (1.0 + s.noise * (random.nextDouble() * 2.0 - 1.0)) else s.actualBps
            s.measuredBps += s.measureAlpha * (sample - s.measuredBps)
        }
    }

    private fun run(
        sims: List<Sim>,
        ticks: Int,
        linkBps: (Int) -> Double,
        hardCapBps: Long = 0L,
        managed: Boolean = true,
        onTick: (Int) -> Unit = {}
    ) {
        val balancer = ShareBalancer()
        for (tick in 0 until ticks) {
            onTick(tick)
            step(sims, linkBps(tick))
            if (managed) {
                val caps = balancer.tick(
                    sims.filter { it.active }.map { FairShareAllocator.Input(it.id, it.weight, it.measuredBps.toLong(), 0L) },
                    hardCapBps
                )
                for (s in sims) s.capBps = caps[s.id] ?: 0L
            }
        }
    }

    @Test
    fun torrentStartedDuringDirectDownloadGetsItsShare() {
        val link = 8 * mb
        val unmanaged = mutableListOf<Double>()
        val d0 = direct()
        val t0 = torrent(supply = 8 * mb).apply { active = false }
        run(listOf(d0, t0), ticks = 200, linkBps = { link }, managed = false, onTick = { tick ->
            if (tick == 30) t0.active = true
            if (tick >= 60) unmanaged += t0.actualBps
        })

        val d = direct()
        val t = torrent(supply = 8 * mb).apply { active = false }
        val firstMinute = mutableListOf<Double>()
        val later = mutableListOf<Double>()
        val totals = mutableListOf<Double>()
        run(listOf(d, t), ticks = 400, linkBps = { link }, onTick = { tick ->
            if (tick == 30) t.active = true
            if (tick in 40 until 90) firstMinute += t.actualBps
            if (tick >= 90) {
                later += t.actualBps
                totals += d.actualBps + t.actualBps
            }
        })
        println(
            "late torrent: unmanaged=%.2f first minute=%.2f later=%.2f use=%.2f".format(
                unmanaged.average() / link, firstMinute.average() / link, later.average() / link, totals.average() / link
            )
        )
        assertTrue("unmanaged baseline should starve the torrent", unmanaged.average() < 0.1 * link)
        assertTrue("torrent ramp ${firstMinute.average() / link}", firstMinute.average() >= 0.35 * link)
        assertTrue("torrent share ${later.average() / link}", later.average() >= 0.44 * link)
        assertTrue("link use ${totals.average() / link}", totals.average() >= 0.9 * link)
    }

    @Test
    fun swarmLimitedTorrentDoesNotHoldBackDirectDownload() {
        val link = 10 * mb
        val d = direct()
        val t = torrent(supply = 1.5 * mb)
        val directRates = mutableListOf<Double>()
        val torrentRates = mutableListOf<Double>()
        val totals = mutableListOf<Double>()
        run(listOf(d, t), ticks = 400, linkBps = { link }, onTick = { tick ->
            if (tick >= 90) {
                directRates += d.actualBps
                torrentRates += t.actualBps
                totals += d.actualBps + t.actualBps
            }
        })
        println(
            "swarm-limited torrent: direct=%.2f torrent=%.2fMB use=%.2f".format(
                directRates.average() / link, torrentRates.average() / mb, totals.average() / link
            )
        )
        assertTrue("direct ${directRates.average() / link}", directRates.average() >= 0.75 * link)
        assertTrue("link use ${totals.average() / link}", totals.average() >= 0.9 * link)
        assertTrue("torrent ${torrentRates.average() / mb}MB", torrentRates.average() >= 1.25 * mb)
    }

    @Test
    fun deadTorrentReleasesItsShareQuickly() {
        val link = 10 * mb
        val d = direct()
        val t = torrent(supply = 0.0)
        val directRates = mutableListOf<Double>()
        run(listOf(d, t), ticks = 200, linkBps = { link }, onTick = { tick ->
            if (tick >= 40) directRates += d.actualBps
        })
        println("dead torrent: direct=%.2f".format(directRates.average() / link))
        assertTrue("direct ${directRates.average() / link}", directRates.average() >= 0.85 * link)
    }

    @Test
    fun slowServerDoesNotHoldBackAggressiveTorrent() {
        val link = 10 * mb
        val d = direct(supply = 1 * mb)
        val t = torrent(supply = 30 * mb, pull = 30.0)
        val totals = mutableListOf<Double>()
        // Both start together with no idea of the link speed, so finding it takes a while.
        run(listOf(d, t), ticks = 400, linkBps = { link }, onTick = { tick ->
            if (tick >= 150) totals += d.actualBps + t.actualBps
        })
        println("slow server: use=%.2f direct=%.2fMB".format(totals.average() / link, d.actualBps / mb))
        assertTrue("link use ${totals.average() / link}", totals.average() >= 0.9 * link)
        assertEquals(1 * mb, d.actualBps, 0.05 * mb)
    }

    @Test
    fun weightsCountEveryTransfer() {
        val link = 12 * mb
        val d = direct(weight = 2)
        val t = torrent(weight = 6, supply = 20 * mb)
        val torrentRates = mutableListOf<Double>()
        run(listOf(d, t), ticks = 400, linkBps = { link }, onTick = { tick ->
            if (tick >= 60) torrentRates += t.actualBps
        })
        println("three torrents vs one download: torrent=%.2f".format(torrentRates.average() / link))
        assertTrue("torrent share ${torrentRates.average() / link}", torrentRates.average() >= 0.65 * link)
    }

    @Test
    fun staysFairAfterTheLinkSlowsDown() {
        val d = direct()
        val t = torrent(supply = 30 * mb)
        val shares = mutableListOf<Double>()
        run(listOf(d, t), ticks = 500, linkBps = { tick -> if (tick < 150) 20 * mb else 5 * mb }, onTick = { tick ->
            if (tick >= 250) shares += t.actualBps / (d.actualBps + t.actualBps)
        })
        println("link slowdown: torrent share=%.2f".format(shares.average()))
        assertTrue("torrent share after slowdown ${shares.average()}", shares.average() >= 0.4)
    }

    @Test
    fun picksUpFasterLinkWhileBalancing() {
        val d = direct()
        val t = torrent(supply = 40 * mb, ramp = 1 * mb)
        val totals = mutableListOf<Double>()
        run(listOf(d, t), ticks = 500, linkBps = { tick -> if (tick < 150) 5 * mb else 20 * mb }, onTick = { tick ->
            if (tick >= 250) totals += d.actualBps + t.actualBps
        })
        println("link speed-up: use=%.2f".format(totals.average() / (20 * mb)))
        assertTrue("link use ${totals.average() / (20 * mb)}", totals.average() >= 0.85 * 20 * mb)
    }

    @Test
    fun globalLimitIsSplitPerTransferAndUnusedShareIsReused() {
        val cap = (2 * mb).toLong()
        val d = direct(weight = 6)
        val t = torrent(weight = 2, supply = 30 * mb)
        var directAt60 = 0.0
        var torrentAt60 = 0.0
        run(listOf(d, t), ticks = 160, linkBps = { 50 * mb }, hardCapBps = cap, onTick = { tick ->
            if (tick == 60) { directAt60 = d.actualBps; torrentAt60 = t.actualBps }
            if (tick == 80) t.supplyBps = 0.2 * mb
            if (tick > 1) assertTrue("over the global cap at $tick", d.actualBps + t.actualBps <= cap * 1.001)
        })
        println(
            "global cap: direct=%.0fKB torrent=%.0fKB, after swarm dried: direct=%.0fKB".format(
                directAt60 / 1024, torrentAt60 / 1024, d.actualBps / 1024
            )
        )
        assertEquals(cap * 0.75, directAt60, 0.08 * mb)
        assertEquals(cap * 0.25, torrentAt60, 0.08 * mb)
        assertTrue("direct did not reuse the torrent's unused share: ${d.actualBps / 1024}KB", d.actualBps >= 1.6 * mb)
    }

    @Test
    fun oneTransferAloneIsNeverLimited() {
        val balancer = ShareBalancer()
        repeat(10) {
            assertTrue(balancer.tick(listOf(FairShareAllocator.Input("a", 2, 5_000_000L, 0L)), 0L).isEmpty())
            assertTrue(balancer.tick(listOf(FairShareAllocator.Input("a", 2, 5_000_000L, 0L)), 1_000_000L).isEmpty())
        }
    }

    @Test
    fun equalPriorityTorrentsShareEvenly() {
        val link = 6 * mb
        val a = torrent("a", supply = 10 * mb, pull = 4.0)
        val b = torrent("b", supply = 10 * mb).apply { active = false }
        val c = torrent("c", supply = 10 * mb).apply { active = false }
        val sims = listOf(a, b, c)
        val unmanaged = HashMap<String, MutableList<Double>>()
        val managed = HashMap<String, MutableList<Double>>()
        for ((target, isManaged) in listOf(unmanaged to false, managed to true)) {
            sims.forEach { it.actualBps = 0.0; it.measuredBps = 0.0; it.capBps = 0L; it.active = it.id == "a" }
            run(sims, ticks = 300, linkBps = { link }, managed = isManaged, onTick = { tick ->
                if (tick == 20) b.active = true
                if (tick == 30) c.active = true
                if (tick >= 90) sims.forEach { target.getOrPut(it.id) { mutableListOf() } += it.actualBps }
            })
        }
        val fmt = { m: Map<String, List<Double>> -> sims.joinToString(" ") { "%s=%.2f".format(it.id, m.getValue(it.id).average() / link) } }
        println("three torrents: unmanaged ${fmt(unmanaged)} managed ${fmt(managed)}")
        assertTrue("unmanaged baseline should favour the first torrent", unmanaged.getValue("a").average() > 0.5 * link)
        for (s in sims) {
            val share = managed.getValue(s.id).average() / link
            assertEquals("share of ${s.id}", 1.0 / 3.0, share, 0.06)
        }
    }

    @Test
    fun higherPriorityTorrentGetsMoreUnderSessionLimit() {
        val balancer = ShareBalancer()
        var shares: Map<String, Long> = emptyMap()
        repeat(20) {
            shares = balancer.tick(
                listOf(
                    FairShareAllocator.Input("high", TransferPriority.HIGH.weight, 1_000_000L, 0L),
                    FairShareAllocator.Input("normal", TransferPriority.NORMAL.weight, 1_000_000L, 0L)
                ),
                hardCapBps = 2_000_000L
            )
        }
        assertEquals(2_000_000.0 * 2.0 / 3.0, shares.getValue("high").toDouble(), 40_000.0)
        assertEquals(2_000_000.0 / 3.0, shares.getValue("normal").toDouble(), 40_000.0)
    }

    @Test
    fun limitHysteresis() {
        assertFalse(BandwidthCoordinator.shouldApplyLimit(1000, 1000))
        assertTrue(BandwidthCoordinator.shouldApplyLimit(0, 1000))
        assertTrue(BandwidthCoordinator.shouldApplyLimit(1000, 0))
        assertTrue(BandwidthCoordinator.shouldApplyLimit(1000, 990))
        assertFalse(BandwidthCoordinator.shouldApplyLimit(1000, 1020))
        assertTrue(BandwidthCoordinator.shouldApplyLimit(1000, 1100))
    }
}
