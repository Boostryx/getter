package com.getter.core

import kotlin.math.max
import kotlin.math.min

enum class TransferPriority(val code: Int, private val labelSource: String, val weight: Int) {
    LOW(0, "Low", 1),
    NORMAL(1, "Normal", 2),
    HIGH(2, "High", 4);

    val label: String get() = tr(labelSource)

    companion object {
        fun fromCode(code: Int?): TransferPriority = when (code) {
            2 -> HIGH
            0 -> LOW
            else -> NORMAL
        }
    }
}

class FairShareAllocator(private val tuning: Tuning = Tuning.DIRECT) {

    data class Tuning(
        val underuseRatio: Double,
        val underuseExitRatio: Double,
        val underuseGrowth: Double,
        val underuseShrink: Double,
        val graceTicks: Int,
        val distributeLeftover: Boolean
    ) {
        companion object {
            val DIRECT = Tuning(
                underuseRatio = 0.75,
                underuseExitRatio = 0.75,
                underuseGrowth = 1.5,
                underuseShrink = 0.85,
                graceTicks = 4,
                distributeLeftover = false
            )

            val GROUPS = Tuning(
                underuseRatio = 0.6,
                underuseExitRatio = 0.9,
                underuseGrowth = 1.3,
                underuseShrink = 0.85,
                graceTicks = 6,
                distributeLeftover = true
            )
        }
    }

    data class Input(
        val id: String,
        val weight: Int,
        val measuredBps: Long,
        val ownCapBps: Long
    )

    private var capacityEstimateBps = 0.0
    private var lastAggregateBps = 0.0
    private var ticksSinceProbe = 0
    private val lastShareById = HashMap<String, Long>()
    private val ageTicksById = HashMap<String, Int>()
    private val underusingIds = HashSet<String>()
    private val idleTicksById = HashMap<String, Int>()

    @Synchronized
    fun reset() {
        idleTicksById.clear()
        forgetShares()
    }

    private fun forgetShares() {
        capacityEstimateBps = 0.0
        lastAggregateBps = 0.0
        ticksSinceProbe = 0
        lastShareById.clear()
        ageTicksById.clear()
        underusingIds.clear()
    }

