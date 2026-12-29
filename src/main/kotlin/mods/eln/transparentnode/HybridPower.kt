package mods.eln.transparentnode

import kotlin.math.sqrt

/**
 * Start at the panel knees, then use incremental conductance at the actual cable terminal.
 * For a local Thévenin segment P = V (Voc - V) / R, so the slope changes sign at Voc/2.
 * Only adjust when the previous setpoint was reached (not during curtailment).
 */
internal class StringTracker {
    private var target = 0.0
    private var step = 0.0
    private var direction = 0
    private var previousKnee = 0.0

    fun voltage(knee: Double, open: Double, measured: Double): Double {
        if (knee <= 0 || open <= 0) {
            target = 0.0
            return 0.0
        }
        val rising = open > 2 * measured
        val next = if (rising) 1 else -1
        if (target <= 0 || kotlin.math.abs(knee - previousKnee) > knee * 0.02 ||
            kotlin.math.abs(measured - target) > knee * 0.005) {
            target = knee
            step = knee * 0.02
            direction = 0
        } else {
            step = if (direction != 0 && direction != next) maxOf(step / 2, knee * 0.0001)
                   else minOf(step * 1.1, knee * 0.02)
            direction = next
            target = measured + (open / 2 - measured).coerceIn(-step, step)
        }
        previousKnee = knee
        target = target.coerceIn(0.0, open * 0.99)
        return target
    }
}

// Include PV charging and export without counting power again at the output.
internal fun hybridHumVolume(pv: Double, grid: Double, output: Double): Float {
    val watts = maxOf(output, pv + grid.coerceAtLeast(0.0))
    if (watts <= 5.0 || !watts.isFinite()) return 0f
    return (0.1 * sqrt((watts / 5000.0).coerceAtMost(1.0))).toFloat()
}

internal const val HYBRID_EFFICIENCY = 0.98

/** Positive power enters the converter. All powers are in watts. */
internal data class HybridFlow(val pv: Double, val battery: Double, val grid: Double, val output: Double) {
    val heat get() = (pv + battery + grid - output).coerceAtLeast(0.0)
    val imported get() = grid.coerceAtLeast(0.0)
    val exported get() = (-grid).coerceAtLeast(0.0)
    val charging get() = (-battery).coerceAtLeast(0.0)
    val discharging get() = battery.coerceAtLeast(0.0)

    // Report each path at its destination. Only PV surplus can charge or feed the grid.
    val pvToLoad get() = minOf(output, pv * HYBRID_EFFICIENCY)
    val batteryToLoad get() = discharging * HYBRID_EFFICIENCY
    val gridToLoad get() = imported * HYBRID_EFFICIENCY
}

internal fun dispatchHybrid(demand: Double, solar: Double, discharge: Double, charge: Double,
                            mains: Double, temperature: Double, exportLimit: Double = 0.0): HybridFlow {
    val efficiency = HYBRID_EFFICIENCY
    val limit = if (temperature <= 120) Double.MAX_VALUE else
        (140 - temperature).coerceAtLeast(0.0) * 10 / (1 - efficiency)
    val load = minOf(demand / efficiency, limit)
    val pvForLoad = minOf(solar, load)
    val battery = minOf(discharge, load - pvForLoad)
    val imported = minOf(mains, load - pvForLoad - battery)
    val surplus = (minOf(solar, limit) - pvForLoad) * efficiency
    val charging = minOf(charge, surplus)
    val exported = if (mains > 0) minOf(exportLimit, surplus - charging) else 0.0
    return HybridFlow(
        pvForLoad + (charging + exported) / efficiency,
        battery - charging,
        imported - exported,
        minOf(demand, (pvForLoad + battery + imported) * efficiency)
    )
}

/** Solve V(Voc - V)/R = P. Charging and output drive use negative P. */
internal fun hybridVoltage(open: Double, resistance: Double, power: Double, low: Boolean = false): Double {
    val root = sqrt((open * open - 4 * resistance * power).coerceAtLeast(0.0))
    return (open + if (low) -root else root) / 2
}
