package com.ironpulse.app.data

import kotlin.math.abs
import kotlin.math.roundToInt

/** What to put on each side of the bar, and what [target] becomes when it can't be made exactly. */
data class PlateLoad(
    val perSide: List<Double>,
    val total: Double,
    val exact: Boolean,
    /** Closest loadable totals either side of the target when it can't be made; null if none. */
    val nearestBelow: Double? = null,
    val nearestAbove: Double? = null,
)

object PlateMath {
    val KG_PLATES = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
    val LB_PLATES = listOf(45.0, 35.0, 25.0, 10.0, 5.0, 2.5)
    private const val UNITS_PER_WEIGHT = 4 // quarter units cover 1.25 kg and 2.5 lb plates exactly
    private const val MAX_PLATES_PER_SIDE = 12

    fun standardPlates(isLb: Boolean): List<Double> = if (isLb) LB_PLATES else KG_PLATES

    /** The standard plates the user has ticked; all of them when nothing (valid) is ticked. */
    fun usablePlates(isLb: Boolean, owned: List<Double>): List<Double> {
        val standard = standardPlates(isLb)
        return standard.filter { s -> owned.any { abs(it - s) < 1e-6 } }.ifEmpty { standard }
    }

    /**
     * Fewest plates per side that reach [target] with [plates] (any number of each). When the
     * target can't be made, loads the nearest total below it and reports the nearest either side.
     */
    fun load(target: Double, barWeight: Double, plates: List<Double>): PlateLoad {
        val sizes = plates.filter { it > 0.0 }.map { (it * UNITS_PER_WEIGHT).roundToInt() }.filter { it > 0 }.distinct().sortedDescending()
        val perSideWanted = ((target - barWeight) / 2.0).coerceAtLeast(0.0)
        val wantedUnits = perSideWanted * UNITS_PER_WEIGHT
        if (sizes.isEmpty() || !wantedUnits.isFinite()) return PlateLoad(emptyList(), barWeight, exact = perSideWanted < 1e-6)
        // Capped before the Int conversion: a very large typed target must not overflow the table size.
        val limit = (wantedUnits.coerceAtMost(4000.0).toInt() + sizes.first() + 1).coerceIn(1, 4000)

        // count[s] = fewest plates summing to s quarter-units; last[s] = the plate that got there.
        val count = IntArray(limit + 1) { Int.MAX_VALUE }
        val last = IntArray(limit + 1)
        count[0] = 0
        for (s in 1..limit) for (p in sizes) {
            if (p <= s && count[s - p] != Int.MAX_VALUE && count[s - p] + 1 < count[s] && count[s - p] + 1 <= MAX_PLATES_PER_SIDE) {
                count[s] = count[s - p] + 1
                last[s] = p
            }
        }
        fun reachable(s: Int) = s in 0..limit && count[s] != Int.MAX_VALUE
        fun stackFor(s: Int): List<Double> {
            val out = mutableListOf<Double>()
            var cur = s
            while (cur > 0) {
                out.add(last[cur].toDouble() / UNITS_PER_WEIGHT)
                cur -= last[cur]
            }
            return out.sortedDescending()
        }
        fun totalFor(s: Int) = barWeight + 2.0 * s / UNITS_PER_WEIGHT

        val exactUnits = wantedUnits.roundToInt()
        if (abs(wantedUnits - exactUnits) < 1e-6 && reachable(exactUnits)) {
            return PlateLoad(stackFor(exactUnits), totalFor(exactUnits), exact = true)
        }
        val below = (wantedUnits.toInt().coerceAtMost(limit) downTo 0).firstOrNull { reachable(it) } ?: 0
        val above = ((wantedUnits.toInt() + 1)..limit).firstOrNull { reachable(it) }
        return PlateLoad(
            perSide = stackFor(below),
            total = totalFor(below),
            exact = false,
            nearestBelow = totalFor(below),
            nearestAbove = above?.let(::totalFor),
        )
    }
}
