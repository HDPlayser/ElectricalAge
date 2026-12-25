package mods.eln.sixnode.plc

import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.misc.LRDUMask
import mods.eln.node.six.SixNode
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.util.Vec3
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import net.minecraft.item.ItemStack
import net.minecraftforge.client.IItemRenderer.ItemRenderType
import kotlin.test.*

class LedTest {
    @Test fun straightRunsRespectWindowBoundariesAndGaps() {
        for (start in -19..19) {
            val positions = (start..start+20).filterNot { it == start+5 }
            val covered = mutableListOf<Int>()
            for (p in positions) {
                val n = tubeRunLength(p) { p + it in positions }
                if (n > 0) {
                    assertEquals(p shr 3, (p+n-1) shr 3)
                    covered.addAll(p until p+n)
                }
            }
            assertEquals(positions, covered)
        }
    }

    @Test fun onlyStraightUniformDiffusersCanJoin() {
        val x = listOf(LRDU.Down, LRDU.Up)
        val z = listOf(LRDU.Left, LRDU.Right)
        val pixels = IntArray(PIXELS) { 0x318acc }
        assertEquals(LRDU.Up, straightTubeAxis(x, LRDUMask(12), true, pixels))
        assertEquals(LRDU.Right, straightTubeAxis(z, LRDUMask(3), true, pixels))
        assertNull(straightTubeAxis(z, LRDUMask(1), true, pixels))
        assertNull(straightTubeAxis(z, LRDUMask(3), false, pixels))
        assertNull(straightTubeAxis(listOf(LRDU.Left, LRDU.Up), LRDUMask(9), true, pixels))
        pixels[7] = 0
        assertNull(straightTubeAxis(z, LRDUMask(3), true, pixels))
    }

    @Test fun suspendedTubeUsesTheStripProtocolAndKeepsItsControllerMount() {
        val tube = LedElement(SixNode(), Direction.YP, LedDescriptor("tube", LedKind.STRIP, tube = true))
        val strip = LedElement(SixNode(), Direction.YP, LedDescriptor("strip", LedKind.STRIP))
        assertTrue(tube.tubeMounted)
        assertFalse(strip.tubeMounted)
        for (dir in LRDU.values()) assertEquals(strip.getConnectionMask(dir), tube.getConnectionMask(dir))
        val descriptor = LedDescriptor("controller", LedKind.CONTROLLER)
        val controller = LedElement(SixNode(), Direction.YP, descriptor)
        assertFalse(controller.tubeMounted)
        controller.mountTubeController()
        controller.front = LRDU.Right
        val data = NBTTagCompound()
        controller.writeToNBT(data)
        val restored = LedElement(SixNode(), Direction.YP, descriptor)
        restored.readFromNBT(data)
        assertTrue(restored.tubeMounted)
        assertEquals(LRDU.Right, restored.front)
        assertEquals(tube.getConnectionMask(LRDU.Left), restored.getConnectionMask(restored.front))
    }

    @Test fun suspendedTubeHasNarrowPickBoxAndClickableEnds() {
        val arms = tubeArms(LRDUMask(0), LRDU.Up)
        val tube = TubeShape(false, arms)
        for (controller in listOf(false, true)) {
            for (box in TubeShape(controller, arms).boxes(0, 5, 0)) {
                assertEquals(6.0, box.maxY)
                assertEquals(5.75, box.minY)
            }
        }
        val start = Vec3.createVectorHelper(2.0, 0.875, 0.5)
        val end = Vec3.createVectorHelper(-1.0, 0.875, 0.5)
        val hit = assertNotNull(tube.hit(0, 0, 0, start, end))
        assertEquals(Direction.XP.toSideValue(), hit.sideHit)
        assertEquals(1.0, hit.hitVec.xCoord)
        assertNull(tube.hit(0, 0, 0, Vec3.createVectorHelper(2.0, 0.5, 0.5), Vec3.createVectorHelper(-1.0, 0.5, 0.5)))
        assertEquals(Direction.YP.toSideValue(), TubeShape(true, arms).hit(0, 0, 0, start, end)?.sideHit)
    }

