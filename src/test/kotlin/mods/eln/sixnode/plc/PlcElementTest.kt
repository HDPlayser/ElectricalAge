package mods.eln.sixnode.plc

import mods.eln.Eln
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.node.NodeConnection
import mods.eln.node.six.SixNode
import mods.eln.sim.nbt.NbtElectricalGateOutputProcess
import mods.eln.sixnode.electricalcable.ElectricalCableDescriptor
import mods.eln.sixnode.electricalcable.ElectricalSignalBusCableElement
import net.minecraft.nbt.NBTTagCompound
import kotlin.test.*

class PlcElementTest {
    @Test fun probeEditsAreValidatedAndVersioned() {
        val unit = PlcElement(SixNode(), Direction.ZP, descriptor)
        val original = "digital(A, false);"
        unit.saveProgram(original)
        val revision = unit.probeProgram()["revision"] as String
        val replacement = "digital(D, true);"
        assertEquals(false, unit.probeEdit(revision, replacement, false)["applied"])
        assertEquals("syntax", unit.probeEdit(revision, "if (", true)["error"])
        assertEquals("invalid_source", unit.probeEdit(revision, " ".repeat(4097), true)["error"])
        assertEquals(original, unit.probeProgram()["source"])
        assertNull(unit.probeProgram()["draft"])
        assertEquals(true, unit.probeEdit(revision, replacement, true)["applied"])
        assertEquals("conflict", unit.probeEdit(revision, original, true)["error"])
        val tag = NBTTagCompound()
        unit.writeToNBT(tag)
        assertEquals(replacement, tag.getString("plcSource"))
        val next = unit.probeProgram()["revision"] as String
        unit.saveProgram("if (")
        assertEquals("conflict", unit.probeEdit(next, original, true)["error"])
    }

    @Test fun probeDistinguishesWiringAndDrivenZero() {
        val unit = PlcElement(SixNode(), Direction.ZP, descriptor)
        val wire = mods.eln.sim.ElectricalConnection(unit.electricalLoadList[49], unit.electricalLoadList[0])
        wire.onAddToRootSystem()
        val driver = unit.electricalComponentList[49] as NbtElectricalGateOutputProcess
        driver.setHighImpedance(false)
        driver.setOutputNormalizedSafe(0.0)
        val ports = com.google.gson.Gson().toJsonTree(unit.inspectPlc()).asJsonObject["ports"].asJsonArray
        assertEquals(4, ports.size())
        val channels = ports[3].asJsonObject["channels"].asJsonArray
        assertEquals(16, channels.size())
        assertEquals("D.red", channels[1].asJsonObject["name"].asString)
        assertEquals("output", channels[1].asJsonObject["mode"].asString)
        assertTrue(channels[1].asJsonObject["connected"].asBoolean)
        assertFalse(channels[0].asJsonObject["connected"].asBoolean)
    }

    @Test fun syntaxErrorsPersistSeparatelyFromRunningProgram() {
        val unit = PlcElement(SixNode(), Direction.ZP, descriptor)
        val good = "digital(D, true);"
        val draft = "digital(D, true);\nif ("
        unit.saveProgram(good)
        unit.saveProgram(draft)
        val tag = NBTTagCompound()
        unit.writeToNBT(tag)
        assertEquals(good, tag.getString("plcSource"))
        assertEquals(draft, tag.getString("plcDraft"))
        val restored = PlcElement(SixNode(), Direction.ZP, descriptor)
        restored.readFromNBT(tag)
        restored.writeToNBT(tag)
        assertEquals(draft, tag.getString("plcDraft"))
        val driver = restored.electricalComponentList[48] as NbtElectricalGateOutputProcess
        for (i in 0..20) {
            restored.slowProcessList.single().process(0.05)
            if (!driver.isHighImpedance) break
            Thread.sleep(5)
        }
        assertEquals(1.0, driver.outputNormalized)
        restored.saveProgram("")
        restored.writeToNBT(tag)
        assertFalse(tag.hasKey("plcDraft"))
        assertEquals("", tag.getString("plcSource"))
        assertTrue(driver.isHighImpedance)
    }

