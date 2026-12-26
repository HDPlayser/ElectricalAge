package mods.eln.sixnode.lampsocket

import mods.eln.item.lampitem.LedWhite
import mods.eln.misc.Coordinate
import mods.eln.sixnode.lampsupply.LampChannel
import mods.eln.sixnode.wirelesssignal.IWirelessSignalTx
import mods.eln.sixnode.wirelesssignal.aggregator.*
import kotlin.test.*

class WirelessDimmerTest {
    private fun sender(level: Double) = object : IWirelessSignalTx {
        override fun getValue() = level
        override fun getRange() = 32
        override fun getChannel() = "Home"
        override fun getCoordinate(): Coordinate = error("No world required")
    }

    @Test fun analogAndSwitchedLampsShareOneChannel() {
        val channel = LampChannel()
        for (percent in listOf(0, 10, 25, 49, 50, 75, 100)) {
            val switched = channel.update("Home", listOf(sender(percent / 100.0)), BiggerAggregator())
            assertEquals(percent >= 50, switched)
            assertEquals(percent, channel.percent)
        }
        channel.update("Home", listOf(sender(.5)), BiggerAggregator())
        assertEquals(7, LedWhite().dim(14, channel.percent))
        assertEquals(3, LedWhite().dim(6, channel.percent))
        assertEquals(.4, LedWhite(percent = 80).intensity(channel.percent), .00001)
        assertEquals(0, LedWhite().dim(14, 0))
        assertEquals(0, LedWhite(percent = 0).dim(14, 100))
    }

    @Test fun toggleKeepsItsLatchAndExposesTheLiveSignal() {
        val channel = LampChannel()
        val toggle = ToogleAggregator()
        fun sample(level: Double) = channel.update("Home", listOf(sender(level)), toggle)
        assertFalse(sample(0.0))
        assertTrue(sample(1.0))
        assertTrue(sample(.25))
        assertEquals(25, channel.percent)
        assertFalse(sample(1.0))
        assertEquals(100, channel.percent)
    }

    @Test fun multipleSendersAndMissingSignals() {
        val channel = LampChannel()
        val signals = listOf(sender(.25), sender(.75))
        channel.update("Home", signals, SmallerAggregator())
        assertEquals(25, channel.percent)
        channel.update("Home", signals, BiggerAggregator())
        assertEquals(75, channel.percent)
        for (name in listOf("", "TRUE", "false", "Home")) {
            channel.update(name, null, BiggerAggregator())
            assertEquals(if (name == "" || name == "TRUE") 100 else 0, channel.percent)
        }
    }
}
