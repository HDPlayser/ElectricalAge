package mods.eln.mechanical

import mods.eln.server.console.NetworkSnapshot
import mods.eln.sim.mna.component.Resistor
import mods.eln.sim.mna.state.State
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NetworkProbeTest {
    @Test fun overspeedAndShortCircuitLimitGeneratorCommand() {
        assertEquals(7200.0, idleMotorVoltage(129240.0, 7200.0, 0.0, 1e19, 10.0))
        assertEquals(0.1, idleMotorVoltage(129240.0, 7200.0, 0.0, 0.01, 10.0))
    }

    @Test fun parallelDrivesCannotPushPastTarget() {
        var energy = 6639999.0
        repeat(8) {
            energy += motorWork(1e12, 32000.0, 0.05, 0.99, energy, 6640000.0)
        }
        assertEquals(6640000.0, energy)
        assertEquals(0.0, motorWork(1e12, 32000.0, 0.05, 0.99, 2.14e9, energy))
        assertEquals(1584.0, motorWork(1e12, 32000.0, 0.05, 0.99, 0.0, energy))
        assertEquals(0.0, motorWork(Double.POSITIVE_INFINITY, 32000.0, 0.05, 0.99, 0.0, energy))
    }

    @Test fun circulatingPowerCostsEnergy() {
        val drive = motorWork(500.0, 1000.0, 0.05, 0.99, 500.0, 5000.0)
        val reverse = motorWork(-500.0, 1000.0, 0.05, 0.99, 500.0, 5000.0)
        assertTrue(drive + reverse < 0.0)
    }

    @Test fun visitsCyclesOnceAndDoesNotCrossGround() {
        val a = State()
        val b = State()
        val c = State()
        Resistor(a, b)
        Resistor(b, c)
        Resistor(c, a)
        Resistor(c, null)
        Resistor(State(), null)
        val graph = NetworkSnapshot()
        graph.traverse(listOf(a))
        assertEquals(setOf(a, b, c), graph.states.keys)
        assertEquals(4, graph.components.size)
    }
}
