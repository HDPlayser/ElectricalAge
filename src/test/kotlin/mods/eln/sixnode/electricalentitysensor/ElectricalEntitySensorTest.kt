package mods.eln.sixnode.electricalentitysensor

import mods.eln.Eln
import mods.eln.sixnode.electricalcable.ElectricalCableDescriptor
import mods.eln.misc.Direction
import mods.eln.node.six.SixNode
import mods.eln.sixnode.wirelesssignal.tx.WirelessSignalTxElement
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class ElectricalEntitySensorTest {
    @Test
    fun sensorOnlyTransmitsOnTheSelectedChannel() {
        val saved = Eln.instance
        val cable = saved?.signalCableDescriptor
        try {
            if (saved == null) Eln.instance = Eln()
            Eln.instance.signalCableDescriptor = ElectricalCableDescriptor("test", null, "", true)
            checkChannels()
        } finally {
            Eln.instance.signalCableDescriptor = cable
            Eln.instance = saved
        }
    }

    private fun checkChannels() {
        val sensor = ElectricalEntitySensorElement(
            SixNode(), Direction.ZP, ElectricalEntitySensorDescriptor("Test Sensor", null, 8.0)
        )
        val channels = WirelessSignalTxElement.channelMap
        fun select(name: String) {
            val packet = ByteArrayOutputStream()
            DataOutputStream(packet).use {
                it.writeByte(ElectricalEntitySensorElement.SET_CHANNEL.toInt())
                it.writeUTF(name)
            }
            sensor.networkUnserialize(java.io.DataInputStream(packet.toByteArray().inputStream()))
        }

        try {
            assertFalse(channels.values.any { sensor in it })
            select("sensor-a")
            select("sensor-a")
            assertSame(sensor, channels.getValue("sensor-a").single())
            sensor.outputGateProcess.setOutputNormalized(0.35)
            assertEquals(0.35, sensor.value, 1e-6)
            select("sensor-b")
            assertFalse(channels.containsKey("sensor-a"))
            assertSame(sensor, channels.getValue("sensor-b").single())
            select("")
            assertFalse(channels.values.any { sensor in it })
            select("sensor-b")
        } finally {
            sensor.unload()
        }
        assertFalse(channels.values.any { sensor in it })
    }
}
