package mods.eln.mechanical

import mods.eln.sim.mna.RootSystem
import mods.eln.sim.mna.component.Resistor
import mods.eln.sim.mna.component.VoltageSource
import mods.eln.sim.mna.state.VoltageState
import mods.eln.sim.mna.misc.IRootSystemPreStepProcess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MachineControlTest {
    @Test
    fun stalledMotorIntegratesOnlyOneSecondAcrossSolverIterations() {
        for (iterations in listOf(1, 10, 50)) {
            val root = RootSystem(0.01, iterations)
            val motor = MotorCurrentController()
            var amps = 0.0
            root.addProcess(IRootSystemPreStepProcess {
                amps = motor.step(20.0, 1.0 / 6, 1.0 / 12, 100.0 / 3,
                    480.0, 480.0, 0.005, root.preStepPeriod, 0.1)
            })
            repeat(100) { root.step() }
            assertEquals(4.84, amps, 0.02)
        }
    }

    @Test
    fun steadyLoadAt480Volts() {
        for (dt in listOf(0.01, 0.05)) {
            val motor = MotorCurrentController()
            var speed = 180.0
            repeat((60 / dt).toInt()) { tick ->
                val amps = motor.step(200 - speed, 1.0 / 6, 1.0 / 12, 100.0 / 3,
                    480.0, 480 - speed * 2.4, 0.005, dt, 0.1)
                speed = kotlin.math.sqrt(speed * speed + 2 * (480 * amps - 960) * dt)
                if (tick * dt > 50) assertEquals(2.0, amps, 0.01)
            }
        }
    }

    @Test
    fun overspeedUnwindsIntegral() {
        val motor = MotorCurrentController()
        fun step(error: Double) = motor.step(error, 0.1, 0.05, 30.0, 480.0, 100.0, 0.01, 0.05, 0.1)
        repeat(100) { step(10.0) }
        assertTrue(step(0.0) > 2.0)
        repeat(150) { step(-10.0) }
        assertEquals(0.0, step(0.0), 1e-6)
    }

    @Test
    fun generatorDroopAndCurrentLimit() {
        mods.eln.disableLog4jJmx()
        val root = RootSystem(0.01, 1)
        val shaft = ShaftNetwork()
        val terminal = VoltageState()
        val bus = VoltageState()
        val external = VoltageSource("bus", bus, null).setVoltage(470.0)
        val source = GeneratorSource(terminal, null, 1.0, 20.0, Any()) { shaft }
        root.addState(terminal)
        root.addState(bus)
        root.addComponent(external)
        root.addComponent(source)
        root.addComponent(Resistor(terminal, bus).setResistance(0.01))
        root.addProcess(IRootSystemPreStepProcess { source.regulate(480.1) })
        root.step()
        assertEquals(470.1, source.voltage, 1e-8)
        external.setVoltage(400.0)
        root.step()
        assertEquals(400.2, source.voltage, 1e-8)
        assertEquals(20.0, source.current, 1e-8)
        assertEquals(8004.0, source.power, 1e-7)
    }

    @Test fun parallelGeneratorsFollowSpeedWithoutCirculation() {
        mods.eln.disableLog4jJmx()
        val root = RootSystem(0.01, 1)
        val shaft = ShaftNetwork()
        val model = Any()
        val bus = VoltageState()
        root.addState(bus)
        var target = 0.0
        val bank = listOf(0.000778, 0.000748, 0.000778).map { resistance ->
            val pin = VoltageState()
            val source = GeneratorSource(pin, null, 24.0, 22.5, model) { shaft }
            root.addState(pin)
            root.addComponent(source)
            root.addComponent(Resistor(pin, bus).setResistance(resistance))
            root.addProcess(IRootSystemPreStepProcess { source.regulate(target) })
            source
        }
        for (speed in listOf(7.59176652, 12.0792, 16.828, 200.0, 0.0, 200.0)) {
            target = 36.0 * speed
            root.step()
            assertEquals(target, bus.state, 1e-6)
            bank.forEach { assertEquals(0.0, it.current, 1e-7) }
        }
        val load = Resistor(bus, null).setResistance(160.0)
        root.addComponent(load)
        root.step()
        bank.forEach { assertEquals(7200.0 / 504.0, it.current, 0.001) }
        assertEquals(load.current, bank.sumOf { it.current }, 1e-6)
        load.setResistance(0.01)
        root.step()
        bank.forEach { assertEquals(22.5, it.current, 0.001) }
        root.removeComponent(load)
        load.breakConnection()
        root.step()
        assertEquals(7200.0, bus.state, 1e-6)
        bank.forEach { assertEquals(0.0, it.current, 1e-7) }
    }

    @Test fun shortOnOneCircuitDoesNotLimitAnotherOnTheSameShaft() {
        mods.eln.disableLog4jJmx()
        val root = RootSystem(0.01, 4)
        val shaft = ShaftNetwork()
        val model = Any()
        val outputs = List(2) {
            val pin = VoltageState()
            val source = GeneratorSource(pin, null, 24.0, 22.5, model) { shaft }
            root.addState(pin)
            root.addComponent(source)
            root.addProcess(IRootSystemPreStepProcess { source.regulate(7200.0) })
            source
        }
        root.addComponent(Resistor(outputs.first().aPin, null).setResistance(0.01))
        root.step()
        assertEquals(22.5, outputs.first().current, 1e-6)
        assertEquals(7200.0, outputs.last().voltage, 1e-6)
        assertEquals(0.0, outputs.last().current, 1e-7)
    }
}
