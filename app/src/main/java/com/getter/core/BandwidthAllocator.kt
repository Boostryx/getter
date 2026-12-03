package com.getter.core

import kotlin.math.max
import kotlin.math.min

/**
 * Per-download priority. The weight is the relative bandwidth share while several downloads run at
 * once: High gets twice a Normal download's share, Low gets half. Stored as [code] in the database.
 */
enum class TransferPriority(val code: Int, val label: String, val weight: Int) {
    LOW(0, "Low", 1),
    NORMAL(1, "Normal", 2),
    HIGH(2, "High", 4);

    companion object {
        fun fromCode(code: Int?): TransferPriority = when (code) {
            2 -> HIGH
            0 -> LOW
            else -> NORMAL
        }
    }
}

/**
 * Weighted fair-share bandwidth allocator, shared by the direct-download engine and the torrent engine.
 *
 * Every tick the engine reports each active transfer's measured speed, its weight and its own speed cap.
 * The allocator returns a share (bytes/s) per transfer, which the engine enforces as a per-transfer limit.
 *
 * Capacity (what is being shared):
 *  - With a global speed limit in force, exactly that limit.
 *  - Otherwise the link speed, which is unknown and changes. It is estimated from the combined measured
 *    speed: while a share is holding a transfer back and raising the shares still adds speed, the estimate
 *    grows 25% per tick (full speed within a few seconds); once raising them no longer adds speed the link
 *    is full, and the estimate settles just above what it delivers, probing upward again every few ticks in
 *    case the link got faster. While no share holds anyone back, it follows the measured speed with headroom.
 *
 * Sharing (weighted max-min fairness, "water-filling"): a transfer that cannot use its share (slow server,
 * its own speed cap, still ramping up) keeps only what it needs plus room to grow, and the rest goes to the
 * others in proportion to their weights, so nothing is left idle that another transfer could use. Every
 * share is at least [MIN_SHARE_BPS], so no transfer is ever starved or stalled.
 *
 * With fewer than two active transfers there is nothing to share: [allocate] returns an empty map and the
 * engine removes all fair-share limits (only the user's own caps apply).
 */
class FairShareAllocator {

    data class Input(
        val id: String,
        val weight: Int,
        /** Speed measured since the previous tick, bytes/s */
        val measuredBps: Long,
        /** The transfer's own speed cap in bytes/s (0 = none) */
        val ownCapBps: Long
    )

    private var capacityEstimateBps = 0.0
    private var lastAggregateBps = 0.0
    private var ticksSinceProbe = 0
    private val lastShareById = HashMap<String, Long>()
    /** Ticks each transfer has been sharing; new ones get a short grace period to connect and ramp up */
    private val ageTicksById = HashMap<String, Int>()

    /** Forget all history (no transfers running). */
    @Synchronized
    fun reset() {
        capacityEstimateBps = 0.0
        lastAggregateBps = 0.0
        ticksSinceProbe = 0
        lastShareById.clear()
        ageTicksById.clear()
    }

    /**
     * @param hardCapacityBps the global speed limit in force for this engine (0 = none)
     * @return share per transfer id in bytes/s; empty when fewer than two transfers are active
     */
    @Synchronized
    fun allocate(inputs: List<Input>, hardCapacityBps: Long): Map<String, Long> {
        if (inputs.size < 2) {
            reset()
            return emptyMap()
        }
        val activeIds = inputs.mapTo(HashSet()) { it.id }
        lastShareById.keys.retainAll(activeIds)
        ageTicksById.keys.retainAll(activeIds)
        for (id in activeIds) ageTicksById[id] = (ageTicksById[id] ?: 0) + 1

        val aggregate = inputs.sumOf { it.measuredBps.coerceAtLeast(0L) }.toDouble()
        // Nothing measured yet (all still connecting) and no global limit: the link speed is unknown, so
        // don't limit anyone rather than start everyone from a tiny guess.
        if (hardCapacityBps <= 0L && capacityEstimateBps <= 0.0 && aggregate <= 0.0) {
            lastShareById.clear()
            return emptyMap()
        }
        val floorCapacity = MIN_SHARE_BPS.toDouble() * inputs.size

        // Is a share currently holding some transfer back (it uses nearly all of it, and its own cap is higher)?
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
            max(capacityEstimateBps, floorCapacity)
        }
        lastAggregateBps = aggregate

        // Demand: what each transfer can use right now
        val demand = HashMap<String, Double>(inputs.size)
        for (input in inputs) {
            val ownCap = if (input.ownCapBps > 0L) input.ownCapBps.toDouble() else Double.POSITIVE_INFINITY
            val previousShare = lastShareById[input.id]
            val measured = input.measuredBps.coerceAtLeast(0L).toDouble()
            // Using clearly less than its share. That is either a slow server, or the download being crowded out
            // by others with more connections (which looks the same from here). So its share shrinks gradually
            // (15% per tick) instead of dropping to its current speed: a crowded-out download keeps enough share
            // for the others' limits to take hold and free up room for it, while a really slow server still
            // hands its unused share to the others within a few seconds. It can always grow 1.5x per tick.
            val pastGrace = (ageTicksById[input.id] ?: 0) > GRACE_TICKS
            val underUsing = pastGrace && previousShare != null && measured < previousShare * UNDERUSE_RATIO
            val need = if (underUsing) {
                maxOf(measured * UNDERUSE_GROWTH, previousShare!! * UNDERUSE_SHRINK, MIN_DEMAND_BPS.toDouble())
            } else {
                Double.POSITIVE_INFINITY
            }
            demand[input.id] = min(ownCap, need)
        }

        // Weighted water-filling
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
        private const val BINDING_RATIO = 0.85
        private const val UNDERUSE_RATIO = 0.75
        private const val UNDERUSE_GROWTH = 1.5
        private const val UNDERUSE_SHRINK = 0.85
        private const val GROWTH_STEP = 1.25
        private const val PROBE_STEP = 1.2
        private const val SETTLE_HEADROOM = 1.05
        private const val STILL_GROWING_RATIO = 1.03
        private const val PROBE_EVERY_TICKS = 6
        private const val GRACE_TICKS = 4
        // While no share holds anyone back, the measured total is what the link (or the servers) deliver:
        // follow it down quickly so a slower network is picked up within a few seconds
        private const val CAPACITY_DECAY_PER_TICK = 0.8

        /** Rounds a share up to whole KB/s. */
        fun toKbps(bps: Long): Int = ((bps + 1023L) / 1024L).toInt().coerceAtLeast(1)

        /** True when [newKbps] differs enough from [oldKbps] to be worth re-applying (avoids limiter churn). */
        fun isMeaningfulChange(oldKbps: Int, newKbps: Int): Boolean {
            if (oldKbps <= 0 || newKbps <= 0) return oldKbps != newKbps
            return kotlin.math.abs(newKbps - oldKbps) * 100 >= oldKbps * 4
        }
    }
}
