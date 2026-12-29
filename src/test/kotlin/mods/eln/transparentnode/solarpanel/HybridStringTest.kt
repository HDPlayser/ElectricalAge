package mods.eln.transparentnode.solarpanel

import kotlin.test.Test
import kotlin.test.assertEquals
import mods.eln.cable.CableRenderDescriptor
import mods.eln.misc.Coordinate
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.node.NodeBase
import mods.eln.node.NodeConnection
import mods.eln.node.transparent.TransparentNode
import mods.eln.sim.ElectricalConnection
import mods.eln.sim.ElectricalLoad
import mods.eln.sim.nbt.NbtElectricalLoad
import mods.eln.transparentnode.SolarString

class HybridStringTest {
    private fun connect(a: NodeBase, pin: ElectricalLoad, b: NodeBase, other: ElectricalLoad) {
        val link = NodeConnection(a, Direction.XP, LRDU.Down, b, Direction.XN, LRDU.Down)
        val wire = ElectricalConnection(pin, other)
        wire.onAddToRootSystem()
        link.addConnection(wire)
        a.nodeConnectionList.add(link)
        b.nodeConnectionList.add(link)
    }

    @Test fun allPanelTypesInSeriesAndParallel() {
        for (large in listOf(false, true)) for (rotating in listOf(false, true)) {
            val v = if (large) 90.0 else 30.0
            val i = if (large) 16.0 else 8.0
            val descriptor = SolarPanelDescriptor(
                "Test", null, CableRenderDescriptor("eln", "sprites/cable.png", 1f, 1f),
                null, 0, 1, 0, if (large) Coordinate(1, 0, 0, 0) else null,
                v * 37 / 30, v, i, i * 8.6 / 8, 0.01,
                if (rotating) Math.PI / 4 else Math.PI / 2, Math.PI / 2
            )
            for (series in 1..3) for (parallel in 1..2) {
                val module = TransparentNode()
                val pin = NbtElectricalLoad("pv")
                val panels = mutableListOf<SolarPanelElement>()
                repeat(parallel) {
                    var previous: NodeBase = module
                    var output: ElectricalLoad = pin
                    repeat(series) { index ->
                        val main = TransparentNode()
                        // Stand in for a multiblock's remote connection list without loading a world.
                        val remote = TransparentNode()
                        val panel = object : SolarPanelElement(main, descriptor) {
                            override fun getNegativeTerminalNode(): NodeBase =
                                if (large) remote else super.getNegativeTerminalNode()
                        }
                        main.element = panel
                        panel.powerSource.setLightFactor(1.0)
                        panels.add(panel)
                        if (index % 2 == 0) connect(previous, output, main, panel.positiveTerminal)
                        else connect(main, panel.positiveTerminal, previous, output)
                        previous = panel.negativeTerminalNode
                        output = panel.negativeTerminal
                    }
                }
                val string = SolarString(module, pin)
                assertEquals(v * i * series * parallel, string.peak, 1e-6)
                assertEquals(v * series, string.trackingVoltage(), 1e-6)
                panels.forEach { it.powerSource.setLightFactor(0.5) }
                assertEquals(v * series * 0.96, string.trackingVoltage(), 1e-6)
                assertEquals(v * i * series * parallel, string.peak, 1e-6)
            }
        }
    }
}