    /**
     * Splits the link between the downloads. One that has stopped moving is left out until it moves again:
     * it can't use a share, and reserving one for it held the others at the minimum speed.
     */
    @Synchronized
    fun allocate(all: List<Input>, hardCapacityBps: Long): Map<String, Long> {
        idleTicksById.keys.retainAll(all.mapTo(HashSet()) { it.id })
        val inputs = all.filter { input ->
            val idle = if (input.measuredBps < IDLE_BPS) (idleTicksById[input.id] ?: 0) + 1 else 0
            idleTicksById[input.id] = idle
            idle < IDLE_TICKS
        }
        if (inputs.size < 2) {
            forgetShares()
            return emptyMap()
        }
        val activeIds = inputs.mapTo(HashSet()) { it.id }
        lastShareById.keys.retainAll(activeIds)
        ageTicksById.keys.retainAll(activeIds)
        underusingIds.retainAll(activeIds)
        for (id in activeIds) ageTicksById[id] = (ageTicksById[id] ?: 0) + 1

        val aggregate = inputs.sumOf { it.measuredBps.coerceAtLeast(0L) }.toDouble()
        if (hardCapacityBps <= 0L && capacityEstimateBps <= 0.0 && aggregate <= 0.0) {
            lastShareById.clear()
            return emptyMap()
        }
        val floorCapacity = MIN_SHARE_BPS.toDouble() * inputs.size

        val shareIsBinding = inputs.any { input ->
            val previous = lastShareById[input.id] ?: return@any false
            val ownCapHigher = input.ownCapBps <= 0L || input.ownCapBps > previous
            ownCapHigher && input.measuredBps >= previous * BINDING_RATIO
        }

        val capacity: Double = if (hardCapacityBps > 0L) {
            capacityEstimateBps = 0.0
            hardCapacityBps.toDouble()
        } else {
            capacityEstimateBps = when {
                capacityEstimateBps <= 0.0 -> aggregate * GROWTH_STEP
                !shareIsBinding -> max(aggregate * GROWTH_STEP, capacityEstimateBps * CAPACITY_DECAY_PER_TICK)
                aggregate > lastAggregateBps * STILL_GROWING_RATIO -> {
                    ticksSinceProbe = 0
                    max(capacityEstimateBps, aggregate) * GROWTH_STEP
                }
                else -> {
                    ticksSinceProbe++
                    if (ticksSinceProbe >= PROBE_EVERY_TICKS) {
                        ticksSinceProbe = 0
                        max(capacityEstimateBps, aggregate) * PROBE_STEP
                    } else {
                        aggregate * SETTLE_HEADROOM
                    }
                }
            }
            // Room for those who fill their share to grow past it, on top of what the others keep. Without it
            // a link that dipped to the minimum could stay there.
            val growing = inputs.filter { it.measuredBps >= (lastShareById[it.id] ?: Long.MAX_VALUE) * BINDING_RATIO }
            val kept = inputs.filter { it !in growing }.sumOf { min(lastShareById[it.id] ?: 0L, MIN_SHARE_BPS) }
            val roomToGrow = if (growing.isEmpty()) 0.0 else kept + growing.sumOf { it.measuredBps } * PROBE_STEP
            maxOf(capacityEstimateBps, floorCapacity, min(roomToGrow, floorCapacity * 2.0))
        }
        lastAggregateBps = aggregate
        // On a very slow link an underusing download may not claim the usual 64 KB/s for itself.
        val minDemand = min(MIN_DEMAND_BPS.toDouble(), max(MIN_SHARE_BPS.toDouble(), capacity / (inputs.size * 4.0)))

        val demand = HashMap<String, Double>(inputs.size)
        for (input in inputs) {
            val ownCap = if (input.ownCapBps > 0L) input.ownCapBps.toDouble() else Double.POSITIVE_INFINITY
            val previousShare = lastShareById[input.id]
            val measured = input.measuredBps.coerceAtLeast(0L).toDouble()
            val pastGrace = (ageTicksById[input.id] ?: 0) > tuning.graceTicks
            val threshold = if (input.id in underusingIds) tuning.underuseExitRatio else tuning.underuseRatio
            val underUsing = pastGrace && previousShare != null && measured < previousShare * threshold
            if (underUsing) underusingIds.add(input.id) else underusingIds.remove(input.id)
            val need = if (underUsing) {
                maxOf(measured * tuning.underuseGrowth, previousShare!! * tuning.underuseShrink, minDemand)
            } else {
                Double.POSITIVE_INFINITY
            }
            demand[input.id] = min(ownCap, need)
        }

        val shares = HashMap<String, Long>(inputs.size)
        var remaining = capacity
        val open = inputs.toMutableList()
        while (open.isNotEmpty()) {
            val totalWeight = open.sumOf { it.weight.coerceAtLeast(1) }.toDouble()
            val satisfied = open.filter { input ->
                val fairShare = remaining * input.weight.coerceAtLeast(1) / totalWeight
                (demand[input.id] ?: Double.POSITIVE_INFINITY) <= fairShare
            }
            if (satisfied.isEmpty()) {
                for (input in open) {
                    shares[input.id] = (remaining * input.weight.coerceAtLeast(1) / totalWeight).toLong()
                }
                break
            }
            for (input in satisfied) {
                val d = demand[input.id] ?: 0.0
                shares[input.id] = d.toLong()
                remaining = (remaining - d).coerceAtLeast(0.0)
            }
            open.removeAll(satisfied.toSet())
        }
        if (tuning.distributeLeftover && open.isEmpty() && remaining > 1.0) {
            val totalWeight = inputs.sumOf { it.weight.coerceAtLeast(1) }.toDouble()
            for (input in inputs) {
                val ownCap = if (input.ownCapBps > 0L) input.ownCapBps.toDouble() else Double.POSITIVE_INFINITY
                val current = (shares[input.id] ?: 0L).toDouble()
                val extra = remaining * input.weight.coerceAtLeast(1) / totalWeight
                shares[input.id] = min(ownCap, current + extra).toLong().coerceAtLeast(current.toLong())
            }
        }

        val result = HashMap<String, Long>(shares.size)
        for ((id, share) in shares) {
            val floored = share.coerceAtLeast(MIN_SHARE_BPS)
            result[id] = floored
            lastShareById[id] = floored
        }
        return result
    }

    companion object {
        const val MIN_SHARE_BPS = 16L * 1024L
        private const val MIN_DEMAND_BPS = 64L * 1024L
        private const val IDLE_BPS = 2L * 1024L
        private const val IDLE_TICKS = 6
        private const val BINDING_RATIO = 0.85
        private const val GROWTH_STEP = 1.25
        private const val PROBE_STEP = 1.2
        private const val SETTLE_HEADROOM = 1.05
        private const val STILL_GROWING_RATIO = 1.03
        private const val PROBE_EVERY_TICKS = 6
        private const val CAPACITY_DECAY_PER_TICK = 0.8

        fun toKbps(bps: Long): Int = ((bps + 1023L) / 1024L).toInt().coerceAtLeast(1)

        fun isMeaningfulChange(oldKbps: Int, newKbps: Int): Boolean {
            if (oldKbps <= 0 || newKbps <= 0) return oldKbps != newKbps
            return kotlin.math.abs(newKbps - oldKbps) * 100 >= oldKbps * 4
        }
    }
}

