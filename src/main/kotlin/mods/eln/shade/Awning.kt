package mods.eln.shade

import net.minecraft.init.Blocks
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import kotlin.math.*

internal const val AWNING = 3

internal fun fabricColor(stack: ItemStack?): Int? {
    if (stack == null || stack.stackSize <= 0 || stack.itemDamage !in 0..15) return null
    if (stack.item !== Item.getItemFromBlock(Blocks.wool) && stack.item !== Item.getItemFromBlock(Blocks.carpet)) return null
    return stack.itemDamage
}

internal data class AwningSettings(val length: Int = 4, val pitch: Int = 0, val color: Int = -1) {
    val hasFabric get() = color in 0..15
    fun valid() = length in 1..ROOF_REACH && pitch in 0..45 && color in -1..15

    fun goal(current: Double, percent: Double) =
        if (hasFabric) length * percent.coerceIn(0.0, 100.0) / 100.0 else current

    fun save(tag: NBTTagCompound) {
        tag.setInteger("fabricLength", length)
        tag.setInteger("fabricPitch", pitch)
        tag.setInteger("fabricColor", color)
    }

    companion object {
        fun load(tag: NBTTagCompound): AwningSettings {
            val settings = AwningSettings(tag.getInteger("fabricLength"), tag.getInteger("fabricPitch"),
                if (tag.hasKey("fabricColor")) tag.getInteger("fabricColor") else -1)
            return if (settings.valid()) settings else AwningSettings()
        }
    }
}

internal const val STORM_SECONDS = 30
internal const val DRY_SECONDS = 120

internal data class AwningWeather(val wet: Int = 0, val storm: Int = 0) {
    val broken get() = storm >= STORM_SECONDS

    fun second(exposed: Boolean, thunder: Boolean, fabric: Boolean): AwningWeather {
        val water = when {
            !fabric -> 0
            exposed -> min(DRY_SECONDS, wet + 6)
            else -> max(0, wet - 1)
        }
        val stress = when {
            broken -> STORM_SECONDS
            exposed && thunder && fabric -> storm + 1
            else -> 0
        }
        return AwningWeather(water, stress)
    }
}

internal fun fabricWave(distance: Double, drop: Double, gust: Double): Double {
    if (distance <= 0 || distance >= drop) return 0.0
    return .012 * gust * sin(PI * distance / drop) * min(1.0, drop)
}

// Two equal links pivot inward. Leave a small bend at full travel and
// 5 cm clearance per elbow at the center when the arms fold into the case.
internal class AwningArm(drop: Double, width: Int, length: Int) {
    val half = drop / 2
    private val fullLink = max(length.toDouble(), drop) * .5 / cos(Math.toRadians(7.0))
    val folded = min(fullLink, width * .5 - .115)
    val telescopic = folded < fullLink

    // A short case limits lateral travel. Only then does the link grow as it opens.
    val inset = folded * sqrt(1.0 - (half / fullLink).pow(2))
    val span = if (telescopic) hypot(inset, half) else fullLink
    val yaw = atan2(inset, half)
}
