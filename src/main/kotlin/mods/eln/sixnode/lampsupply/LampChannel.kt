package mods.eln.sixnode.lampsupply

import mods.eln.sixnode.wirelesssignal.IWirelessSignalTx
import mods.eln.sixnode.wirelesssignal.aggregator.IWirelessSignalAggregator
import mods.eln.sixnode.wirelesssignal.aggregator.ToogleAggregator
import kotlin.math.roundToInt

/** Keep the switched output and the dimmer input separate on a shared supply. */
internal class LampChannel {
    var percent = 0
        private set

    fun update(name: String, senders: Collection<IWirelessSignalTx>?, aggregator: IWirelessSignalAggregator): Boolean {
        val output = when {
            name.isEmpty() || name.equals("true", true) -> 1.0
            name.equals("false", true) || senders.isNullOrEmpty() -> 0.0
            else -> {
                val switched = aggregator.aggregate(senders)
                // Toggle latches the digital output, but its input is still the strongest transmitter.
                val input = if (aggregator is ToogleAggregator) aggregator.inputValue else switched
                percent = if (input.isFinite()) (input.coerceIn(0.0, 1.0) * 100).roundToInt() else 0
                return switched >= .5
            }
        }
        percent = (output * 100).toInt()
        return output >= .5
    }
}
