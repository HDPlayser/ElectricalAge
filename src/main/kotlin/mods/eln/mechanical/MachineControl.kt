package mods.eln.mechanical

internal class MotorCurrentController {
    private var integral = 0.0
    private var current = 0.0

    fun reset() {
        integral = 0.0
        current = 0.0
    }

    fun step(error: Double, kp: Double, ki: Double, limit: Double, nominalVoltage: Double,
             headroom: Double, resistance: Double, dt: Double, filterTime: Double): Double {
        // Taper torque over the last 5% of supply voltage even on a stiff bus.
        val available = (headroom / maxOf(resistance, 0.05 * nominalVoltage / limit)).coerceIn(0.0, limit)
        val proportional = kp * error
        val candidate = (integral + ki * error * dt).coerceIn(0.0, limit)
        if (error <= 0.0 || proportional + candidate <= available) integral = candidate
        val target = (proportional + integral).coerceIn(0.0, available)
        current += (target - current) * (dt / filterTime).coerceIn(0.0, 1.0)
        // Never command a voltage below the back EMF when the supply falls.
        current = current.coerceAtMost(available)
        return current
    }
}

internal fun generatorVoltage(target: Double, bus: Double, resistance: Double, droop: Double, limit: Double): Double {
    // Solve U = target - I * droop and U = bus + I * resistance together.
    val current = ((target - bus) / (resistance + droop)).coerceAtMost(limit)
    return (bus + current * resistance).coerceAtLeast(0.0)
}
