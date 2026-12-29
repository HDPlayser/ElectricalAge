package mods.eln.transparentnode

import kotlin.math.*

enum class Sprayer { SUPPLY, POPUP, IMPACT, OSCILLATING, CEILING }

internal data class SpraySettings(
    val channel: String = "",
    val start: Int = 0,
    val arc: Int = 360,
    val radius: Int = 6,
    val west: Int = 4,
    val east: Int = 4,
    val north: Int = 6,
    val south: Int = 6
) {
    fun encode() = listOf(start, arc, radius, west, east, north, south, channel).joinToString("|")

    // Nominal mB/t at full flow. A quarter circle uses a quarter of the water.
    fun demand(type: Sprayer): Int = when (type) {
        Sprayer.SUPPLY -> 0
        Sprayer.OSCILLATING -> max(1, ceil((west + east) * (north + south) / 8.0).toInt())
        Sprayer.CEILING -> 8
        else -> ceil(PI * radius * radius * arc / 2880).toInt()
    }

    companion object {
        fun decode(raw: String, type: Sprayer): SpraySettings? {
            val parts = raw.split('|', limit = 8)
            if (parts.size != 8 || parts[7].length > 32 || parts[7].any { it.isISOControl() }) return null
            val v = parts.take(7).map { it.toIntOrNull() ?: return null }
            val limit = if (type == Sprayer.IMPACT) 24 else 12
            if (v[0] !in 0..359 || v[1] !in 1..360 || v[2] !in 1..limit ||
                v.drop(3).any { it !in 0..16 } || v[3]+v[4] == 0 || v[5]+v[6] == 0) return null
            return SpraySettings(parts[7].trim(), v[0], v[1], v[2], v[3], v[4], v[5], v[6])
        }
    }
}

internal fun flowFraction(requested: Int, available: Int): Double =
    if (requested <= 0) 0.0 else (available / (5.0 * requested)).coerceIn(0.0, 1.0)

internal fun SpraySettings.bearing(tick: Long): Double {
    val steps = ceil(arc / 4.0).toInt()
    val forward = steps * 3
    val cycle = if (arc == 360) forward else forward + steps
    val t = (tick % cycle).toInt()
    return start + arc * (if (t < forward) (t / 3).toDouble() else (cycle - t).toDouble()) / steps
}

internal fun sweep(tick: Long) = (1 - cos(PI * tick / 50)) * .5

// Coordinates relative to the block centre. Both sides sample the same water paths.
internal data class Jet(val x: Double, val y: Double, val z: Double, val dx: Double, val dz: Double, val lift: Double) {
    fun height(t: Double) = y + lift * t - (lift + y + .55) * t * t
}

internal fun SpraySettings.jets(type: Sprayer, tick: Long, fraction: Double, output: (Jet) -> Unit) {
    val phase = tick * .61803398875
    var sample = 0
    fun emit(jet: Jet) {
        if ((phase + sample++ * .381966) % 1 < fraction) output(jet)
    }
    when (type) {
        Sprayer.SUPPLY -> return
        Sprayer.CEILING -> repeat(20) {
            val a = it * 2.4 + phase
            val r = sqrt((it + phase * .37) % 1) * 5
            emit(Jet(.0, .18, .0, sin(a)*r, cos(a)*r, -0.5))
        }
        Sprayer.OSCILLATING -> {
            val depth = ((north + south) * sweep(tick) - north)
            // Keep the 13 nozzles, sampling across their fans so wide beds have no dry strips.
            repeat(13) {
                val x = (it + (tick * .41421356237 + it * .73) % 1) / 13
                val origin = (x - .5) * .66
                emit(Jet(origin, -.22, .0, ((west + east)*x - west) - origin, depth, 7.0))
            }
        }
        else -> {
            val impact = type == Sprayer.IMPACT
            val count = if (impact) 5 else max(4, arc / 8)
            repeat(count) {
                val angle = if (impact) bearing(tick) else start + arc * (it + phase % 1) / count
                val a = Math.toRadians(angle)
                val r = radius * (if (impact && it == 0) 1.0 else sqrt((it * .618 + phase * .73) % 1))
                emit(Jet(.0, if (impact) .14 else -.08, .0, sin(a)*r, -cos(a)*r, 1 + .68*r))
            }
        }
    }
}
