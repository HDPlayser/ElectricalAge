package mods.eln.sim.mna.component

import mods.eln.disableLog4jJmx
import mods.eln.sim.ElectricalLoad
import mods.eln.sim.mna.RootSystem
import mods.eln.sim.mna.process.TransformerInterSystemProcess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.math.abs

class GridTransformerCascadeTest {
    @Test fun unloadedHydroxBackboneHasNoPhantomDemand() {
        disableLog4jJmx()
        val root = RootSystem(0.01, 1)
        // Reduced 12-transformer grid from the probe. Preserve probe pin IDs,
        // collapse series cable runs and leave downstream consumer ports open.
        val nodes = mutableMapOf<Int, ElectricalLoad>()
        fun pin(id: Int) = nodes.getOrPut(id) { ElectricalLoad().also { root.addState(it) } }
        fun link(a: Int, b: Int, units: Int) {
            root.addComponent(Resistor(pin(a), pin(b)).setResistance(units / 1500.0))
        }
        val transformers = listOf(6 to 4, 14 to 20, 19 to 13, 46 to 63,
            86 to 109, 110 to 141, 137 to 167, 138 to 168,
            197 to 227, 228 to 256, 229 to 257, 230 to 258).map { (a, b) ->
            Transformer(pin(a), pin(b)).apply { ratio = 0.25 }.also { root.addComponent(it) }
        }
        link(6, 9, 6)
        link(13, 9, 5)
        link(9, 14, 4)
        link(19, 28, 7)
        link(46, 28, 7)
        link(28, 108, 32)
        link(63, 86, 6)
        link(86, 110, 2)
        link(108, 137, 7)
        link(108, 138, 7)
        link(167, 197, 7)
        link(197, 228, 2)
        link(168, 198, 4)
        link(198, 229, 4)
        link(198, 230, 6)
        val supply = VoltageSource("pole", pin(4), null).setVoltage(45434.0)
        root.addComponent(supply)
        root.step()
        assertEquals(726944.0, pin(108).state, 1e-4)
        assertEquals(45434.0, pin(258).state, 1e-5)
        assertEquals(0.0, supply.power, 0.1)
        transformers.forEach { assertEquals(0.0, it.current, 1e-6) }
    }

    private class Grid(iterations: Int, val legacy: Boolean = false) {
        val root = RootSystem(0.01, iterations)
        val windings = mutableListOf<Transformer>()
        val lines = mutableListOf<Resistor>()
        val oldPairs = mutableListOf<Pair<VoltageSource, VoltageSource>>()
        fun pin() = ElectricalLoad().also { root.addState(it) }
        fun stage(input: ElectricalLoad, up: Boolean): ElectricalLoad {
            val a = pin()
            val b = pin()
            val wire = Resistor(input, if (up) b else a).setResistance(0.003)
            root.addComponent(wire)
            lines.add(wire)
            if (legacy) {
                val va = VoltageSource("primary", a, null)
                val vb = VoltageSource("secondary", b, null)
                root.addComponent(va)
                root.addComponent(vb)
                oldPairs.add(va to vb)
                root.addProcess(TransformerInterSystemProcess(a, b, va, vb).apply { ratio = 0.25 })
            } else {
                val winding = Transformer(a, b).apply { ratio = 0.25 }
                root.addComponent(winding)
                windings.add(winding)
            }
            return if (up) a else b
        }

        val source = VoltageSource("supply", pin(), null).setVoltage(45434.0).also { root.addComponent(it) }
        val high = stage(stage(source.aPin as ElectricalLoad, true), true)
        val end = stage(stage(high, false), false)

        fun checkBalance() {
            for (w in windings) {
                val ia = w.getCurrentAt(w.aPin)
                val ib = w.getCurrentAt(w.bPin)
                assertEquals(w.aPin.state * 0.25, w.bPin.state, 1e-6)
                assertEquals(-4.0 * ia, ib, 1e-7)
                assertEquals(0.0, ia * w.aPin.state + ib * w.bPin.state, 1e-5)
                assertEquals(abs(ia), (w.aPin as ElectricalLoad).current, 1e-5)
                assertEquals(abs(ib), (w.bPin as ElectricalLoad).current, 1e-5)
            }
        }
    }

    @Test fun previousIndependentSourcesLeavePowerUnbalanced() {
        disableLog4jJmx()
        val grid = Grid(4, legacy = true)
        grid.root.step()
        val mismatch = grid.oldPairs.maxOf { (a, b) -> abs(a.power + b.power) }
        assertTrue(mismatch > 1.0, "Expected to reproduce the legacy cascade error, got $mismatch W")
    }

    @Test fun openCascadeDrawsNoPowerEvenAfterVoltageChanges() {
        disableLog4jJmx()
        for (iterations in listOf(1, 4, 10)) {
            val grid = Grid(iterations)
            for (voltage in listOf(45434.0, 0.0, 7200.0, 45434.0)) {
                grid.source.setVoltage(voltage)
                grid.root.step()
                assertEquals(16 * voltage, grid.high.state, 1e-5)
                assertEquals(voltage, grid.end.state, 1e-5)
                assertEquals(0.0, grid.source.current, 1e-6)
                grid.checkBalance()
            }
        }
    }

    @Test fun branchedGridOnlyConsumesLoadsAndCableLosses() {
        disableLog4jJmx()
        val grid = Grid(1)
        val branch = grid.stage(grid.stage(grid.high, false), false)
        val load = Resistor(grid.end, null).setResistance(1000.0)
        val other = Resistor(branch, null).setResistance(1000.0)
        grid.root.addComponent(load)
        grid.root.addComponent(other)
        for (resistance in listOf(1000.0, 3000.0, 500.0)) {
            load.setResistance(resistance)
            grid.root.step()
            grid.checkBalance()
            assertTrue(load.power > 0.0)
            assertEquals(load.power + other.power + grid.lines.sumOf { it.power }, grid.source.power, 0.1)
        }
    }
}