/**
 * Splits one shared link between transfers that compete for it: all direct downloads against all
 * torrents, or several torrents against each other. Call [tick] about once a second with each
 * member's measured rate; it returns a download cap per member id, or an empty map when nothing
 * needs limiting.
 *
 * Every member starts in fair mode and is held to its weighted share of the link while it ramps up.
 * Torrents ramp slowly (peers unchoke them and request queues grow over tens of seconds), so a member
 * keeps that reservation for as long as it is still speeding up or filling its share. Only once it
 * has stalled below its share is it treated as limited elsewhere (a slow server, a thin swarm): it
 * then keeps what it uses plus headroom and the rest goes to the others.
 *
 * Without a hard cap the link speed is not known. The estimate never drops below what is actually
 * flowing plus a little headroom, drifts down while a fair member cannot fill its share next to
 * members that fill theirs, grows while everyone has settled and someone is held back, and snaps
 * back to the real flow when growing it squeezes a settled member.
 */
class ShareBalancer(private val tuning: Tuning = Tuning()) {

    data class Tuning(
        val smoothing: Double = 0.4,
        val levelWindow: Int = 4,
        val minRampTicks: Int = 12,
        val plateauTicks: Int = 8,
        val growthRatio: Double = 1.08,
        val usingShareRatio: Double = 0.75,
        val bindingRatio: Double = 0.9,
        val satisfiedHeadroom: Double = 1.3,
        val plateauDecay: Double = 0.99,
        val squeezeRatio: Double = 0.85,
        val squeezeTicks: Int = 2,
        val reRampHoldoffTicks: Int = 30,
        val maxReRampShift: Int = 4,
        val starvedShareRatio: Double = 0.1,
        val flowHeadroom: Double = 1.0,
        val growthStep: Double = 0.03,
        val maxGrowthStep: Double = 0.12,
        val unsettledDecay: Double = 0.985,
        val idleDecay: Double = 0.97,
        val soloDecay: Double = 0.995,
        val minGrowthHoldTicks: Int = 10,
        val maxGrowthHoldTicks: Int = 80
    )

    private class State(var smooth: Double) {
        val recent = ArrayDeque<Double>()
        var level = smooth
        var previousLevel = smooth
        var noise = 0.0
        var raw1 = smooth
        var raw2 = -1.0
        var fair = true
        var age = 0
        var peak = smooth
        var trough = smooth
        var sincePeak = 0
        var plateau = 0.0
        var prePlateau = 0.0
        var squeeze = 0
        var fillTicks = 0
        var reRamps = 0
        var capBps = 0L

        fun enterFair() {
            fair = true
            age = 0
            peak = level
            trough = level
            sincePeak = 0
            squeeze = 0
            fillTicks = 0
        }
    }

    private val states = HashMap<String, State>()
    private var estimateBps = 0.0
    private var slowTotal = -1.0
    private var wasHardCapped = false
    private var growthHold = 0
    private var growthHoldTicks = tuning.minGrowthHoldTicks
    private var calmTicks = 0
    private var growthStepNow = tuning.growthStep

    @Synchronized
    fun reset() {
        states.clear()
        estimateBps = 0.0
        slowTotal = -1.0
        wasHardCapped = false
        growthHold = 0
        growthHoldTicks = tuning.minGrowthHoldTicks
        calmTicks = 0
        growthStepNow = tuning.growthStep
    }

    @Synchronized
    fun tick(members: List<FairShareAllocator.Input>, hardCapBps: Long): Map<String, Long> {
        val live = members.filter { it.weight > 0 }
        states.keys.retainAll(live.mapTo(HashSet()) { it.id })
        for (m in live) {
            val measured = m.measuredBps.coerceAtLeast(0L).toDouble()
            val st = states.getOrPut(m.id) { State(measured) }
            st.smooth += tuning.smoothing * (measured - st.smooth)
            st.recent.addLast(st.smooth)
            while (st.recent.size > tuning.levelWindow) st.recent.removeFirst()
            // Decisions use the last few seconds so one noisy reading does not flip them.
            st.previousLevel = st.level
            st.level = st.recent.average()
            // Jitter from the second difference of raw readings, so a steady ramp or decline does
            // not count as noise.
            if (st.raw2 >= 0.0 && st.level > 0.0) {
                val jitter = kotlin.math.abs(measured - 2.0 * st.raw1 + st.raw2) / (4.0 * st.level)
                st.noise += NOISE_ALPHA * (jitter.coerceAtMost(1.0) - st.noise)
            }
            st.raw2 = st.raw1
            st.raw1 = measured
        }
        val total = live.sumOf { states.getValue(it.id).level }
        slowTotal = if (slowTotal < 0.0) total else slowTotal + SLOW_TOTAL_ALPHA * (total - slowTotal)
        val hardCapped = hardCapBps > 0L
        if (hardCapped != wasHardCapped) {
            // The limit was set or cleared: everything learned about who is limited elsewhere was
            // measured under the old caps, so start over from a fair split.
            wasHardCapped = hardCapped
            estimateBps = 0.0
            for (st in states.values) {
                st.enterFair()
                st.reRamps = 0
            }
        }

        if (live.size < 2) {
            // Alone on the link: nothing to split, but remember how fast the link is for when
            // someone joins, and make sure the next contention starts from a fair split.
            if (!hardCapped) estimateBps = max(total, estimateBps * tuning.soloDecay)
            for (st in states.values) {
                st.enterFair()
                st.reRamps = 0
                st.capBps = 0L
            }
            growthHold = 0
            growthHoldTicks = tuning.minGrowthHoldTicks
            return emptyMap()
        }

        val capacityNow = if (hardCapped) hardCapBps.toDouble() else max(estimateBps, total)
        val totalWeight = live.sumOf { it.weight }.toDouble()
        var squeezedLoss = 0.0
        for (m in live) {
            squeezedLoss += updateMode(m, live, hardCapped, capacityNow * m.weight / totalWeight)
        }
        if (!hardCapped) updateEstimate(live, total, squeezedLoss)

        val capacity = if (hardCapped) hardCapBps.toDouble() else estimateBps
        val caps = waterFill(live, capacity)
        for ((id, cap) in caps) states.getValue(id).capBps = cap
        return caps
    }

