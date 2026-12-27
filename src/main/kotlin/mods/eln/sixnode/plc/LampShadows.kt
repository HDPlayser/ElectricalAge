package mods.eln.sixnode.plc

import mods.eln.sixnode.lampsocket.traceLampRay
import java.nio.FloatBuffer

// Probe the beam and the six surrounding faces. Store only contiguous opaque
// rectangles so that a single post does not become an infinite shadow plane.
internal const val LAMP_FACES = 7

// Cache geometry independently of brightness. A moving or re-aimed lamp updates immediately.
internal class LampShadowCache {
    private val data = FloatBuffer.allocate(LAMP_FACES * 8)
    private var previous: ShaderLamp? = null
    private var refreshAt = 0L

    fun append(out: FloatBuffer, lamp: ShaderLamp, now: Long, solid: (Int, Int, Int) -> Boolean) {
        val old = previous
        if (now >= refreshAt || old == null || lamp.x != old.x || lamp.y != old.y || lamp.z != old.z ||
            lamp.reach != old.reach || !lamp.panels.contentEquals(old.panels) || lamp.slope != old.slope || !lamp.axis.contentEquals(old.axis)) {
            data.clear()
            lamp.writeShadows(data, solid)
            previous = lamp
            refreshAt = now + 250_000_000L
        }
        out.put(data.array())
    }
}

internal fun ShaderLamp.writeShadows(out: FloatBuffer, solid: (Int, Int, Int) -> Boolean) {
    val origin = doubleArrayOf(x, y, z)
    val cell = IntArray(3)
    val start = out.position()
    out.put(panels)
    val direction = DoubleArray(3)
    for (probe in 0 until LAMP_FACES) {
        if (out.position() >= start + LAMP_FACES * 8) break
        if (probe == 0) {
            if (slope == 0f) continue
            axis.copyInto(direction)
        } else {
            direction.fill(0.0)
            direction[(probe - 1) / 2] = if (probe % 2 == 1) 1.0 else -1.0
        }
        val n = traceLampRay(origin, direction, reach.toDouble(), cell, solid)
        if (n < 0) continue
        val sign = if (direction[n] > 0) 1 else -1
        val plane = cell[n] + (if (sign > 0) 1 else 0) - origin[n]
        cell[n] += sign
        val u = (n + 1) % 3
        val v = (n + 2) % 3
        var left = cell[u]
        var right = left
        var bottom = cell[v]
        var top = bottom
        fun filled(a: Int, b: Int): Boolean {
            cell[u] = a
            cell[v] = b
            return solid(cell[0], cell[1], cell[2])
        }
        val limit = minOf(8, reach.toInt())
        for (i in 1..limit) if (filled(left - 1, bottom)) left-- else break
        for (i in 1..limit) if (filled(right + 1, bottom)) right++ else break
        for (i in 1..limit) if ((left..right).all { filled(it, bottom - 1) }) bottom-- else break
        for (i in 1..limit) if ((left..right).all { filled(it, top + 1) }) top++ else break
        out.put(n.toFloat()).put(plane.toFloat()).put(sign.toFloat()).put(0f)
        out.put((left - origin[u]).toFloat()).put((bottom - origin[v]).toFloat())
            .put((right + 1 - origin[u]).toFloat()).put((top + 1 - origin[v]).toFloat())
    }
    while (out.position() < start + LAMP_FACES * 8) out.put(0f)
}
