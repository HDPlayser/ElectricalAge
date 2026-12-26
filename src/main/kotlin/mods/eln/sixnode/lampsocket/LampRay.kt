package mods.eln.sixnode.lampsocket

import kotlin.math.abs
import kotlin.math.floor

// Traverse every crossed voxel, even when a diagonal enters and exits it between two unit steps.
// Return the normal axis of the first blocked face and leave cell at the last free position.
internal inline fun traceLampRay(origin: DoubleArray, direction: DoubleArray, range: Double,
                                 cell: IntArray, blocked: (Int, Int, Int) -> Boolean): Int {
    val step = IntArray(3)
    val next = DoubleArray(3)
    val delta = DoubleArray(3)
    for (i in 0..2) {
        cell[i] = floor(origin[i]).toInt()
        val v = direction[i]
        step[i] = if (v > 0) 1 else -1
        delta[i] = if (abs(v) < 1e-8) Double.POSITIVE_INFINITY else 1.0 / abs(v)
        next[i] = if (delta[i].isInfinite()) delta[i] else
            ((if (v > 0) cell[i] + 1 else cell[i]) - origin[i]) / v
    }
    while (true) {
        var i = if (next[0] <= next[1]) 0 else 1
        if (next[2] < next[i]) i = 2
        if (next[i] > range || !next[i].isFinite()) return -1
        cell[i] += step[i]
        if (blocked(cell[0], cell[1], cell[2])) {
            cell[i] -= step[i]
            return i
        }
        next[i] += delta[i]
    }
}
