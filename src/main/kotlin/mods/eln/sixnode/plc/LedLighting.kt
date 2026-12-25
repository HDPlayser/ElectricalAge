package mods.eln.sixnode.plc

import mods.eln.Eln
import mods.eln.lightblock.LightBlockEntity
import mods.eln.misc.Coordinate
import mods.eln.misc.Direction
import mods.eln.misc.NominalVoltage
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.*

internal const val LED_VOLTAGE = NominalVoltage.V240
internal const val LED_MIN_VOLTAGE = LED_VOLTAGE * 0.75

internal fun ledResistance(power: Double) = if (power > 0) LED_VOLTAGE * LED_VOLTAGE / power else 0.0
internal fun ledActualPower(power: Double, voltage: Double) = power * (voltage / LED_VOLTAGE).pow(2)

internal const val SET_WATTS: Byte = 3
internal const val SET_DIMMER: Byte = 4
internal const val SET_ANGLE: Byte = 5
internal const val SET_DIFFUSER: Byte = 6
internal const val SET_BEAM: Byte = 7

internal fun ledLimit() = Eln.config.getDoubleOrElse("machines.ledController.maxWattsPerStrip", 500.0)
    .takeIf { it.isFinite() && it > 0 } ?: 500.0

internal fun intensity(rgb: Int) = maxOf(rgb shr 16 and 255, rgb shr 8 and 255, rgb and 255)

internal fun dimPixel(rgb: Int, percent: Int): Int {
    fun scale(v: Int) = if (v == 0 || percent == 0) 0 else max(1, (v * percent + 50) / 100)
    return (scale(rgb shr 16 and 255) shl 16) or (scale(rgb shr 8 and 255) shl 8) or scale(rgb and 255)
}

internal data class LedSettings(
    var watts: Double = 4.0,
    var brightness: Int = 100,
    var angle: Int = 90,
    var diffuser: Boolean = false,
    var beam: Boolean = false
) {
    fun validate(limit: Double) {
        watts = if (watts.isFinite()) watts.coerceIn(0.0, limit) else min(4.0, limit)
        brightness = brightness.coerceIn(0, 100)
        angle = angle.coerceIn(15, 180)
    }

    fun power(equivalentStrips: Double) = watts * equivalentStrips * brightness / 100.0

    fun write(out: DataOutputStream) {
        out.writeDouble(watts)
        out.writeByte(brightness)
        out.writeByte(angle)
        out.writeBoolean(diffuser)
        out.writeBoolean(beam)
    }

    companion object {
        fun read(input: DataInputStream) = LedSettings(input.readDouble(), input.readUnsignedByte(),
            input.readUnsignedByte(), input.readBoolean(), input.readBoolean())
    }
}

internal fun equivalentStrips(frame: IntArray?, color: Int, count: Int) =
    if (frame == null) count * intensity(color) / 255.0
    else frame.sumOf(::intensity) / (255.0 * PIXELS)

// Block light is quantized. Keep a positive level along the entire throw even when dimmed.
internal fun beamLevel(watts: Double, angle: Int): Int {
    if (watts <= 0) return 0
    return (15 * sqrt(watts / 50.0 * 90 / angle)).roundToInt().coerceIn(1, 15)
}

// Two direction bytes have six unused bits apiece. Keep the packet length and
// the two low direction bits unchanged. Zero metadata is the legacy format.
internal fun tubeOptics(settings: LedSettings): Int {
    val angle = if (settings.beam) settings.angle else 0
    val level = if (settings.beam) beamLevel(settings.watts, settings.angle) else 15
    return (level shl 8) or angle
}

internal fun tubeDirections(input: Int, output: Int, optics: Int): Int =
    ((input or ((optics and 63) shl 2)) shl 8) or output or ((optics shr 6) shl 2)

internal fun readTubeOptics(input: Int, output: Int) = (input shr 2) or ((output shr 2) shl 6)

internal const val BEAM_PERIOD = 6

// Sample a fan perpendicular to the strip. The cap bounds work even at 180 degrees.
internal data class LedRay(val slope: Double, val limit: Int)

internal fun fanOffsets(angle: Int): List<LedRay> {
    val slope = if (angle == 180) 24.0 else tan(Math.toRadians(angle / 2.0))
    val steps = ceil(min(24.0, slope * 64) / 6).toInt()
    return (-steps..steps).map { i ->
        LedRay(slope * i / steps, 24 * abs(i) / steps)
    }
}

internal fun projectLed(at: Coordinate, normal: Direction, across: Direction, rays: List<LedRay>, level: Int) {
    val world = at.world()
    val pos = intArrayOf(at.x, at.y, at.z)
    fun place() = LightBlockEntity.addLight(world, pos[0], pos[1], pos[2], level, BEAM_PERIOD + 2)
    for (ray in rays) {
        pos[0] = at.x
        pos[1] = at.y
        pos[2] = at.z
        val lateral = if (ray.slope < 0) across.inverse else across
        walkBeam(ray, { sideways ->
            val dir = if (sideways) lateral else normal
            dir.applyTo(pos, 1)
            val (x, y, z) = pos
            val clear = world.blockExists(x, y, z) && !world.getBlock(x, y, z).isOpaqueCube
            if (!clear) dir.applyTo(pos, -1)
            clear
        }, { place() })
    }
}

// Walk one cell at a time so even a steep ray cannot skip a wall.
internal inline fun walkBeam(ray: LedRay, advance: (Boolean) -> Boolean, place: () -> Unit) {
    var width = 0
    var distance = 0
    var sinceLight = 0
    while (distance < 64) {
        val sideways = width < min(ray.limit, (distance * abs(ray.slope)).roundToInt())
        if (!advance(sideways)) {
            if (sinceLight > 0) place()
            break
        }
        if (sideways) width++ else distance++
        if (++sinceLight >= 10 || distance == 64) {
            place()
            sinceLight = 0
        }
    }
}
