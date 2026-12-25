package mods.eln.transparentnode

import net.minecraft.nbt.NBTTagCompound
import kotlin.math.sqrt

internal class BuckBoostControl {
    private companion object {
        const val THROTTLE_CELSIUS = 120.0
        const val SHUTDOWN_CELSIUS = THROTTLE_CELSIUS + 20.0
    }

    private val keys = arrayOf("fixedVoltage", "minimumVoltage", "maximumVoltage")
    val values = doubleArrayOf(50.0, 0.0, 200.0)

    fun set(index: Int, voltage: Double): Boolean {
        if (index !in values.indices || voltage !in 0.0..120_000.0) return false
        if (index == 1 && voltage > values[2] || index == 2 && voltage < values[1]) return false
        values[index] = voltage
        return true
    }

    fun read(nbt: NBTTagCompound) {
        if (nbt.hasKey(keys[0])) set(0, nbt.getDouble(keys[0]))
        if (!nbt.hasKey(keys[1]) || !nbt.hasKey(keys[2])) return
        val low = nbt.getDouble(keys[1])
        val high = nbt.getDouble(keys[2])
        if (low in 0.0..high && high <= 120_000.0) {
            values[1] = low
            values[2] = high
        }
    }

    fun write(nbt: NBTTagCompound) {
        for (i in keys.indices) nbt.setDouble(keys[i], values[i])
    }

    fun target(connected: Boolean, signal: Double): Double {
        if (!connected) return values[0]
        val fraction = if (signal.isFinite()) signal.coerceIn(0.0, 1.0) else 0.0
        return values[1] + fraction * (values[2] - values[1])
    }

    private val efficiency = 0.95
    var throttling = false
        private set
    fun loss(outputPower: Double) = outputPower / efficiency - outputPower

    fun solve(input: OneWayDcDcThevenin, output: OneWayDcDcThevenin, target: Double, temperature: Double): OneWayDcDcTransfer? {
        throttling = temperature >= SHUTDOWN_CELSIUS
        if (target <= 0.0 || throttling || input.voltage <= 0.0 || output.resistance <= 0.0) return null
        // At a ratio limit k, solve Vin * (Voc - Vin) / Rin = Vout * Iout / efficiency
        // with Vout = k * Vin. This accounts for input sag under load.
        val r = input.resistance.coerceAtLeast(0.0) / (efficiency * output.resistance)
        fun boundary(k: Double) = k * (input.voltage + k * r * output.voltage) / (1.0 + k * k * r)
        val low = boundary(VariableDcDcProcess.MIN_RATIO)
        val boostLimit = boundary(VariableDcDcProcess.MAX_RATIO)
        // The source solver uses the stable branch (Vin >= Voc / 2). A ratio
        // intersection below it is unreachable: source power limits us first.
        val high = if (boostLimit < VariableDcDcProcess.MAX_RATIO * input.voltage / 2.0) {
            120_000.0
        } else {
            minOf(boostLimit, 120_000.0)
        }
        if (high < low || !high.isFinite() || !low.isFinite()) return null
        val voltage = target.coerceIn(low, high)
        var result = OneWayDcDcMath.solve(input, output, voltage / input.voltage, voltage, efficiency) ?: return null
        // Blend into the existing dissipation limit over the first 10 degrees.
        if (temperature > THROTTLE_CELSIUS) {
            val limit = (SHUTDOWN_CELSIUS - temperature) * 10.0 / loss(1.0)
            if (result.power > limit) {
                val x = ((temperature - THROTTLE_CELSIUS) / 10.0).coerceAtMost(1.0)
                val blend = x * x * (3.0 - 2.0 * x)
                val power = limit + (result.power - limit) * (1.0 - blend)
                throttling = true
                val v = output.voltage
                val limited = (v + sqrt(v * v + 4.0 * power * output.resistance)) / 2.0
                result = OneWayDcDcMath.solve(input, output, limited / input.voltage, limited, efficiency) ?: return null
            }
        }
        if (result.outputSourceVoltage < result.inputSourceVoltage * VariableDcDcProcess.MIN_RATIO - 1e-8) return null
        return result
    }
}
