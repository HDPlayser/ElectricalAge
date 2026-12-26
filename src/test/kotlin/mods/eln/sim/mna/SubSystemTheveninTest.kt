package mods.eln.sim.mna

import mods.eln.disableLog4jJmx
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import mods.eln.sim.mna.component.VoltageSource
import mods.eln.sim.mna.component.Resistor
import mods.eln.sim.mna.state.State
import mods.eln.sim.mna.state.VoltageState
import org.apache.commons.numbers.core.DD

class SubSystemTheveninTest {
    // Reference implementation of the original dense probe.
    private class DenseSystem : SubSystem(null, 0.05) {
        override fun solve(pin: State): Double {
            if (!matrixValid) generateMatrix()
            if (singularMatrix) return 0.0
            Idata.fill(0.0)
            for (process in processI) process.simProcessI(this)
            val row = AInvdata[pin.id]
            var sum = DD.ZERO
            for (i in Idata.indices) sum = sum.add(row[i].multiply(Idata[i]))
            return sum.toDouble()
        }
    }

    @Test
    fun probesMatchDenseSolverBitForBit() {
        disableLog4jJmx()
        fun run(system: SubSystem, isolated: Boolean): List<Long> {
            val nodes = List(16) { VoltageState().also(system::addState) }
            val feed = VoltageSource("feed", nodes.first(), null)
            val probe = VoltageSource("probe", nodes.last(), if (isolated) nodes[4] else null)
            system.addComponent(feed)
            system.addComponent(probe)
            val links = nodes.zipWithNext { a, b ->
                Resistor(a, b).setResistance(0.25).also(system::addComponent)
            }
            return buildList {
                for (r in listOf(1.68e-7, 0.1, 100.0, 1e9)) {
                    links[8].setResistance(r)
                    for (v in listOf(0.0, -48.0, 1e-8, 230.0, 1e6)) {
                        feed.setVoltage(v)
                        nodes.last().state = v / 2
                        val th = system.getTh(nodes.last(), probe)
                        add(th.voltage.toRawBits())
                        add(th.resistance.toRawBits())
                        add(probe.voltage.toRawBits())
                        add(system.solve(probe.currentState).toRawBits())
                    }
                }
            }
        }
        for (isolated in listOf(false, true)) {
            assertEquals(run(DenseSystem(), isolated), run(SubSystem(null, 0.05), isolated))
        }
    }

    @Test
    fun isHighImpedanceMatchesThreshold() {
        val th = SubSystem.Thevenin()
        th.resistance = 1e7
        assertTrue(!th.isHighImpedance)
        th.resistance = 1e9
        assertTrue(th.isHighImpedance)
    }

    @Test
    fun getThHandlesInfiniteResistance() {
        disableLog4jJmx()
        val subSystem = SubSystem(null, 0.1)
        val node = VoltageState()
        val source = VoltageSource("V").apply { connectTo(node, null) }
        subSystem.addState(node)
        subSystem.addComponent(source)

        val th = subSystem.getTh(node, source)
        assertEquals(1e19, th.resistance)
        assertEquals(0.0, th.voltage)
    }

    @Test
    fun getThHandlesNaNVoltage() {
        disableLog4jJmx()
        val subSystem = SubSystem(null, 0.1)
        val node = VoltageState()
        node.state = Double.NaN
        val source = VoltageSource("V").apply { connectTo(node, null) }
        subSystem.addState(node)
        subSystem.addComponent(source)

        val th = subSystem.getTh(node, source)
        assertTrue(th.voltage.isNaN())
        assertEquals(mods.eln.sim.mna.misc.MnaConst.highImpedance, th.resistance)
    }
}
