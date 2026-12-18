package mods.eln.mechanical

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MachineControlTest {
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
        assertEquals(470.1, generatorVoltage(480.1, 470.0, 0.01, 1.0, 20.0), 1e-8)
        assertEquals(400.2, generatorVoltage(480.0, 400.0, 0.01, 1.0, 20.0), 1e-8)
    }
}
