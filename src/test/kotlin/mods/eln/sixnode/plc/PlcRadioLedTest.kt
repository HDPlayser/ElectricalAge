package mods.eln.sixnode.plc

import mods.eln.misc.Coordinate
import mods.eln.sixnode.wirelesssignal.tx.WirelessSignalTxElement
import java.util.concurrent.Executor
import kotlin.test.*

class PlcRadioLedTest {
    private val pins = DoubleArray(CHANNELS)

    @Test fun changesAndReadsShareSnapshot() {
        val program = PlcProgram("""
            let count = 0;
            AttachEventHandler(wirelessChannel("Halle 1"), (current, old) => {
                count = count + 1;
                analog(B, old);
                analog(C, current);
                setWirelessChannel("Antwort", current * 2);
            });
            tick {
                analog(A, count / 10);
                analog(D, getWirelessChannel('Halle 1'));
            }
        """)
        assertEquals(setOf("Halle 1"), program.wirelessInputs)
        program.scan(pins)
        program.scan(pins, mapOf("Halle 1" to 0.25))
        val stable = program.scan(pins, mapOf("Halle 1" to 0.25))
        assertEquals(0.2, stable[0])
        assertEquals(0.5, program.wirelessOutputs["Antwort"])
        val next = program.scan(pins, mapOf("Halle 1" to 0.8))
        assertEquals(0.25, next[16])
        assertEquals(0.8, next[32])
        assertEquals(0.8, next[48])
        assertEquals(1.0, program.wirelessOutputs["Antwort"])
        assertEquals(0.0, program.scan(pins)[32])
    }

    @Test fun nativeRadioRegistryRangeAggregationAndRemoval() {
        val name = "plc-test-unique"
        val a = PlcRadio(Coordinate(), 2)
        val b = PlcRadio(Coordinate(), 2)
        val rx = PlcRadio(Coordinate().apply { x = 1 }, 2)
        val far = PlcRadio(Coordinate().apply { x = 4 }, 2)
        fun listen(receiver: PlcRadio) = receiver.update(emptyMap(), setOf(name)).getValue(name)
        try {
            assertEquals(0.0, listen(rx))
            a.update(mapOf(name to 0.7), emptySet())
            b.update(mapOf(name to 0.4), emptySet())
            assertEquals(0.7, listen(rx))
            assertEquals(0.0, listen(far))
            a.update(mapOf(name to 0.1), emptySet())
            assertEquals(0.4, listen(rx))
            b.close()
            assertEquals(0.1, listen(rx))
        } finally {
            a.close()
            b.close()
            rx.close()
            far.close()
        }
        assertFalse(WirelessSignalTxElement.channelMap.containsKey(name))
    }

    @Test fun ledSizesReadbackAndInvalidIndices() {
        val p = PlcProgram("""
            digital(A, getLedBlocks(A) == 2 && getLedPixels(A) == 32);
            digital(B, getLedPixel(A, 15) == 255 && getLedPixel(A, 16) == 65280);
            setLedPixelOf(A, 31, 255, 0, 0);
            digital(C, getLedPixel(A, getLedPixels(A) - 1) == 16711680);
            digital(D, getLedPixel(A, 32) == -1 && getLedPixel(A, 1.5) == -1 &&
                getLedBlocks(B) == 0 && getLedPixels(B) == 0 && getLedPixel(B, 0) == -1);
        """)
        val pixels = IntArray(32).apply { this[15] = 255; this[16] = 65280 }
        val result = p.scan(pins, pixels = mapOf(0 to pixels))
        for (port in 0..3) assertEquals(1.0, result[port * 16])
    }

    @Test fun radioOutputIsPublishedWithTickWindow() {
        val runtime = PlcRuntime(PlcProgram("""
            setWirelessChannel("test", 0.5);
            digital(C, true);
        """), Executor { it.run() })
        runtime.tick(pins)
        assertTrue(runtime.wirelessOutputs.isEmpty())
        assertEquals(1.0, runtime.tick(pins)[32])
        assertEquals(0.5, runtime.wirelessOutputs["test"])
        runtime.tick(pins)
        assertEquals(0.5, runtime.wirelessOutputs["test"])
    }

    @Test fun invalidArgumentsRejected() {
        for (code in listOf("setWirelessChannel('', 1);", "let x = getLedPixels(E);",
            "let x = getWirelessChannel(A);", "let x = getLedPixel(A);")) {
            assertFailsWith<PlcError> { PlcProgram(code) }
        }
    }
}
