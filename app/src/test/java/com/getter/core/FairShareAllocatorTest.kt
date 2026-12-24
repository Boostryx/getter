package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FairShareAllocatorTest {

    private class SimTask(
        val id: String,
        val priority: TransferPriority,
        val connections: Int,
        var serverLimitBps: Double = Double.POSITIVE_INFINITY,
        val ownCapBps: Long = 0L
    ) {
        var rateBps = 0.0
    }

    private val mb = 1024.0 * 1024.0

    private fun simulateLink(tasks: List<SimTask>, shares: Map<String, Long>, linkBps: Double, globalCapBps: Double) {
        val capacity = minOf(linkBps, globalCapBps)
        val limit = tasks.associate { t ->
            var l = t.serverLimitBps
            shares[t.id]?.let { l = minOf(l, it.toDouble()) }
            if (t.ownCapBps > 0) l = minOf(l, t.ownCapBps.toDouble())
            t.id to l
        }
        val open = tasks.toMutableList()
        var remaining = capacity
        tasks.forEach { it.rateBps = 0.0 }
        while (open.isNotEmpty() && remaining > 1.0) {
            val conn = open.sumOf { it.connections }.toDouble()
            val done = open.filter { limit.getValue(it.id) <= remaining * it.connections / conn }
            if (done.isEmpty()) {
                open.forEach { it.rateBps = remaining * it.connections / conn }
                break
            }
            done.forEach { it.rateBps = limit.getValue(it.id); remaining -= it.rateBps }
            open.removeAll(done.toSet())
        }
    }

    private fun run(
        tasks: List<SimTask>,
        ticks: Int,
        linkBps: (Int) -> Double,
        globalCapBps: Double = Double.POSITIVE_INFINITY,
        onTick: (Int) -> Unit = {}
    ) {
        val allocator = FairShareAllocator()
        var shares: Map<String, Long> = emptyMap()
        for (tick in 0 until ticks) {
            onTick(tick)
            simulateLink(tasks, shares, linkBps(tick), globalCapBps)
            shares = allocator.allocate(
                tasks.map { FairShareAllocator.Input(it.id, it.priority.weight, it.rateBps.toLong(), it.ownCapBps) },
                hardCapacityBps = if (globalCapBps.isInfinite()) 0L else globalCapBps.toLong()
            )
        }
    }

    @Test
    fun equalPriorityGetsEqualShareRegardlessOfConnectionCount() {
        val a = SimTask("a", TransferPriority.NORMAL, connections = 16)
        val b = SimTask("b", TransferPriority.NORMAL, connections = 1)
        val link = 10 * mb
        val ratios = mutableListOf<Double>()
        val totals = mutableListOf<Double>()
        run(listOf(a, b), ticks = 80, linkBps = { link }, onTick = { t ->
            if (t >= 40) { ratios += a.rateBps / b.rateBps; totals += a.rateBps + b.rateBps }
        })
        val avgRatio = ratios.average()
        println("equal: ratio=%.2f use=%.2f".format(avgRatio, totals.average() / link))
        assertTrue("ratio a/b was $avgRatio (unmanaged TCP would be 16)", avgRatio in 0.75..1.35)
        assertTrue("link use ${totals.average() / link}", totals.average() >= 0.85 * link)
    }

    @Test
    fun highGetsAboutTwiceNormal() {
        val hi = SimTask("hi", TransferPriority.HIGH, connections = 2)
        val no = SimTask("no", TransferPriority.NORMAL, connections = 8)
        val link = 20 * mb
        val ratios = mutableListOf<Double>()
        val totals = mutableListOf<Double>()
        run(listOf(hi, no), ticks = 80, linkBps = { link }, onTick = { t ->
            if (t >= 40) { ratios += hi.rateBps / no.rateBps; totals += hi.rateBps + no.rateBps }
        })
        println("high/normal: ratio=%.2f use=%.2f".format(ratios.average(), totals.average() / link))
        assertTrue("ratio high/normal was ${ratios.average()}", ratios.average() in 1.6..2.6)
        assertTrue("link use ${totals.average() / link}", totals.average() >= 0.85 * link)
    }

    @Test
    fun slowServerLeavesItsShareToOthers() {
        val hi = SimTask("hi", TransferPriority.NORMAL, connections = 4)
        val slow = SimTask("slow", TransferPriority.HIGH, connections = 4, serverLimitBps = 1 * mb)
        val link = 10 * mb
        val totals = mutableListOf<Double>()
        run(listOf(hi, slow), ticks = 60, linkBps = { link }, onTick = { t ->
            if (t >= 30) totals += hi.rateBps + slow.rateBps
        })
        assertTrue("link use ${totals.average() / link}", totals.average() >= 0.85 * link)
        println("slow server: use=%.2f slow=%.2fMB".format(totals.average() / link, slow.rateBps / mb))
        assertEquals(1 * mb, slow.rateBps, 0.05 * mb)
    }

    @Test
    fun globalLimitIsSplitByWeight() {
        val hi = SimTask("hi", TransferPriority.HIGH, connections = 1)
        val no = SimTask("no", TransferPriority.NORMAL, connections = 4)
        val lo = SimTask("lo", TransferPriority.LOW, connections = 8)
        val cap = 2 * mb
        run(listOf(hi, no, lo), ticks = 20, linkBps = { 50 * mb }, globalCapBps = cap)
        val total = hi.rateBps + no.rateBps + lo.rateBps
        println("global cap: hi=%.0fKB no=%.0fKB lo=%.0fKB".format(hi.rateBps / 1024, no.rateBps / 1024, lo.rateBps / 1024))
        assertTrue("total $total exceeds cap", total <= cap * 1.001)
        assertEquals(cap * 4 / 7, hi.rateBps, 0.05 * mb)
        assertEquals(cap * 2 / 7, no.rateBps, 0.05 * mb)
        assertEquals(cap * 1 / 7, lo.rateBps, 0.05 * mb)
    }

    @Test
    fun ownCapIsHonouredAndTheRestIsShared() {
        val capped = SimTask("capped", TransferPriority.HIGH, connections = 8, ownCapBps = (512 * 1024).toLong())
        val other = SimTask("other", TransferPriority.LOW, connections = 1)
        val link = 8 * mb
        val totals = mutableListOf<Double>()
        run(listOf(capped, other), ticks = 60, linkBps = { link }, onTick = { t ->
            if (t >= 30) totals += capped.rateBps + other.rateBps
        })
        println("own cap: capped=%.0fKB use=%.2f".format(capped.rateBps / 1024, totals.average() / link))
        assertTrue(capped.rateBps <= 512 * 1024 + 1)
        assertTrue("link use ${totals.average() / link}", totals.average() >= 0.85 * link)
    }

    @Test
    fun reachesFullSpeedQuicklyWhenServerSpeedsUp() {
        val a = SimTask("a", TransferPriority.NORMAL, connections = 8, serverLimitBps = 1 * mb)
        val b = SimTask("b", TransferPriority.NORMAL, connections = 8, serverLimitBps = 1 * mb)
        val link = 40 * mb
        var reachedAt = -1
        run(listOf(a, b), ticks = 80, linkBps = { link }, onTick = { t ->
            if (t == 30) { a.serverLimitBps = Double.POSITIVE_INFINITY; b.serverLimitBps = Double.POSITIVE_INFINITY }
            if (t > 30 && reachedAt < 0 && a.rateBps + b.rateBps >= 0.85 * link) reachedAt = t
        })
        println("speed-up: reached 85% after ${reachedAt - 30} ticks")
        assertTrue("never reached 85% of the link", reachedAt > 0)
        assertTrue("took ${reachedAt - 30} ticks", reachedAt - 30 <= 20)
    }

    @Test
    fun staysFairAfterTheLinkSlowsDown() {
        val a = SimTask("a", TransferPriority.NORMAL, connections = 16)
        val b = SimTask("b", TransferPriority.NORMAL, connections = 1)
        val ratios = mutableListOf<Double>()
        run(listOf(a, b), ticks = 140, linkBps = { t -> if (t < 60) 20 * mb else 4 * mb }, onTick = { t ->
            if (t >= 100) ratios += a.rateBps / b.rateBps
        })
        println("slowdown: ratio=%.2f".format(ratios.average()))
        assertTrue("ratio a/b after slowdown was ${ratios.average()}", ratios.average() in 0.75..1.35)
    }

    @Test
    fun singleDownloadIsNeverLimited() {
        val allocator = FairShareAllocator()
        val shares = allocator.allocate(
            listOf(FairShareAllocator.Input("only", TransferPriority.LOW.weight, 5_000_000L, 0L)),
            hardCapacityBps = 0L
        )
        assertTrue(shares.isEmpty())
    }

    @Test
    fun noLimitsBeforeAnythingIsMeasured() {
        val allocator = FairShareAllocator()
        val shares = allocator.allocate(
            listOf(
                FairShareAllocator.Input("a", 2, 0L, 0L),
                FairShareAllocator.Input("b", 2, 0L, 0L)
            ),
            hardCapacityBps = 0L
        )
        assertTrue(shares.isEmpty())
    }

    @Test
    fun aStalledDownloadDoesNotHoldBackAHealthyOne() {
        val healthy = SimTask("healthy", TransferPriority.NORMAL, 16)
        val stalled = SimTask("stalled", TransferPriority.NORMAL, 16)
        run(listOf(healthy, stalled), ticks = 80, linkBps = { 6 * mb }, onTick = { tick ->
            // A few bytes now and then, as from a server that keeps dead connections open.
            if (tick == 20) stalled.serverLimitBps = 4.0
        })
        assertTrue("healthy got ${healthy.rateBps}", healthy.rateBps > 5 * mb)
    }

    @Test
    fun speedComesBackAfterADipToTheMinimum() {
        val fast = SimTask("fast", TransferPriority.NORMAL, 16)
        val slow = SimTask("slow", TransferPriority.NORMAL, 16)
        run(listOf(fast, slow), ticks = 140, linkBps = { if (it in 20..59) 20_000.0 else 6 * mb }, onTick = { tick ->
            // Slow, but moving: it keeps its place in the split.
            if (tick == 20) slow.serverLimitBps = 5.0 * 1024.0
        })
        assertTrue("fast got ${fast.rateBps}", fast.rateBps > 5 * mb)
        assertTrue("slow got ${slow.rateBps}", slow.rateBps > 4.0 * 1024.0)
    }

    @Test
    fun aStalledDownloadGetsItsShareAgainWhenItRecovers() {
        val a = SimTask("a", TransferPriority.NORMAL, 16)
        val b = SimTask("b", TransferPriority.NORMAL, 16)
        run(listOf(a, b), ticks = 120, linkBps = { 6 * mb }, onTick = { tick ->
            b.serverLimitBps = if (tick in 20..59) 4.0 else Double.POSITIVE_INFINITY
        })
        assertEquals(1.0, a.rateBps / b.rateBps, 0.25)
    }
}
