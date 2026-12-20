package mods.eln.transparentnode.fence

import mods.eln.Eln
import mods.eln.ghost.GhostBlock
import mods.eln.ghost.GhostManager
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.node.NodeBase
import mods.eln.node.NodeConnection
import mods.eln.node.six.SixNode
import mods.eln.node.transparent.TransparentNode
import mods.eln.sim.nbt.NbtElectricalGateOutputProcess
import mods.eln.sixnode.electricalcable.ElectricalCableDescriptor
import mods.eln.sixnode.electricalcable.ElectricalSignalBusCableElement
import net.minecraft.nbt.NBTTagCompound
import kotlin.test.*

class FenceBusTest {
    @Test fun straightRunsOnlyExposeTheTwoCrossingFloorPorts() {
        for (along in horizontal) {
            val axis = cableAxis(listOf(along, along.inverse), along)
            for (side in horizontal) {
                assertEquals(side != along && side != along.inverse, axis.carriesCable(side, LRDU.Down))
                assertFalse(axis.carriesCable(side, LRDU.Up))
            }
        }
    }

    @Test fun floorBusKeepsAllChannelsSeparateFromTheFence() = withCables { descriptor ->
        descriptor.ElementClass = ElectricalSignalBusCableElement::class.java
        for (kind in listOf(FenceKind.PLAIN, FenceKind.ELECTRIC)) {
            val node = TransparentNode()
            val fence = FenceElement(node, FenceDescriptor("test fence", kind))
            node.element = fence
            val segment = FloorCable(node, Direction.XP, descriptor, 42)
            fence.cable = segment
            val bus = segment.element as ElectricalSignalBusCableElement
            val down = LRDU.Down
            val other = TransparentNode().getConnectionEndpoint(Direction.XN, down)
            for (channel in 0..15) {
                val mask = channel shl NodeBase.maskColorShift
                assertSame(bus.coloredElectricalLoads[channel], node.getElectricalLoad(Direction.XP, down, mask, other))
                assertSame(bus.coloredElectricalLoads[channel], node.getElectricalLoad(Direction.XN, down, mask, other))
            }
            assertSame(bus, node.getConnectionEndpoint(Direction.XN, down).element)
            assertSame(fence, node.getConnectionEndpoint(Direction.ZN, down).element)
            assertEquals(if (kind == FenceKind.PLAIN) 0 else NodeBase.maskElectricalPower,
                node.getSideConnectionMask(Direction.ZP, down))
            val tag = segment.save()
            assertEquals(42, tag.getInteger("id"))
            assertEquals(Direction.XP.int, tag.getInteger("axis"))
            val copy = FloorCable(node, Direction.XP, descriptor, 42, tag)
            assertIs<ElectricalSignalBusCableElement>(copy.element)
        }
    }

    @Test fun doorReadsRealBusAndKeepsRailConnected() {
        withCables { cable -> checkDoor(cable) }
    }

    private fun withCables(test: (ElectricalCableDescriptor) -> Unit) {
        val instance = Eln.instance
        val oldCable = instance?.signalCableDescriptor
        val manager = Eln.ghostManager
        val block = Eln.ghostBlock
        try {
            if (instance == null) Eln.instance = Eln()
            val cable = ElectricalCableDescriptor("test cable", null, "", true)
            Eln.instance.signalCableDescriptor = cable
            Eln.ghostManager = GhostManager("test")
            Eln.ghostBlock = GhostBlock()
            test(cable)
        } finally {
            Eln.ghostBlock = block
            Eln.ghostManager = manager
            Eln.instance?.signalCableDescriptor = oldCable
            Eln.instance = instance
        }
    }

    private fun checkDoor(cable: ElectricalCableDescriptor) {
        val node = TransparentNode()
        val desc = FenceDescriptor("test door", FenceKind.DOOR)
        assertEquals(listOf(1), desc.ghostGroup!!.elementList.map { it.y })
        for (kind in listOf(FenceKind.PLAIN, FenceKind.ELECTRIC)) {
            val fence = FenceDescriptor("test fence", kind)
            assertEquals(listOf(1, 2), fence.ghostGroup!!.elementList.map { it.y })
            assertEquals(GhostBlock.tFenceTop, fence.ghostGroup!!.elementList.last().meta)
        }
        val door = FenceElement(node, desc)
        node.element = door
        val side = door.front
        val down = LRDU.Down
        val wire = SixNode()
        val bus = ElectricalSignalBusCableElement(wire, Direction.YN, cable)
        wire.sideElementList[Direction.YN.int] = bus
        val link = NodeConnection(node, side, down, wire, side.inverse, down)
        val endpoint = link.otherEndpoint(true)
        val driver = door.electricalComponentList.filterIsInstance<NbtElectricalGateOutputProcess>().single()
        val mask = door.getConnectionMask(side, down)
        assertEquals(11, (mask shr NodeBase.maskColorShift) and 15)
        assertSame(bus.coloredElectricalLoads[11], bus.getElectricalLoad(LRDU.Left, mask))
        assertSame(door.electricalLoadList[1], requireNotNull(door.getElectricalLoad(side, down, endpoint)))
        val opposite = TransparentNode().getConnectionEndpoint(side.inverse, down)
        val rail = assertNotNull(door.getElectricalLoad(side.left(), down, opposite))
        assertSame(rail, door.getElectricalLoad(side.right(), down, opposite))
        rail.state = 800.0
        val fence = FenceElement(TransparentNode(), FenceDescriptor("electric", FenceKind.ELECTRIC))
        val fenceRail = requireNotNull(fence.getElectricalLoad(side, down, opposite))
        for (supply in listOf(0.0, 800.0, -50.0, 0.0)) {
            fenceRail.state = supply
            fence.slowProcessList.single().process(.05)
            assertEquals(supply != 0.0, fence.view.railLive)
        }
        assertEquals(800.0, door.voltage())
        node.nodeConnectionList.add(link)
        assertEquals(0.0, door.voltage())
        bus.coloredElectricalLoads[4].state = Eln.SVU
        assertEquals(800.0, door.voltage())
        door.view.options[3] = 1
        bus.coloredElectricalLoads[2].state = Eln.SVU * .7
        door.slowProcessList.single().process(.05)
        assertEquals(.7, driver.outputNormalized, 1e-6)
        door.view.options[0] = DoorMode.OPEN.ordinal
        bus.coloredElectricalLoads[1].state = Eln.SVU
        door.slowProcessList.single().process(.05)
        assertTrue(door.view.open)
        assertEquals(0.0, door.voltage())
        assertEquals(0.0, door.view.volts)
        assertEquals(800.0, door.railVoltage())
        assertEquals(0.0, driver.outputNormalized)
        bus.coloredElectricalLoads[4].state = 0.0
        node.nodeConnectionList.clear()
        door.slowProcessList.single().process(.05)
        assertFalse(door.view.connected)
        assertEquals(0.0, door.view.volts)
        assertEquals(0.0, door.voltage())
        val saved = NBTTagCompound()
        door.writeToNBT(saved)
        val restored = FenceElement(TransparentNode(), desc)
        restored.readFromNBT(saved)
        assertTrue(restored.view.open)
        assertEquals(0.0, restored.voltage())
        assertContentEquals(door.view.options, restored.view.options)
        node.nodeConnectionList.add(link)
        door.view.options[0] = DoorMode.CLOSE.ordinal
        door.slowProcessList.single().process(.05)
        assertFalse(door.view.open)
        assertEquals(0.0, door.voltage())
        bus.coloredElectricalLoads[4].state = Eln.SVU
        assertEquals(800.0, door.voltage())
    }
}
