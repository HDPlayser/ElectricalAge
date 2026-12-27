package mods.eln.sixnode.plc

import mods.eln.shade.ShadeSender
import mods.eln.shade.ShadeOutput
import mods.eln.shade.approach
import mods.eln.shade.channelName
import mods.eln.shade.curtainMeta
import mods.eln.shade.cablesOnly
import mods.eln.shade.curtainCenter
import mods.eln.shade.GUIDE_HALF_DEPTH
import mods.eln.shade.travelTilt
import mods.eln.shade.ShadeMount
import mods.eln.shade.roofMeta
import mods.eln.shade.blocksRain
import mods.eln.shade.heldShadeCommand
import kotlin.test.*

class PlcShadeTest {
    @Test fun cablePassageLeavesDevicesAndSolidCoversBlocking() {
        val faces = arrayOf<String?>("power", null, "data", null, "thermal", null)
        assertTrue(cablesOnly(false, faces) { it != "device" })
        assertFalse(cablesOnly(true, faces) { true })
        faces[5] = "device"
        assertFalse(cablesOnly(false, faces) { it != "device" })
        assertFalse(cablesOnly(false, arrayOfNulls<String>(6)) { true })
    }

    @Test fun verticalGuidesTouchTheFacingWallAndFlipWithoutChangingAxis() {
        for (dir in 0..3) {
            val center = curtainCenter(dir)
            val flipped = dir xor 2
            assertEquals(1.0, center + curtainCenter(flipped), 1e-9)
            assertEquals(if (dir == 0 || dir == 3) 1.0 else 0.0,
                center + (if (center > .5) GUIDE_HALF_DEPTH else -GUIDE_HALF_DEPTH), 1e-9)
            assertEquals(curtainMeta(1.75, 2, dir), curtainMeta(1.75, 2, flipped))
        }
    }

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
        fun emit(values: Map<String, ShadeOutput>) =
            sender.update(values) { name, command ->
                messages.add(Triple(name, command.angle != null, command.position ?: command.angle!!))
            }
        repeat(3) {
            program.scan(DoubleArray(CHANNELS))
            emit(program.shadeOutputs)
        }
        assertEquals(0.3, program.wirelessOutputs["West 1"])
        assertEquals(listOf(Triple("West 1", false, 100.0), Triple("West 1", true, 45.0)), messages)
        // Manual stop followed by an angle change must not repeat the drive command.
        messages.clear()
        emit(mapOf("West 1" to ShadeOutput(100.0, 60.0)))
        assertEquals(listOf(Triple("West 1", true, 60.0)), messages)
        emit(mapOf("West 1" to ShadeOutput(20.0, 60.0)))
        assertEquals(Triple("West 1", false, 20.0), messages.last())
    }

    @Test fun combinedCommandTravelsBeforeTiltingAndDoesNotRepeat() {
        val p = PlcProgram("""tick { setShadePositionAndAngle("West", 35 * 2, -45); }""")
        val sender = ShadeSender()
        val messages = mutableListOf<ShadeOutput>()
        repeat(3) {
            p.scan(DoubleArray(CHANNELS))
            sender.update(p.shadeOutputs) { _, output -> messages.add(output) }
        }
        val command = messages.single()
        assertEquals(ShadeOutput(70.0, -45.0, combined = true), command)
        val angle = command.angle!!
        assertEquals(80.0, travelTilt(0.0, 7.0, angle))
        assertEquals(-80.0, travelTilt(9.0, 7.0, angle))
        assertEquals(-45.0, travelTilt(7.0, 7.0, angle))
        sender.update(mapOf("West" to command.copy(position = 40.0))) { _, output -> messages.add(output) }
        assertEquals(ShadeOutput(40.0, -45.0, combined = true), messages.last())
        assertFailsWith<PlcError> { PlcProgram("""tick { setShadePositionAndAngle("West", 50); }""") }
    }

    @Test fun shadeStepsAndArrays() {
        val p = PlcProgram(java.io.File("docs/advanced-plc-markisen-steps.js").readText())
        fun scan(light: Double, weather: Double) {
            p.scan(DoubleArray(CHANNELS), mapOf("Daylight" to light, "Weather" to weather))
        }
        scan(.55, 0.0)
        assertEquals(ShadeOutput(100.0, 45.0, combined = true), p.shadeOutputs["PoolRoof"])
        scan(.45, .5)
        assertEquals(100.0, p.shadeOutputs["PoolRoof"]?.position)
        assertEquals(ShadeOutput(100.0, 10.0, combined = true), p.shadeOutputs["M1"])
        scan(.1, 1.0)
        assertEquals(5, p.shadeOutputs.size)
        p.shadeOutputs.values.forEach { assertEquals(ShadeOutput(0.0, 0.0, combined = true), it) }
        scan(.1, 0.0)
        assertEquals(100.0, p.shadeOutputs["PoolSideDoor"]?.position)
    }

    @Test fun indexedLoopAndLiteralCompletion() {
        val p = PlcProgram("""
            var data = [10, 20, 30];
            var sum = 0;
            for (let i = 0; i < data.length; i++) { sum = sum + data[i]; }
            setShadePosition("Test", sum);
        """)
        p.scan(DoubleArray(CHANNELS))
        assertEquals(60.0, p.shadeOutputs["Test"]?.position)
        fun members(s: String) = PlcCompletion(s, s.length).choices.map { it.name }
        assertEquals(listOf("Foo"), members("var data = { Foo: 0 }; data."))
        assertEquals(listOf("length"), members("var data = [1]; data."))
        assertEquals(listOf("ab"), members("var steps = [{ab: 0}]; for (var s of steps) { s."))
    }

    @Test fun reassignLocalShadeTargets() {
        val p = PlcProgram("""
            function steuern(licht) {
                var position = 0;
                var winkel = 0;
                if (licht > 0.4) {
                    position = 100;
                    winkel = 20;
                }
                setShadePositionAndAngle("West", position, winkel);
            }
            tick { steuern(getWirelessChannel("Daylight")); }
        """)
        p.scan(DoubleArray(CHANNELS), mapOf("Daylight" to .5))
        assertEquals(ShadeOutput(100.0, 20.0, combined = true), p.shadeOutputs["West"])
        p.scan(DoubleArray(CHANNELS), mapOf("Daylight" to .4))
        assertEquals(ShadeOutput(0.0, 0.0, combined = true), p.shadeOutputs["West"])
    }

    @Test fun proportionalShadeExample() {
        checkShadeExample("docs/advanced-plc-markisen.js")
        checkShadeExample("docs/advanced-plc-markisen-legacy.js")
    }

    private fun checkShadeExample(path: String) {
        val p = PlcProgram(java.io.File(path).readText())
        fun scan(light: Double, weather: Double) {
            p.scan(DoubleArray(CHANNELS), mapOf("Daylight" to light, "Weather" to weather))
        }
        scan(.4, 0.0)
        assertEquals(ShadeOutput(0.0, 0.0, combined = true), p.shadeOutputs["PoolRoof"])
        scan(.55, 0.0)
        assertEquals(100.0, p.shadeOutputs.getValue("PoolRoof").position)
        assertEquals(40.0, p.shadeOutputs.getValue("PoolRoof").angle!!, 1e-6)
        assertEquals(100.0, p.shadeOutputs.getValue("M1").position)
        assertEquals(6.0, p.shadeOutputs.getValue("M1").angle!!, 1e-6)
        scan(.55, .5)
        assertEquals(ShadeOutput(100.0, 80.0, combined = true), p.shadeOutputs["PoolRoof"])
        scan(.55, 1.0)
        scan(.2, 1.0)
        assertEquals(5, p.shadeOutputs.size)
        p.shadeOutputs.values.forEach { assertEquals(ShadeOutput(0.0, 0.0, combined = true), it) }
        scan(.2, 0.0)
        assertEquals(100.0, p.shadeOutputs.getValue("PoolSideDoor").position)
        scan(.7, 0.0)
        assertEquals(100.0, p.shadeOutputs.getValue("PoolRoof").position)
    }

    @Test fun boundsAndTravel() {
        val p = PlcProgram("""tick { setShadePosition("A", -1); setShadeAngle("B", 110); setShadeAngle("C", -95); }""")
        p.scan(DoubleArray(CHANNELS))
        assertEquals(0.0, p.shadeOutputs["A"]?.position)
        assertEquals(80.0, p.shadeOutputs["B"]?.angle)
        assertEquals(-80.0, p.shadeOutputs["C"]?.angle)
        assertEquals(0.05, approach(0.0, 3.0, .05))
        assertEquals(3.0, approach(2.99, 3.0, .05))
        assertEquals(0.0, approach(.01, 0.0, .05))
    }
}
