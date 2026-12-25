package mods.eln.mechanical

import mods.eln.sim.mna.SubSystem
import mods.eln.sim.mna.component.VoltageSource
import mods.eln.sim.mna.state.State

/**
 * Parallel branches of one speed-controlled source. Stamp the regulator's load
 * slope into the matrix, so the solver shares current in the same solve.
 * This is a control law, not another winding resistor dissipating shaft power.
 */
internal class GeneratorSource(
    positive: State, negative: State?, private val droop: Double,
    private val limit: Double, private val model: Any, private val shaft: () -> ShaftNetwork
) : VoltageSource("PowerSource", positive, negative) {
    override fun applyToSubsystem(s: SubSystem) {
        super.applyToSubsystem(s)
        // MNA source state is positive for current entering the generator.
        s.addToA(currentState, currentState, -droop)
    }

    // Metering and shaft power use actual terminal voltage, not field excitation.
    override fun getVoltage() = aPin.state - (bPin?.state ?: 0.0)

    fun regulate(target: Double) {
        val system = subSystem ?: return
        val network = shaft()
        // Re-evaluate membership on each pass after cable or shaft changes.
        // Only the first matching branch in this matrix drives the bank.
        val bank = ArrayList<GeneratorSource>()
        for (c in system.component) {
            if (c !is GeneratorSource || c.model !== model || c.shaft() !== network) continue
            if (bank.isEmpty() && c !== this) return
            bank.add(c)
        }
        val emf = if (target.isFinite()) target.coerceAtLeast(0.0) else 0.0
        for (branch in bank) branch.setVoltage(emf)
        // With identical excitation all passive unloaded branches already have zero current.
        // Reduce the common excitation only when an actual branch would exceed its limit.
        var overloaded = false
        for (branch in bank) {
            branch.requested = -system.solve(branch.currentState)
            if (branch.requested > limit) overloaded = true
        }
        if (!overloaded) return

        // The circuit is linear during this pre-step. A second solve at zero
        // excitation gives each branch's intercept, including external sources.
        for (branch in bank) branch.setVoltage(0.0)
        var fraction = 1.0
        for (branch in bank) {
            if (branch.requested <= limit) continue
            val offset = -system.solve(branch.currentState)
            val slope = branch.requested - offset
            fraction = minOf(fraction, if (slope > 0.0) ((limit - offset) / slope).coerceIn(0.0, 1.0) else 0.0)
        }
        for (branch in bank) branch.setVoltage(emf * fraction)
    }

    private var requested = 0.0
}