    private fun limitedByOwnCap(m: FairShareAllocator.Input, st: State): Boolean =
        m.ownCapBps > 0L && st.capBps > 0L && m.ownCapBps <= st.capBps * 1.02

    private fun binding(m: FairShareAllocator.Input): Boolean {
        val st = states.getValue(m.id)
        return st.capBps > 0L && !limitedByOwnCap(m, st) && st.level >= st.capBps * tuning.bindingRatio
    }

    private fun unsettled(m: FairShareAllocator.Input): Boolean {
        val st = states.getValue(m.id)
        return st.fair && st.capBps > 0L && !limitedByOwnCap(m, st) && st.level < st.capBps * tuning.usingShareRatio
    }

    /** Returns how much a settled member lost to the others this tick, or 0 when it was not squeezed. */
    private fun updateMode(
        m: FairShareAllocator.Input,
        live: List<FairShareAllocator.Input>,
        hardCapped: Boolean,
        fairShareBps: Double
    ): Double {
        val st = states.getValue(m.id)
        st.age++
        val othersBinding = live.any { it.id != m.id && binding(it) }
        if (st.fair) {
            st.peak = max(st.peak, st.level)
            // Growth is judged from the lowest rate since it last grew, so recovering from a dip counts.
            // Members whose readings swing need a bigger rise before it counts.
            if (st.level > st.trough * (tuning.growthRatio + 2.0 * st.noise) + GROWTH_FLOOR_BPS) {
                st.trough = st.level
                st.sincePeak = 0
            } else {
                st.trough = min(st.trough, st.level)
                // Only count time in which others were held by their caps (and the estimate was coming
                // down): if it still did not grow then, it is not this link that limits it.
                if (othersBinding) st.sincePeak++
            }
            if (!unsettled(m)) {
                st.trough = st.level
                st.sincePeak = 0
                return 0.0
            }
            if (st.age < tuning.minRampTicks || st.sincePeak < tuning.plateauTicks) return 0.0
            // Stalled below its share. That only shows it is limited elsewhere (a slow server, a thin
            // swarm) while someone else is held back by our caps; when nobody is, the link itself is
            // the limit and the estimate is just too high, so stay fair while it comes down.
            if (!othersBinding) return 0.0

            st.fair = false
            st.age = 0
            val productive = st.peak > st.prePlateau * 1.1 + MIN_ACTIVE_BPS
            st.reRamps = if (productive) 0 else st.reRamps + 1
            st.plateau = st.level
            st.squeeze = 0
            return 0.0
        }

        if (binding(m)) {
            // It fills even the room it was given beyond its plateau: it was not limited elsewhere
            // after all (or no longer is). Give it its full share again.
            if (++st.fillTicks >= FILL_TICKS_TO_REFAIR) {
                st.prePlateau = 0.0
                st.enterFair()
                return 0.0
            }
        } else {
            st.fillTicks = 0
        }
        if (st.level >= st.plateau) {
            // Follow increases quickly but not every noisy peak, so the plateau stays near typical use.
            st.plateau += PLATEAU_RISE * (st.level - st.plateau)
            st.squeeze = 0
            return 0.0
        }
        // Uses the faster smoothed rate: a squeeze has to be caught before growing goes much further.
        // A member whose readings swing (a direct download) needs a deeper drop before it counts.
        val squeezeRatio = (tuning.squeezeRatio - 2.0 * st.noise).coerceAtLeast(0.5)
        val squeezed = othersBinding && !hardCapped && growthHold == 0 && st.plateau >= MIN_ACTIVE_BPS &&
            st.smooth < st.plateau * squeezeRatio
        st.squeeze = if (squeezed) st.squeeze + 1 else 0
        if (st.squeeze >= tuning.squeezeTicks) {
            st.squeeze = 0
            return st.plateau - st.smooth
        }
        val holdoff = tuning.reRampHoldoffTicks shl st.reRamps.coerceAtMost(tuning.maxReRampShift)
        if (othersBinding && st.age >= holdoff && st.plateau < fairShareBps * tuning.starvedShareRatio) {
            // Far below its share while others fill theirs: check again whether it could use more,
            // less often each time that turns out to be pointless.
            st.prePlateau = st.plateau
            st.enterFair()
            return 0.0
        }
        st.plateau = max(st.level, st.plateau * tuning.plateauDecay)
        return 0.0
    }

