package mods.eln.config

/** Immutable multipliers shared by the client and the integrated server. */
class LiveBalance internal constructor(config: JsonConfig? = null) {
    private fun factor(config: JsonConfig?, path: String) =
        config?.getDoubleOrElse(path, 1.0)?.takeIf { it.isFinite() && it > 0 } ?: 1.0

    @JvmField val solar = factor(config, "balance.generators.solarPanelPowerFactor")
    @JvmField val wind = factor(config, "balance.generators.windTurbinePowerFactor")
    @JvmField val water = factor(config, "balance.generators.waterTurbinePowerFactor")
    @JvmField val steamBoiler = factor(config, "balance.generators.steamBoilerOutputFactor")
    @JvmField val heat = factor(config, "balance.generators.heatTurbinePowerFactor")
    @JvmField val fuel = factor(config, "balance.generators.fuelGeneratorPowerFactor")
    @JvmField val battery = factor(config, "balance.storage.batteryCapacityFactor")
    @JvmField val cable = factor(config, "balance.cables.powerFactor")

    companion object {
        @Volatile @JvmField var current = LiveBalance()
    }
}
