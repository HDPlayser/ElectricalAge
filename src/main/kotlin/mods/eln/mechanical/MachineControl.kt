package mods.eln.mechanical

// Limit the generator command against the measured circuit, even on a shorted bus.
internal fun idleMotorVoltage(emf: Double, ratedV: Double, busV: Double, ohms: Double, limitA: Double): Double {
    val openCircuit = emf.coerceIn(0.0, ratedV)
    if (ohms > 1e8) return openCircuit
    return openCircuit.coerceIn(busV, busV + ohms * limitA)
}

// Bound only positive drive work. A turbine may legitimately spin this shaft faster.
internal fun motorWork(inputW: Double, ratedW: Double, seconds: Double, efficiency: Double,
                       energyJ: Double, targetJ: Double): Double {
    if (!inputW.isFinite() || !seconds.isFinite() || seconds <= 0.0) return 0.0
    val work = if (inputW < 0.0) {
        // Preserve the deliberately poor reverse efficiency.
        maxOf(-energyJ, inputW * seconds * 10.0 * efficiency)
    } else {
        minOf((targetJ - energyJ).coerceAtLeast(0.0), minOf(inputW, ratedW) * seconds * efficiency)
    }
    return if (work.isFinite()) work else 0.0
}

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