    @Test fun controllerUses240VoltSupply() {
        val watts = LedSettings(watts = 50.0, brightness = 80).power(24.0)
        assertEquals(4.0, watts / LED_VOLTAGE)
        assertEquals(60.0, ledResistance(watts))
        assertEquals(960.0, ledActualPower(watts, 240.0))
        assertEquals(240.0, ledActualPower(watts, 120.0))
        assertEquals(180.0, LED_MIN_VOLTAGE)
    }

    @Test fun physicalLinksOrientStripsWithoutControllerAndAfterRewiring() {
        for (mask in 1..15) {
            val links = LRDUMask(mask)
            val arms = stripArms(links, LRDU.Left, LRDU.Right)
            val connected = LRDU.values().filter { links[it] }
            if (connected.size == 1) {
                val end = connected.single()
                assertEquals(listOf(end, end.inverse()), arms)
            } else assertEquals(connected.toSet(), arms.toSet())
        }
        val corner = LRDUMask(9)
        assertEquals(listOf(LRDU.Up, LRDU.Left), stripArms(corner, LRDU.Up, LRDU.Left))
        assertEquals(listOf(LRDU.Down, LRDU.Up), stripArms(LRDUMask(12), LRDU.Up, LRDU.Left))
    }

    @Test fun projectedLightEndsAtFloorOrAtMaximumThrow() {
        for (height in listOf(16, 32, 64, 80)) {
            for (ray in fanOffsets(180)) {
                var depth = 0
                var lateral = 0
                val lights = mutableListOf<Int>()
                walkBeam(ray, { sideways ->
                    when {
                        sideways -> { lateral++; true }
                        depth + 1 == height -> false
                        else -> { depth++; true }
                    }
                }, { lights.add(depth) })
                assertEquals(minOf(64, height - 1), lights.last())
                assertTrue(lateral <= 24)
                assertTrue(lights.size <= 9)
            }
        }
    }

    @Test fun powerTracksIntensityAndActivePixels() {
        val settings = LedSettings(watts = 50.0, brightness = 80)
        val frame = IntArray(24 * PIXELS) { 0xff0000 }
        assertEquals(960.0, settings.power(equivalentStrips(null, 0xffffff, 24)))
        assertEquals(960.0, settings.power(equivalentStrips(frame, 0, 24)))
        frame.fill(0, 0, frame.size / 2)
        assertEquals(480.0, settings.power(equivalentStrips(frame, 0, 24)))
        assertEquals(128 / 255.0, equivalentStrips(null, 0x008044, 1))
        assertEquals(0x804000, dimPixel(0xff8000, 50))
        settings.brightness = 0
        assertEquals(0.0, settings.power(24.0))
        assertEquals(0, dimPixel(0xffffff, 0))
    }

    @Test fun controllerRestoresSettingsAndClampsInvalidValues() {
        val controller = LedElement(SixNode(), Direction.ZP, LedDescriptor("controller", LedKind.CONTROLLER))
        val data = NBTTagCompound()
        controller.writeToNBT(data)
        data.setDouble("ledWatts", 900.0)
        data.setInteger("ledAngle", 240)
        data.setInteger("ledBrightness", 37)
        data.setBoolean("ledDiffuser", true)
        data.setBoolean("ledBeam", true)
        controller.readFromNBT(data)
        val saved = NBTTagCompound()
        controller.writeToNBT(saved)
        assertEquals(500.0, saved.getDouble("ledWatts"))
        assertEquals(180, saved.getInteger("ledAngle"))
        assertEquals(37, saved.getInteger("ledBrightness"))
        assertTrue(saved.getBoolean("ledDiffuser"))
        assertTrue(saved.getBoolean("ledBeam"))
        val invalid = LedSettings(Double.NaN, -1, 0)
        invalid.validate(2.0)
        assertEquals(LedSettings(2.0, 0, 15), invalid)
    }

    @Test fun beamKeepsPositiveLightAndBoundsTheFan() {
        assertEquals(0, beamLevel(0.0, 90))
        assertEquals(1, beamLevel(0.001, 180))
        assertTrue(beamLevel(20.0, 45) > beamLevel(20.0, 120))
        for (angle in 15..180) {
            val rays = fanOffsets(angle)
            assertTrue(rays.size <= 9)
            assertTrue(rays.any { it.slope == 0.0 })
            assertTrue(rays.all { it.slope.isFinite() && it.limit <= 24 })
            assertEquals(-rays.first().slope, rays.last().slope)
        }
    }

