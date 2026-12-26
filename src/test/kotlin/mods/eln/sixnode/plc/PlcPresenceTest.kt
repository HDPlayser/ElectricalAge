package mods.eln.sixnode.plc

import java.io.File
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlcPresenceTest {
    private val source = File("docs/advanced-plc-presence.js").readText()

    @Test fun functionRegistersRadioInputThroughRuntime() {
        val runtime = PlcRuntime(PlcProgram("""
            function forward(input, output) {
                var record = { last: null };
                AttachEventHandler(wirelessChannel(input), (v, old) => {
                    record.last = v;
                    setWirelessChannel(output, record.last);
                });
            }
            forward("Sensor", "Display");
        """), Executor { it.run() })
        val pins = DoubleArray(CHANNELS)
        runtime.tick(pins)
        runtime.tick {
            assertEquals(setOf("Sensor"), runtime.wirelessInputs)
            PlcInputs(pins, mapOf("Sensor" to 0.7))
        }
        runtime.tick(pins)
        assertEquals(0.7, runtime.wirelessOutputs["Display"])
    }

    @Test fun sensorsShareOnlyTheirTargetRamp() {
        val plc = PlcProgram(source.substringBeforeLast("AttachPresenceToChannels(") + """
            AttachPresenceToChannels("A", "Hall", 300, 0.13);
            AttachPresenceToChannels("B", "Hall", 900, 0.13);
            AttachPresenceToChannels("A", "Room", 300, 0.8);
        """)
        val pins = DoubleArray(CHANNELS)
        plc.scan(pins, mapOf("A" to 1.0))
        repeat(2) { plc.scan(pins) }
        plc.scan(pins, mapOf("B" to 1.0))
        plc.scan(pins)
        assertEquals(0.05, plc.wirelessOutputs["Hall"])
        repeat(8) { plc.scan(pins) }
        assertEquals(0.13, plc.wirelessOutputs["Hall"])
        assertEquals(0.0, plc.wirelessOutputs["Room"])
    }

    @Test fun losingMotionDoesNotCancelRampOrHold() {
        val plc = PlcProgram(source)
        val pins = DoubleArray(CHANNELS)
        plc.scan(pins, mapOf("Praesenz" to 0.24))
        plc.scan(pins, mapOf("Praesenz" to 0.0))
        assertTrue(plc.logSnapshot.any { "Praesenz Ruhe" in it })
        repeat(63) { plc.scan(pins) }
        assertEquals(0.8, plc.wirelessOutputs["Licht"])
        repeat(536) {
            plc.scan(pins)
            assertEquals(0.8, plc.wirelessOutputs["Licht"])
        }
        assertTrue(plc.logSnapshot.any { "Timer abgelaufen" in it })
        repeat(16) { step ->
            repeat(4) { plc.scan(pins) }
            assertEquals((15 - step) * 0.05, plc.wirelessOutputs.getValue("Licht"), 1e-9)
        }
        assertTrue(plc.logSnapshot.last().endsWith("Licht Aus"))
    }

    @Test fun presenceCycle() {
        val pins = DoubleArray(CHANNELS)
        fun PlcProgram.step(signal: Double = 1.0): Double {
            scan(pins, mapOf("Praesenz" to signal))
            return wirelessOutputs["Licht"] ?: 0.0
        }
        val plc = PlcProgram(source)
        plc.step()
        repeat(3) { plc.step(0.0) }
        assertEquals(0.05, plc.step())
        repeat(599) { plc.step() }
        assertEquals(0.8, plc.step(0.0))
        repeat(3) { assertEquals(0.8, plc.step(0.0)) }
        assertEquals(0.75, plc.step(0.0))
        assertEquals(0.75, plc.step())
        repeat(4) { plc.step() }
        assertEquals(0.8, plc.wirelessOutputs["Licht"])

        val short = PlcProgram(source.replace("30000", "450"))
        repeat(9) { short.step() }
        assertEquals(0.1, short.step())
        repeat(3) { short.step() }
        assertEquals(0.05, short.step())
        repeat(4) { short.step() }
        assertEquals(0.0, short.step())
    }
}
