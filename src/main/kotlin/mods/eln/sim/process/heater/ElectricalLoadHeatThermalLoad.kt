package mods.eln.sim.process.heater

import mods.eln.sim.ElectricalLoad
import mods.eln.sim.IProcess
import mods.eln.sim.ThermalLoad

class ElectricalLoadHeatThermalLoad @JvmOverloads constructor(
    var resistor: ElectricalLoad, var load: ThermalLoad, private val cable: Boolean = false
) : IProcess {
    private var maxDeltaTPerSecond: Double? = null

    fun limitTemperatureRate(maxDeltaTPerSecond: Double): ElectricalLoadHeatThermalLoad {
        this.maxDeltaTPerSecond = maxDeltaTPerSecond
        return this
    }

    override fun process(time: Double) {
        if (resistor.isNotSimulated) return
        // Joule heating scales with I². A double rating allows twice the current at the same temperature.
        val current = if (cable) resistor.current / mods.eln.config.LiveBalance.current.cable else resistor.current
        var power = current * current * resistor.serialResistance * 2
        maxDeltaTPerSecond
            ?.takeIf { it.isFinite() && it > 0 && load.heatCapacity > 0 }
            ?.let { limit ->
                val maxPower = limit * load.heatCapacity
                power = power.coerceIn(-maxPower, maxPower)
            }
        load.movePowerTo(power)
    }
}