    @Test fun controllerPublishesSavedSupplyChannelAlongsideColor() {
        val controller = LedElement(SixNode(), Direction.ZP, LedDescriptor("test controller", LedKind.CONTROLLER))
        val saved = NBTTagCompound()
        controller.writeToNBT(saved)
        assertEquals("Default channel", saved.getString("ledChannel"))
        saved.setString("ledChannel", "Küche 2")
        saved.setInteger("ledColor", 0x112233)
        controller.readFromNBT(saved)
        val packet = ByteArrayOutputStream()
        controller.networkSerialize(DataOutputStream(packet))
        java.io.DataInputStream(packet.toByteArray().inputStream()).use {
            it.readByte() // SixNode orientation and connections
            assertEquals(0x112233, it.readInt())
            assertEquals("Küche 2", it.readUTF())
            assertEquals(LedSettings(), LedSettings.read(it))
            assertEquals(500.0, it.readDouble())
            assertEquals(0, it.readUnsignedByte())
            assertEquals(0.0, it.readDouble())
            assertEquals(0.0, it.readDouble())
            assertFalse(it.readBoolean())
            assertFalse(it.readBoolean()) // no active lamp supply channel
            assertFalse(it.readBoolean()) // ordinary wall-mounted controller
            assertEquals(0, it.available())
        }
    }

    @Test fun inventoryUsesFlatIcons() {
        for (kind in LedKind.values()) {
            val descriptor = LedDescriptor("test $kind", kind)
            assertTrue(descriptor.handleRenderType(ItemStack(net.minecraft.init.Items.stick), ItemRenderType.INVENTORY))
            val icon = when (kind) {
                LedKind.SCREEN -> "industrialdatalogger"
                LedKind.DATA -> "ledcable"
                else -> "led" + kind.name.lowercase()
            }
            val path = "/assets/eln/textures/blocks/$icon.png"
            assertNotNull(javaClass.getResource(path))
        }
    }

    @Test fun chainedStripsAndSeparatePorts() {
        val program = PlcProgram("""
            setLedOf(A, 1, 2, 3);
            setLedPixelOf(A, 0, 255, 0, 0);
            setLedPixelOf(A, 15, 0, 255, 0);
            setLedPixelOf(A, 16, 0, 0, 255);
            setLedPixelOf(A, 31, 255, 255, 255);
            clearLedOf(D);
        """.trimIndent())
        val frames = Array(4) { IntArray(32) { 1 } }
        program.scan(DoubleArray(64))
        for (write in program.ledWrites) assertTrue(write.applyTo(frames[write.port]))
        assertEquals(0xff0000, frames[0][0])
        assertEquals(0x00ff00, frames[0][15])
        assertEquals(0x0000ff, frames[0][16])
        assertEquals(0xffffff, frames[0][31])
        assertEquals(28, frames[0].count { it == 0x010203 })
        assertTrue(frames[1].all { it == 1 })
        assertTrue(frames[3].all { it == 0 })
        program.scan(DoubleArray(64))
        assertTrue(program.ledWrites.isEmpty())
    }

    @Test fun invalidWritesAreAtomic() {
        val program = PlcProgram("""
            setLedPixelOf(B, 32, 1, 2, 3);
            setLedPixelOf(B, -1, 1, 2, 3);
            setLedPixelOf(B, 1.5, 1, 2, 3);
            setLedOf(B, 256, 1, 1);
            setLedOf(B, 0, -1, 1);
        """.trimIndent())
        program.scan(DoubleArray(64))
        val frame = IntArray(32) { 42 }
        assertEquals(5, program.ledWrites.size)
        program.ledWrites.forEach { assertFalse(it.applyTo(frame)) }
        assertTrue(frame.all { it == 42 })
        assertFailsWith<PlcError> { PlcProgram("clearLedOf(A.black);") }
    }

    @Test fun workerDeliversCommandsOnce() {
        val runtime = PlcRuntime(PlcProgram("let i = 3; setLedPixelOf(C, i + 1, 0, 7, 0);")) { it.run() }
        repeat(2) { runtime.tick(DoubleArray(64)) }
        assertEquals(listOf(LedWrite(2, 4.0, 0x700)), runtime.leds)
        runtime.tick(DoubleArray(64))
        assertTrue(runtime.leds.isEmpty())
    }
}
