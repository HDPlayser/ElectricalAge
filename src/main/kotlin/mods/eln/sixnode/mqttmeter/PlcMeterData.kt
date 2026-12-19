package mods.eln.sixnode.mqttmeter

import mods.eln.mqtt.MqttMeterRegistry
import mods.eln.node.NodeManager
import mods.eln.node.six.SixNode

/** Only this immutable sample crosses from the simulation to the PLC thread. */
internal data class PlcMeterData(
    val meterId: String, val available: Boolean = false, val enabled: Boolean = false,
    val voltage: Double = 0.0, val current: Double = 0.0, val power: Double = 0.0,
    val energy: Double = 0.0, val time: Double = 0.0,
    val meterName: String = "", val serverName: String = "", val dimensionName: String = "",
    val dimension: Int = 0, val x: Int = 0, val y: Int = 0, val z: Int = 0
) {
    fun number(field: String): Double = when (field) {
        "available" -> if (available) 1.0 else 0.0
        "enabled", "status" -> if (enabled) 1.0 else 0.0
        "voltage" -> voltage
        "current", "currentAmps" -> current
        "power", "powerWatts" -> power
        "energy", "energyKJ" -> energy
        "energyWh" -> energy / 3.6
        "time", "timeSeconds" -> time
        "dimension" -> dimension.toDouble()
        "x" -> x.toDouble()
        "y" -> y.toDouble()
        "z" -> z.toDouble()
        "meterId" -> meterId.toDoubleOrNull() ?: 0.0
        else -> error(field)
    }

    fun text(field: String): String = when (field) {
        "meterId" -> meterId
        "name", "meterName" -> meterName
        "serverName" -> serverName
        "level", "dimensionName" -> dimensionName
        "pos" -> "$x,$y,$z"
        else -> number(field).toString()
    }

    companion object {
        val numbers = setOf("available", "status", "enabled", "voltage", "power", "current", "energy",
            "time", "powerWatts", "currentAmps", "energyKJ", "energyWh", "timeSeconds", "meterId",
            "dimension", "x", "y", "z")
        val fields = numbers + setOf("name", "meterName", "serverName", "level", "dimensionName", "pos")

        fun resolve(id: String): MqttEnergyMeterElement? {
            val at = MqttMeterRegistry.location(id) ?: return null
            val node = NodeManager.instance?.getNodeFromCoordonate(at) as? SixNode ?: return null
            return node.sideElementList.filterIsInstance<MqttEnergyMeterElement>().singleOrNull { it.plcId == id }
        }
    }
}
