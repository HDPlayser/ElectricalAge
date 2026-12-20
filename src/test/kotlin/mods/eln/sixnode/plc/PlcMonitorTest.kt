package mods.eln.sixnode.plc

import kotlin.test.*
import org.lwjgl.input.Keyboard

class PlcMonitorTest {
    @Test fun signedWindowPropertiesIncludeZeroAndFullScale() {
        for (input in listOf(true, false)) for (i in 0..10000) {
            val value = i / 10000.0
            val wire = PlcMonitor.encode(value, input).toShort().toInt()
            assertEquals(input, wire >= 0)
            assertEquals(value, PlcMonitor.level(wire))
        }
        assertEquals("1.00", PlcMonitor.normalized(-10001))
        assertEquals("0.00", PlcMonitor.normalized(-1))
        assertEquals("0.50", PlcMonitor.normalized(5000))
        assertEquals("50.0%", PlcMonitor.percent(5000))
        assertEquals("100.0%", PlcMonitor.percent(-10001))
        assertEquals("--", PlcMonitor.normalized(Int.MIN_VALUE))
        assertEquals("black", PlcMonitor.names[0])
        assertEquals("red", PlcMonitor.names[1])
        assertEquals("white", PlcMonitor.names[15])
    }

    @Test fun germanAltGrBracketsAndLiteralCharacters() {
        assertEquals('{', plcAltGrCharacter('\u0000', Keyboard.KEY_7))
        assertEquals('}', plcAltGrCharacter('0', Keyboard.KEY_0))
        assertEquals('[', plcAltGrCharacter('8', Keyboard.KEY_8))
        assertEquals(']', plcAltGrCharacter('9', Keyboard.KEY_9))
        for (c in "{}[]|\\@~") assertEquals(c, plcAltGrCharacter(c, Keyboard.KEY_NONE))
        assertNull(plcAltGrCharacter('\u0000', Keyboard.KEY_RMENU))
    }
}
