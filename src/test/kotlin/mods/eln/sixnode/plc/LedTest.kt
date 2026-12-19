package mods.eln.sixnode.plc

import mods.eln.misc.Direction
import mods.eln.node.six.SixNode
import net.minecraft.nbt.NBTTagCompound
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import net.minecraft.item.ItemStack
import net.minecraftforge.client.IItemRenderer.ItemRenderType
import kotlin.test.*

class LedTest {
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
