package mods.eln.sixnode.plc

import mods.eln.misc.Coordinate
import mods.eln.sixnode.wirelesssignal.IWirelessSignalTx
import mods.eln.sixnode.wirelesssignal.WirelessUtils
import mods.eln.sixnode.wirelesssignal.tx.WirelessSignalTxElement

/** Accessed only by the simulation thread. Receivers may retain transmitters until their next refresh. */
internal class PlcRadio(private val at: Coordinate, private val range: Int) {
    private inner class Sender(private val name: String) : IWirelessSignalTx {
        var level = 0.0
        override fun getCoordinate() = at
        override fun getRange(): Int = this@PlcRadio.range
        override fun getChannel() = name
        override fun getValue() = level
    }

    private val senders = mutableMapOf<String, Sender>()
    private val receivers = mutableMapOf<String, Set<IWirelessSignalTx>>()
    private val known = mutableMapOf<String, List<IWirelessSignalTx>>()
    private var refresh = 0

    fun update(outputs: Map<String, Double>, inputs: Set<String>): Map<String, Double> {
        for ((name, value) in outputs) {
            val sender = senders.getOrPut(name) {
                refresh = 0
                Sender(name).also { WirelessSignalTxElement.channelRegister(it) }
            }
            sender.level = value
        }
        if (inputs.isEmpty()) return emptyMap()
        if (refresh-- <= 0 || inputs.any { known[it] != WirelessSignalTxElement.channelMap[it].orEmpty() }) {
            refresh = 19
            val found = HashMap<String, HashSet<IWirelessSignalTx>>()
            val strength = HashMap<IWirelessSignalTx, Double>()
            for (name in inputs) {
                known[name] = WirelessSignalTxElement.channelMap[name].orEmpty().toList()
                WirelessUtils.getTx(WirelessUtils.buildSpot(at, name, 0), found, strength)
                receivers[name] = found[name].orEmpty()
            }
        }
        return inputs.associateWith { name ->
            receivers[name].orEmpty().maxOfOrNull { it.value }?.coerceIn(0.0, 1.0) ?: 0.0
        }
    }

    fun close() {
        for (sender in senders.values) {
            sender.level = 0.0
            WirelessSignalTxElement.channelRemove(sender)
        }
        senders.clear()
        receivers.clear()
        known.clear()
        refresh = 0
    }
}
