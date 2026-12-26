package mods.eln.item.lampitem

import mods.eln.misc.Utils
import net.minecraft.item.ItemStack
import kotlin.math.roundToInt

internal data class LedWhite(val kelvin: Int = 4000, val percent: Int = 100) {
    // Piecewise interpolation of warm, neutral, daylight and cool white in display RGB.
    val rgb: Int get() {
        val i = ((kelvin - 2000) / 2000).coerceIn(0, 2)
        val fraction = (kelvin - 2000 - i * 2000) / 2000.0
        fun channel(shift: Int): Int {
            val a = colors[i] shr shift and 255
            val b = colors[i + 1] shr shift and 255
            return (a + (b - a) * fraction).roundToInt()
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    val surfaceRgb: Int get() = surfaceColor(100)

    fun surfaceColor(signalPercent: Int): Int {
        val scale = kotlin.math.sqrt(intensity(signalPercent))
        val color = rgb
        fun channel(shift: Int) = ((color shr shift and 255) * scale).roundToInt() shl shift
        return channel(16) or channel(8) or channel(0)
    }

    fun intensity(signalPercent: Int) = percent * signalPercent.coerceIn(0, 100) / 10000.0

    fun dim(level: Int, signalPercent: Int = 100): Int {
        val output = level * intensity(signalPercent)
        return if (output <= 0.0) 0 else output.roundToInt().coerceAtLeast(1)
    }

    fun pack() = kelvin * 128 + percent

    fun save(stack: ItemStack?) {
        val lamp = Utils.getItemObject(stack) as? LampDescriptor ?: return
        if (!lamp.multicolor || stack == null) return
        if (!stack.hasTagCompound()) stack.tagCompound = lamp.getDefaultNBT()
        stack.tagCompound.setInteger(KEY, pack())
    }

    companion object {
        private const val KEY = "elnLedWhite"
        private val colors = intArrayOf(0xff8938, 0xffd2a6, 0xfff5ef, 0xc3daff)

        fun unpack(value: Int): LedWhite? {
            val k = value / 128
            val pct = value % 128
            return if (k in 2000..8000 && pct in 0..100) LedWhite(k, pct) else null
        }

        fun read(stack: ItemStack?): LedWhite? {
            if ((Utils.getItemObject(stack) as? LampDescriptor)?.multicolor != true) return null
            return unpack(stack?.tagCompound?.getInteger(KEY) ?: 0) ?: LedWhite()
        }
    }
}