    private fun updateEstimate(live: List<FairShareAllocator.Input>, total: Double, squeezedLoss: Double) {
        val floor = max(MIN_LINK_BPS, slowTotal * tuning.flowHeadroom)
        if (estimateBps <= 0.0) estimateBps = max(floor, total)
        if (growthHold > 0) growthHold--
        if (squeezedLoss > 0.0) {
            // Growing took bandwidth a settled member was using: the link is full. Give back what it
            // lost and hold off growing again, longer each time this repeats. While held, its plateau
            // keeps decaying, so a drop that was its own is accepted rather than fought.
            estimateBps = max(MIN_LINK_BPS, max(slowTotal * MAX_SQUEEZE_CUT, min(estimateBps, slowTotal) - squeezedLoss))
            growthHold = growthHoldTicks
            growthHoldTicks = (growthHoldTicks * 2).coerceAtMost(tuning.maxGrowthHoldTicks)
            growthStepNow = tuning.growthStep
            calmTicks = 0
            return
        }
        if (++calmTicks >= tuning.maxGrowthHoldTicks * 2) {
            calmTicks = 0
            growthHoldTicks = tuning.minGrowthHoldTicks
        }
        val anyBinding = live.any { binding(it) }
        // A fair member between "unsettled" and "binding" is close to its share: grow only while it
        // is still speeding up, otherwise hold still so growing does not squeeze it.
        val fairAllFilling = live.all { m ->
            val st = states.getValue(m.id)
            !st.fair || binding(m) || limitedByOwnCap(m, st) || st.level > st.previousLevel * RISING_RATIO
        }
        val allBinding = live.all { binding(it) }
        val grow = anyBinding && !live.any { unsettled(it) } && fairAllFilling && (growthHold == 0 || allBinding)
        // When every member fills its cap nobody can be squeezed, so grow faster: a link far faster than
        // the estimate (transfers that all started together) is found in seconds rather than minutes.
        growthStepNow = when {
            !grow -> tuning.growthStep
            allBinding -> tuning.maxGrowthStep
            else -> tuning.growthStep
        }
        estimateBps = when {
            !anyBinding -> estimateBps * tuning.idleDecay
            live.any { unsettled(it) } -> estimateBps * tuning.unsettledDecay
            grow -> estimateBps * (1.0 + growthStepNow)
            else -> estimateBps
        }
        estimateBps = max(estimateBps, floor)
    }

    private fun waterFill(live: List<FairShareAllocator.Input>, capacity: Double): Map<String, Long> {
        val demand = HashMap<String, Double>(live.size)
        for (m in live) {
            val st = states.getValue(m.id)
            val want = if (st.fair) {
                Double.POSITIVE_INFINITY
            } else {
                max(st.plateau * tuning.satisfiedHeadroom, st.plateau + MIN_HEADROOM_BPS)
            }
            val ownCap = if (m.ownCapBps > 0L) m.ownCapBps.toDouble() else Double.POSITIVE_INFINITY
            demand[m.id] = min(want, ownCap)
        }
        val shares = HashMap<String, Double>(live.size)
        var remaining = capacity
        val open = live.toMutableList()
        while (open.isNotEmpty()) {
            val totalWeight = open.sumOf { it.weight }.toDouble()
            val satisfied = open.filter { demand.getValue(it.id) <= remaining * it.weight / totalWeight }
            if (satisfied.isEmpty()) {
                for (m in open) shares[m.id] = remaining * m.weight / totalWeight
                remaining = 0.0
                break
            }
            for (m in satisfied) {
                val d = demand.getValue(m.id)
                shares[m.id] = d
                remaining = (remaining - d).coerceAtLeast(0.0)
            }
            open.removeAll(satisfied.toSet())
        }
        if (remaining > 1.0) {
            // Everyone is limited elsewhere: hand out the spare room so nobody is capped below what
            // they could grow into.
            val totalWeight = live.sumOf { it.weight }.toDouble()
            for (m in live) {
                val ownCap = if (m.ownCapBps > 0L) m.ownCapBps.toDouble() else Double.POSITIVE_INFINITY
                shares[m.id] = min(ownCap, shares.getValue(m.id) + remaining * m.weight / totalWeight)
            }
        }
        return live.associate { m ->
            m.id to shares.getValue(m.id).toLong().coerceAtLeast(FairShareAllocator.MIN_SHARE_BPS)
        }
    }

