package mods.eln.sixnode.plc

import kotlin.math.*

internal const val MAX_TUBE_LIGHTS = 16
internal const val LINE_BLOCKS = 64

// Horizontal strips on the YP mounting face. End coordinates are exclusive.
internal data class TubeLight(
    val alongX: Boolean, val y: Int, val across: Int, val start: Int, val end: Int,
    val rgb: Int, val optics: Int, val diffuse: Boolean, val depth: Int = 64,
    val profile: List<Int>? = null
) {
    fun distanceSquared(x: Double, eyeY: Double, z: Double): Double {
        val along = if (alongX) x else z
        val lateral = (if (alongX) z else x) - across - .5
        val delta = along - along.coerceIn(start.toDouble(), end.toDouble())
        val dy = eyeY - y - .75
        return delta * delta + lateral * lateral + dy * dy
    }

    fun canJoin(next: TubeLight) = end == next.start && alongX == next.alongX &&
        y == next.y && across == next.across && rgb == next.rgb && optics == next.optics &&
        diffuse == next.diffuse
}

internal fun tubeLightAt(x: Int, y: Int, z: Int, alongX: Boolean, optics: Int,
                        diffuse: Boolean, pixels: IntArray): TubeLight? {
    if (optics == 0) return null
    // The controller has already dimmed each pixel. Average the emitted RGB, not the hue.
    fun channel(shift: Int) = (pixels.sumOf { (it shr shift) and 255 } + pixels.size / 2) / pixels.size
    val rgb = (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    if (rgb == 0) return null
    val start = if (alongX) x else z
    return TubeLight(alongX, y, if (alongX) z else x, start, start + 1, rgb, optics, diffuse)
}

private val tubeOrder = compareBy<TubeLight>({ it.alongX }, { it.y }, { it.across }, { it.start })

internal fun mergeTubeLights(parts: MutableList<TubeLight>, x: Double, y: Double, z: Double): List<TubeLight> {
    parts.sortWith(tubeOrder)
    val lines = ArrayList<TubeLight>()
    var i = 0
    while (i < parts.size) {
        val begin = i
        val first = parts[i++]
        var flat = true
        while (i < parts.size && i - begin < LINE_BLOCKS && parts[i-1].canJoin(parts[i])) {
            if (parts[i].depth != first.depth) flat = false
            i++
        }
        val depths = if (flat) null else List(i - begin) { parts[begin + it].depth }
        lines.add(first.copy(end = parts[i-1].end, profile = depths))
    }
    lines.sortBy { it.distanceSquared(x, y, z) }
    return lines.take(MAX_TUBE_LIGHTS)
}

internal fun TubeLight.writeUniforms(out: java.nio.FloatBuffer) {
    val mid = (start + end) * .5f
    val span = (end - start) * .5f
    out.put(if (alongX) mid else across + .5f).put(y + .75f)
        .put(if (alongX) across + .5f else mid).put(if (alongX) span else -span)
    val angle = optics and 255
    val slope = if (angle == 0) .75 else tan(Math.toRadians(min(angle, 150) * .5))
    val brightness = (optics shr 8) / (15f * 255f)
    out.put((rgb shr 16) * brightness).put((rgb shr 8 and 255) * brightness)
        .put((rgb and 255) * brightness).put(slope.toFloat())
    out.put(if (diffuse) 3.5f else 1.75f).put(if (angle == 0) 14f else 64f)
        .put(if (profile == null) depth.toFloat() else 64f).put(if (profile == null) 0f else 1f)
}
