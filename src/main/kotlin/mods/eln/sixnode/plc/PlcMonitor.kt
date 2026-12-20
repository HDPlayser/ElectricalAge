package mods.eln.sixnode.plc

import mods.eln.api.v1.electrical.ElectricalIntegration.SignalBusChannel
import kotlin.math.roundToInt

internal object PlcMonitor {
    // One signed Minecraft window property stores both mode and level, including output zero.
    fun encode(level: Double, input: Boolean): Int {
        val n = (level.coerceIn(0.0, 1.0) * 10000).roundToInt()
        return if (input) n else -1 - n
    }

    fun level(encoded: Int) = (if (encoded < 0) -1 - encoded else encoded) / 10000.0
    fun normalized(encoded: Int): String {
        if (encoded == Int.MIN_VALUE) return "--"
        val n = (level(encoded) * 100).roundToInt()
        return "${n / 100}.${n / 10 % 10}${n % 10}"
    }

    fun percent(encoded: Int): String {
        val n = (level(encoded) * 1000).roundToInt()
        return "${n / 10}.${n % 10}%"
    }

    val names = SignalBusChannel.values().sortedByDescending { it.id }.map { it.name.lowercase() }
    val colors = intArrayOf(0x171717, 0xD94B45, 0x50944A, 0x986039, 0x4863CA, 0x9E49BA, 0x28A6AA,
        0xB7BABF, 0x64666A, 0xF796B7, 0x90D334, 0xF5D647, 0x65C9F0, 0xE66AD8, 0xF09736, 0xFFFFFF)

    fun panelWidth(width: Int) = if (width >= 440) 202 else 136
}