    companion object {
        private const val MIN_LINK_BPS = 256.0 * 1024.0
        private const val MIN_ACTIVE_BPS = 64.0 * 1024.0
        private const val MIN_HEADROOM_BPS = 96.0 * 1024.0
        private const val GROWTH_FLOOR_BPS = 16.0 * 1024.0
        private const val SLOW_TOTAL_ALPHA = 0.1
        private const val PLATEAU_RISE = 0.5
        private const val RISING_RATIO = 1.02
        private const val NOISE_ALPHA = 0.2
        private const val FILL_TICKS_TO_REFAIR = 3
        private const val MAX_SQUEEZE_CUT = 0.8
    }
}

/**
 * Per-torrent download caps so torrents downloading together split the torrent bandwidth by
 * priority: three Normal torrents on a 3 MB/s link get about 1 MB/s each, a High one twice a Normal
 * one, and when one finishes the others share what it used.
 *
 * Caps are a weighted split of the budget plus a small margin, so the split stays even without
 * starving the total. A torrent that cannot use its share (a thin swarm) is marked slow after its
 * ramp-up: it is then capped just above what it uses, and its unused share goes to the others. It
 * gets its full share back as soon as it fills that cap, so a swarm that improves is noticed within
 * seconds.
 *
 * The budget is the session limit when there is one. Otherwise it is an estimate of the link: never
 * below the current total, decayed slowly, and probed upward while torrents fill their caps.
 */
class TorrentShareLimiter(private val tuning: Tuning = Tuning()) {

    data class Tuning(
        val smoothing: Double = 0.5,
        val margin: Double = 0.1,
        val fillRatio: Double = 0.85,
        val slowRatio: Double = 0.7,
        val rampTicks: Int = 15,
        val slowTicks: Int = 5,
        val probeStep: Double = 1.06,
        val maxProbeStep: Double = 1.5,
        val probeTicks: Int = 4,
        val totalWindow: Int = 3,
        val probeGainShare: Double = 0.33,
        val spareRoomRatio: Double = 0.92,
        val probeCandidateRatio: Double = 0.6,
        val minProbeCooldown: Int = 8,
        val maxProbeCooldown: Int = 60,
        val decay: Double = 0.97,
        val settleTicks: Int = 5,
        val minRecheckTicks: Int = 60,
        val maxRecheckTicks: Int = 600
    )

    private class State(var rate: Double) {
        var previous = rate
        var age = 0
        // Ticks since this torrent joined; unlike [age] a recheck doesn't reset it.
        var joinedTicks = 0
        var slow = false
        var belowTicks = 0
        var capBps = 0L
        var recheckIn = 0
        var recheckInterval = 0
        var rechecking = false
        var rateBeforeRecheck = 0.0
    }

    private val states = HashMap<String, State>()
    private var budgetBps = 0.0
    private val recentTotals = ArrayDeque<Double>()
    private var probeFromTotal = -1.0
    private var probeWait = 0
    private var probeStepNow = tuning.probeStep
    private var probeFailures = 0
    private var cooldown = 0
    private var settle = 0

    @Synchronized
    fun reset() {
        settle = 0
        states.clear()
        budgetBps = 0.0
        resetProbe()
    }

    private fun resetProbe() {
        recentTotals.clear()
        probeFromTotal = -1.0
        probeWait = 0
        probeStepNow = tuning.probeStep
        probeFailures = 0
        cooldown = 0
    }

