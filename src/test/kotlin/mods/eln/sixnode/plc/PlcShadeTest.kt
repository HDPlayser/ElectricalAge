package mods.eln.sixnode.plc

import mods.eln.shade.ShadeSender
import mods.eln.shade.approach
import mods.eln.shade.channelName
import mods.eln.shade.curtainMeta
import mods.eln.shade.travelTilt
import mods.eln.shade.ShadeMount
import mods.eln.shade.roofMeta
import mods.eln.shade.blocksRain
import mods.eln.shade.heldShadeCommand
import kotlin.test.*

class PlcShadeTest {
    @Test fun holdingDownClosesSlatsEvenAtTheLowerStop() {
        var height = 100.0
        var angle = 0.0
        heldShadeCommand(up = false) { tilt, value ->
            if (tilt) angle = value else height = value
        }
        assertEquals(100.0, height)
        assertEquals(80.0, travelTilt(100.0, height, angle))
        heldShadeCommand(up = true) { tilt, value ->
            if (tilt) angle = value else height = value
        }
        assertEquals(0.0, height)
        assertEquals(-80.0, travelTilt(0.0, height, angle))
    }

    @Test fun canopyStopsRainOnlyAtClosedSlatAnglesOrWithRoller() {
        for (angle in listOf(-80.0, 80.0)) assertTrue(blocksRain(2, angle))
        for (angle in listOf(-79.9, -45.0, 0.0, 45.0, 79.9)) assertFalse(blocksRain(2, angle))
        assertTrue(blocksRain(1, 0.0))
        assertFalse(blocksRain(0, 0.0))
    }

    @Test fun roofExtendsAwayFromEveryWallAndPreservesLegacyMounts() {
        for (meta in 0..3) assertEquals(ShadeMount.VERTICAL, ShadeMount.fromMeta(meta))
        val faces = listOf(ShadeMount.VERTICAL, ShadeMount.VERTICAL, ShadeMount.NORTH,
            ShadeMount.SOUTH, ShadeMount.WEST, ShadeMount.EAST)
        for ((face, expected) in faces.withIndex()) {
            val meta = ShadeMount.placement(face)
            assertEquals(expected, ShadeMount.fromMeta(meta))
            if (expected.horizontal) {
                assertEquals(12 + (meta and 3), roofMeta(2.5, 1, meta))
                assertEquals(4 + (meta and 3), roofMeta(2.5, 3, meta))
                assertNull(roofMeta(2.5, 4, meta))
                assertNull(roofMeta(2.0, 3, meta))
            }
        }
    }

    @Test fun travelSetsTiltAndStationarySlatsCanReopen() {
        assertEquals(80.0, travelTilt(0.0, 3.0, -80.0))
        assertEquals(80.0, travelTilt(3.0, 3.0, 80.0))
        assertEquals(75.0, travelTilt(3.0, 3.0, 75.0))
        assertEquals(-80.0, travelTilt(3.0, 1.0, 75.0))
        assertEquals(-80.0, travelTilt(1.0, 1.0, -90.0))
    }

    @Test fun namedChannelsOnly() {
        assertEquals("", channelName("  "))
        assertEquals("", channelName("16"))
        assertFailsWith<PlcError> { PlcProgram("""tick { setShadePosition("16", 50); }""") }
        assertEquals("West 1", channelName(" West 1 "))
        assertEquals(64, channelName("x".repeat(90)).length)
    }

    @Test fun collisionOnlyCoversTheExtendedCellsOnEachAxis() {
        assertNull(curtainMeta(0.0, 1, 0))
        assertEquals(14, curtainMeta(1.5, 1, 0))
        assertEquals(6, curtainMeta(1.5, 2, 2))
        assertEquals(7, curtainMeta(1.5, 2, 3))
        assertNull(curtainMeta(1.5, 3, 0))
        var drop = 0.0
        repeat(20) { drop = approach(drop, 3.0, .05) }
        assertNull(curtainMeta(drop, 2, 1))
    }

    @Test fun independentOutputsAndManualStop() {
        val program = PlcProgram("""
            tick {
                setShadePosition("West 1", 100);
                setShadeAngle("West 1", 45);
                setWirelessChannel("West 1", 0.3);
            }
        """)
        val sender = ShadeSender()
        val messages = mutableListOf<Triple<String, Boolean, Double>>()
        fun emit(values: Map<Pair<String, Boolean>, Double>) =
            sender.update(values) { name, tilt, value -> messages.add(Triple(name, tilt, value)) }
        repeat(3) {
            program.scan(DoubleArray(CHANNELS))
            emit(program.shadeOutputs)
        }
        assertEquals(0.3, program.wirelessOutputs["West 1"])
        assertEquals(listOf(Triple("West 1", false, 100.0), Triple("West 1", true, 45.0)), messages)
        // Manual stop followed by an angle change must not repeat the drive command.
        messages.clear()
        emit(program.shadeOutputs + (("West 1" to true) to 60.0))
        assertEquals(listOf(Triple("West 1", true, 60.0)), messages)
        emit(mapOf(("West 1" to true) to 60.0, ("West 1" to false) to 20.0))
        assertEquals(Triple("West 1", false, 20.0), messages.last())
    }

    @Test fun boundsAndTravel() {
        val p = PlcProgram("""tick { setShadePosition("A", -1); setShadeAngle("B", 110); setShadeAngle("C", -95); }""")
        p.scan(DoubleArray(CHANNELS))
        assertEquals(0.0, p.shadeOutputs["A" to false])
        assertEquals(80.0, p.shadeOutputs["B" to true])
        assertEquals(-80.0, p.shadeOutputs["C" to true])
        assertEquals(0.05, approach(0.0, 3.0, .05))
        assertEquals(3.0, approach(2.99, 3.0, .05))
        assertEquals(0.0, approach(.01, 0.0, .05))
    }
}
