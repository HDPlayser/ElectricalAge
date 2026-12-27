package mods.eln.shade

import net.minecraft.util.MathHelper
import kotlin.math.PI
import kotlin.math.abs

// Keep the clock in double precision until the phase is small enough for the sine table.
internal fun windPhase(ticks: Long, partial: Float, y: Int, plane: Int, speed: Double): Float =
    (((ticks + partial.toDouble()) * speed + y * .73 + plane * 1.37) % (2 * PI)).toFloat()

internal fun windAmplitude(rain: Float, thunder: Float): Double =
    1.2 + 2.3 * rain + 4.5 * thunder

internal fun slatGust(slow: Float, fast: Float, distance: Float): Double =
    .68 * MathHelper.sin(slow - distance * 1.6f) + .32 * MathHelper.sin(fast - distance * 3.1f)

internal fun windTilt(angle: Double, gust: Double): Double {
    // At the mechanical stops the slats can still tremble, but cannot turn beyond the limit.
    val freedom = ((SLAT_LIMIT - abs(angle)) / 20.0).coerceIn(0.08, 1.0)
    return slatAngle(angle + gust * freedom)
}