    /** Returns a cap per torrent; an empty map means nothing needs limiting. */
    @Synchronized
    fun tick(members: List<FairShareAllocator.Input>, sessionCapBps: Long): Map<String, Long> {
        val live = members.filter { it.weight > 0 }
        val ids = live.mapTo(HashSet()) { it.id }
        // Someone joined or left: caps jump and libtorrent's rates trail them, so hold judgements
        // about the link and about slow swarms for a few ticks.
        if (ids != states.keys) settle = tuning.settleTicks else if (settle > 0) settle--
        states.keys.retainAll(ids)
        for (m in live) {
            val measured = m.measuredBps.coerceAtLeast(0L).toDouble()
            val st = states.getOrPut(m.id) { State(measured).also { it.recheckInterval = tuning.minRecheckTicks } }
            st.previous = st.rate
            st.rate += tuning.smoothing * (measured - st.rate)
            st.age++
            st.joinedTicks++
        }
        val total = live.sumOf { states.getValue(it.id).rate }
        if (live.size < 2) {
            budgetBps = if (sessionCapBps > 0L) 0.0 else max(total, budgetBps * tuning.decay)
            resetProbe()
            for (st in states.values) {
                st.slow = false
                st.belowTicks = 0
                st.capBps = 0L
            }
            return emptyMap()
        }

        // Without a session limit, nobody is capped while a torrent is still starting. Caps taken from
        // the first, tiny measurements would hold every torrent near its starting speed and the
        // link would take a minute or more to fill; uncapped, libtorrent shares the link by peers
        // meanwhile, and the budget starts from the speed actually reached.
        if (sessionCapBps <= 0L && live.any { states.getValue(it.id).joinedTicks <= tuning.rampTicks }) {
            budgetBps = max(total, budgetBps * tuning.decay)
            resetProbe()
            for (st in states.values) {
                st.belowTicks = 0
                st.capBps = 0L
            }
            return emptyMap()
        }

        val budget = if (sessionCapBps > 0L) {
            sessionCapBps.toDouble()
        } else {
            updateEstimate(live, total)
            budgetBps = max(max(budgetBps, total), MIN_BUDGET_BPS)
            budgetBps
        }

        // A raise being probed or a membership change only makes room look spare.
        val spareRoom = settle == 0 && probeFromTotal < 0.0 && total < budget * tuning.spareRoomRatio
        // Slow marking uses last tick's caps: who could not fill the room it was given.
        for (m in live) {
            val st = states.getValue(m.id)
            if (st.capBps <= 0L) continue
            if (st.slow) {
                if (st.rate >= st.capBps * tuning.fillRatio) {
                    st.slow = false
                    st.belowTicks = 0
                    st.recheckInterval = tuning.minRecheckTicks
                } else if (--st.recheckIn <= 0) {
                    // A torrent crowded out by faster ones looks just like a slow swarm. Now and
                    // then give it its full share again to find out; it is marked slow again within
                    // seconds if that was pointless, and is retried less often each time.
                    st.slow = false
                    st.belowTicks = 0
                    st.age = 0
                    st.rechecking = true
                    st.rateBeforeRecheck = st.rate
                }
            } else {
                // Under its share only counts while there is spare room: when the link is full, a
                // torrent under its share is being crowded out, not limited by its swarm.
                val below = spareRoom && st.age >= tuning.rampTicks && st.rate < st.capBps * tuning.slowRatio &&
                    st.rate <= st.previous * RISING_RATIO
                st.belowTicks = if (below) st.belowTicks + 1 else 0
                if (st.belowTicks >= tuning.slowTicks) {
                    st.slow = true
                    if (st.rechecking) {
                        val improved = st.rate >= st.rateBeforeRecheck * RECHECK_GAIN
                        st.recheckInterval = if (improved) {
                            tuning.minRecheckTicks
                        } else {
                            (st.recheckInterval * 2).coerceAtMost(tuning.maxRecheckTicks)
                        }
                    }
                    st.rechecking = false
                    st.recheckIn = st.recheckInterval
                } else if (st.rechecking && st.age >= tuning.rampTicks && !below) {
                    st.rechecking = false
                    st.recheckInterval = tuning.minRecheckTicks
                }
            }
        }

        val caps = waterFill(live, budget * (1.0 + tuning.margin))
        for ((id, cap) in caps) states.getValue(id).capBps = cap
        return caps
    }