    @Test fun liveMonitorSendsOneInitialFrameThenOnlyChanges() {
        val unit = PlcElement(SixNode(), Direction.ZP, descriptor)
        val server = PlcContainer(unit)
        val client = PlcContainer(null)
        val updates = mutableListOf<Int>()
        server.addCraftingToCrafters(object : net.minecraft.inventory.ICrafting {
            override fun sendContainerAndContentsToPlayer(menu: net.minecraft.inventory.Container, items: MutableList<*>?) {}
            override fun sendSlotContents(menu: net.minecraft.inventory.Container, id: Int, stack: net.minecraft.item.ItemStack?) {}
            override fun sendProgressBarUpdate(menu: net.minecraft.inventory.Container, id: Int, value: Int) {
                updates.add(id)
                client.updateProgressBar(id, value.toShort().toInt())
            }
        })
        assertEquals((0..63).toList(), updates)
        updates.clear()
        server.detectAndSendChanges()
        assertTrue(updates.isEmpty())
        val driver = unit.electricalComponentList[49] as NbtElectricalGateOutputProcess
        driver.setHighImpedance(false)
        driver.setOutputNormalizedSafe(0.75)
        server.detectAndSendChanges()
        assertEquals(listOf(49), updates)
        assertEquals("0.75", PlcMonitor.normalized(client.readings[49]))
        assertEquals("75.0%", PlcMonitor.percent(client.readings[49]))
        assertTrue(client.readings[49] < 0)
        driver.setHighImpedance(true)
        server.detectAndSendChanges()
        assertTrue(client.readings[49] >= 0)
    }

    private val savedInstance = Eln.instance
    private val savedCable = savedInstance?.signalCableDescriptor
    private val cable = ElectricalCableDescriptor("PLC test cable", null, "", true)
    private val descriptor = PlcDescriptor("PLC test unit", null)

    @BeforeTest fun prepare() {
        if (Eln.instance == null) Eln.instance = Eln()
        Eln.instance.signalCableDescriptor = cable
    }

    @AfterTest fun restore() {
        Eln.instance.signalCableDescriptor = savedCable
        Eln.instance = savedInstance
    }

    @Test fun wallScreenAcceptsDataCableFromEveryEdge() {
        for (face in Direction.values().filter { it.isNotY }) for (edge in LRDU.values()) {
            val unit = SixNode()
            val wire = SixNode()
            val panel = SixNode()
            val plc = PlcElement(unit, face, descriptor)
            unit.sideElementList[face.int] = plc
            wire.sideElementList[face.int] = LedElement(wire, face, LedDescriptor("wire", LedKind.DATA))
            val screen = LedElement(panel, face, LedDescriptor("screen", LedKind.SCREEN))
            panel.sideElementList[face.int] = screen
            val toward = face.applyLRDU(edge)
            fun link(a: SixNode, b: SixNode) {
                val connection = NodeConnection(a, toward, toward.getLRDUGoingTo(face)!!,
                    b, toward.inverse, toward.inverse.getLRDUGoingTo(face)!!)
                a.nodeConnectionList.add(connection)
                b.nodeConnectionList.add(connection)
                a.lrduElementMask[face, edge] = true
                b.lrduElementMask[face, edge.inverse()] = true
            }
            link(unit, wire)
            link(wire, panel)
            assertEquals(LED_DATA, screen.getConnectionMask(edge.inverse()))
            assertSame(screen, plc.controller(edge))
            assertNotNull(screen.panel)
        }
    }

