package mods.eln.sixnode.electricalcable

import mods.eln.config.JsonConfig

internal enum class CableHeatDamage { CONDUCTOR, INSULATION }

internal fun cableHeatDamage(
    config: JsonConfig,
    temperature: Double,
    conductorLimit: Double,
    insulationLimit: Double?
): CableHeatDamage? = when {
    temperature >= conductorLimit && config.getBooleanOrElse("gameplay.hazards.conductorMelting", true) ->
        CableHeatDamage.CONDUCTOR
    insulationLimit != null && temperature >= insulationLimit &&
        config.getBooleanOrElse("gameplay.hazards.insulationBurnout", true) -> CableHeatDamage.INSULATION
    else -> null
}