    /**
     * Finds the link speed by trying: raise the budget and keep the raise only if the total actually
     * went up within a few ticks. That works however closely libtorrent holds a torrent to its cap.
     * Successive successes take bigger steps, so a fast link is found in seconds; a failed probe
     * undoes its raise and waits, longer after each failure, before trying again.
     */
    private fun updateEstimate(live: List<FairShareAllocator.Input>, total: Double) {
        if (budgetBps <= 0.0) budgetBps = total
        // Probes compare averages over a few ticks so a noisy reading is not taken for a gain.
        recentTotals.addLast(total)
        while (recentTotals.size > tuning.totalWindow) recentTotals.removeFirst()
        val recent = recentTotals.average()
        if (probeFromTotal >= 0.0) {
            if (--probeWait > 0) return
            // The total has to follow a good part of the raise: a torrent that happens to be ramping
            // up must not make a raise into a full link look like a success.
            if (recent >= probeFromTotal * (1.0 + (probeStepNow - 1.0) * tuning.probeGainShare)) {
                probeFailures = 0
                probeStepNow = min(1.0 + (probeStepNow - 1.0) * 2.0, tuning.maxProbeStep)
            } else {
                // Raising the caps did not raise the total, so the link (not the caps) is the limit:
                // bring the estimate back to just above what flows, undoing any earlier overshoot.
                budgetBps = max(total, min(budgetBps / probeStepNow, recent * FAILED_PROBE_HEADROOM))
                probeStepNow = tuning.probeStep
                probeFailures++
                cooldown = (tuning.minProbeCooldown shl (probeFailures - 1).coerceAtMost(4))
                    .coerceAtMost(tuning.maxProbeCooldown)
            }
            probeFromTotal = -1.0
            return
        }
        // Only worth probing while someone with a full share is near its cap; when nobody is, the
        // caps are not what holds the total back.
        val candidate = live.any { m ->
            val st = states.getValue(m.id)
            !st.slow && st.capBps > 0L && st.rate >= st.capBps * tuning.probeCandidateRatio
        }
        // Wait until things have settled: a torrent still ramping up, or still above a cap libtorrent
        // has not caught up with yet (its reported rate trails by seconds), moves the total for
        // reasons of its own and would make any probe look like a success.
        val settling = settle > 0 || live.any { m ->
            val st = states.getValue(m.id)
            st.age < tuning.rampTicks || (st.capBps > 0L && st.rate > st.capBps * OVER_CAP_RATIO)
        }
        if (cooldown > 0) cooldown--
        when {
            settling -> Unit
            candidate && cooldown == 0 -> {
                probeFromTotal = recent
                probeWait = tuning.probeTicks
                budgetBps *= probeStepNow
            }
            // Nobody near its cap: the caps are not what limits anyone, so the estimate is above the
            // link and can come down. Never shrink while someone is near its cap; with a limiter that
            // holds torrents well under their caps that would shrink the total step by step.
            !candidate -> budgetBps = max(total, budgetBps * tuning.decay)
        }
    }

    private fun waterFill(live: List<FairShareAllocator.Input>, capacity: Double): Map<String, Long> {
        val demand = HashMap<String, Double>(live.size)
        for (m in live) {
            val st = states.getValue(m.id)
            val want = if (st.slow) max(st.rate * SLOW_HEADROOM, st.rate + MIN_HEADROOM_BPS) else Double.POSITIVE_INFINITY
            val own = if (m.ownCapBps > 0L) m.ownCapBps.toDouble() else Double.POSITIVE_INFINITY
            demand[m.id] = min(want, own)
        }
        val shares = HashMap<String, Double>(live.size)
        var remaining = capacity
        val open = live.toMutableList()
        while (open.isNotEmpty()) {
            val weight = open.sumOf { it.weight }.toDouble()
            val satisfied = open.filter { demand.getValue(it.id) <= remaining * it.weight / weight }
            if (satisfied.isEmpty()) {
                for (m in open) shares[m.id] = remaining * m.weight / weight
                remaining = 0.0
                break
            }
            for (m in satisfied) {
                shares[m.id] = demand.getValue(m.id)
                remaining = (remaining - demand.getValue(m.id)).coerceAtLeast(0.0)
            }
            open.removeAll(satisfied.toSet())
        }
        if (remaining > 1.0) {
            // Everyone is limited elsewhere: spread the spare room so nobody is held below what it
            // could grow into.
            val weight = live.sumOf { it.weight }.toDouble()
            for (m in live) {
                val own = if (m.ownCapBps > 0L) m.ownCapBps.toDouble() else Double.POSITIVE_INFINITY
                shares[m.id] = min(own, shares.getValue(m.id) + remaining * m.weight / weight)
            }
        }
        return live.associate { m ->
            m.id to shares.getValue(m.id).toLong().coerceAtLeast(FairShareAllocator.MIN_SHARE_BPS)
        }
    }

    companion object {
        private const val RISING_RATIO = 1.03
        private const val SLOW_HEADROOM = 1.25
        private const val FAILED_PROBE_HEADROOM = 1.05
        private const val OVER_CAP_RATIO = 1.05
        private const val RECHECK_GAIN = 1.3
        private const val MIN_HEADROOM_BPS = 64.0 * 1024.0
        private const val MIN_BUDGET_BPS = 128.0 * 1024.0
        private const val MIN_CONNECTIONS = 20

        /**
         * Per-torrent connection limits so one large swarm cannot take most of the session's
         * connections: the session limit split by priority weight, with a floor. Returns -1
         * (unlimited) for a torrent downloading alone.
         */
        fun connectionLimits(members: List<FairShareAllocator.Input>, sessionLimit: Int): Map<String, Int> {
            val live = members.filter { it.weight > 0 }
            if (live.size < 2 || sessionLimit <= 0) return live.associate { it.id to -1 }
            val totalWeight = live.sumOf { it.weight }.toDouble()
            val floor = MIN_CONNECTIONS.coerceAtMost(sessionLimit)
            return live.associate { m ->
                m.id to (sessionLimit * m.weight / totalWeight).toInt().coerceIn(floor, sessionLimit)
            }
        }
    }
}