    @Test fun ledPortFollowsCableAndStripAroundCorners() {
        val node = SixNode()
        val plc = PlcElement(node, Direction.ZP, descriptor)
        node.sideElementList[plc.side.int] = plc
        fun led(face: Direction, kind: LedKind) = LedElement(node, face, LedDescriptor("test $kind", kind))
            .also { node.sideElementList[face.int] = it }
        val wire = led(Direction.XP, LedKind.DATA)
        val controller = led(Direction.ZN, LedKind.CONTROLLER)
        val strip = led(Direction.YP, LedKind.STRIP)
        val port = plc.side.getLRDUGoingTo(wire.side)!!
        controller.front = controller.side.getLRDUGoingTo(strip.side)!!
        fun link(a: mods.eln.node.six.SixNodeElement, b: LedElement) {
            node.tryConnectTwoInternalElement(a.side, a, a.side.getLRDUGoingTo(b.side)!!,
                b.side, b, b.side.getLRDUGoingTo(a.side)!!)
        }
        link(plc, wire)
        assertNull(plc.controller(port))
        link(wire, controller)
        assertSame(controller, plc.controller(port))
        assertEquals(0, controller.size())
        link(controller, strip)
        assertEquals(16, controller.size())
        link(strip, led(Direction.XN, LedKind.STRIP))
        assertEquals(32, controller.size())
        assertTrue(controller.drive(Any(), listOf(LedWrite(0, 16.0, 0x123456)), 32))
        val snapshot = controller.snapshot(32)
        assertEquals(0x123456, snapshot[16])
        snapshot[16] = 0
        assertEquals(0x123456, controller.snapshot(32)[16])
        link(wire, led(Direction.YN, LedKind.DATA))
        assertNull(plc.controller(port))
    }

    @Test fun rotatedPortsAndPersistence() {
        val unit = PlcElement(SixNode(), Direction.ZP, descriptor)
        assertEquals(64, unit.electricalLoadList.distinct().size)
        for (facing in LRDU.values()) {
            unit.front = facing
            listOf(facing.right(), facing.inverse(), facing.left(), facing).forEachIndexed { index, dir ->
                assertSame(unit.electricalLoadList[index * 16], unit.getElectricalLoad(dir, 0))
            }
        }
        val nbt = NBTTagCompound()
        unit.writeToNBT(nbt)
        val script = "start { analog(D.red, 0.75); }"
        nbt.setString("plcSource", script)
        unit.readFromNBT(nbt)
        val copy = NBTTagCompound()
        unit.writeToNBT(copy)
        assertEquals(script, copy.getString("plcSource"))
        val drivers = unit.electricalComponentList.map { it as NbtElectricalGateOutputProcess }
        assertTrue(drivers.all { it.isHighImpedance })
        for (i in 0..20) {
            unit.slowProcessList.single().process(0.05)
            if (!drivers[49].isHighImpedance) break
            Thread.sleep(5)
        }
        assertEquals(0.75, drivers[49].outputNormalized, 1e-8)
        assertEquals(1, drivers.count { !it.isHighImpedance })
        copy.setString("plcSource", "")
        unit.readFromNBT(copy)
        assertTrue(drivers.all { it.isHighImpedance })
    }

    @Test fun busWiringForBothEndpointOrdersAndInternalCorners() {
        val node = SixNode()
        val remote = SixNode()
        val side = Direction.ZP
        val unit = PlcElement(node, side, descriptor)
        node.sideElementList[side.int] = unit
        for (dir in LRDU.values()) {
            val toward = side.applyLRDU(dir)
            val along = toward.getLRDUGoingTo(side)!!
            val external = ElectricalSignalBusCableElement(remote, side, cable)
            remote.sideElementList[side.int] = external
            val corner = ElectricalSignalBusCableElement(node, toward, cable)
            node.sideElementList[toward.int] = corner
            val opposite = toward.inverse
            val back = opposite.getLRDUGoingTo(side)!!
            fun verify(link: NodeConnection, first: Boolean, bus: ElectricalSignalBusCableElement) {
                val base = unit.electricalLoadList.indexOf(unit.getElectricalLoad(dir, 0))
                var count = 0
                unit.connectBus(link, first) { pin, load ->
                    count++
                    assertSame(unit.electricalLoadList[base + count], pin)
                    assertSame(bus.coloredElectricalLoads[count], load)
                }
                assertEquals(15, count)
            }
            verify(NodeConnection(node, toward, along, remote, opposite, back), true, external)
            verify(NodeConnection(remote, opposite, back, node, toward, along), false, external)
            verify(NodeConnection(node, side, dir, node, toward, along), false, corner)
            verify(NodeConnection(node, toward, along, node, side, dir), true, corner)
        }
    }
}
