package mods.eln.transparentnode.fence

import kotlin.math.abs
import mods.eln.misc.PhysicalInterpolator

internal class DoorSwing {
    private val motion = PhysicalInterpolator(.4f, 8f, .9f, 0f)
    private var initialized = false
    val degrees get() = 90f * motion.get()

    fun target(open: Boolean) {
        val destination = if (open) 1f else 0f
        if (!initialized) motion.setPos(destination) else motion.target = destination
        initialized = true
    }

    fun advance(seconds: Float) {
        var remaining = seconds.coerceAtMost(.1f)
        while (remaining > 0f) {
            val step = minOf(remaining, .01f)
            motion.step(step)
            remaining -= step
        }
    }
}

internal enum class DoorMode { MANUAL, CLOSE, OPEN, LOCK, PULSE }

internal class DoorControl {
    var mode = DoorMode.MANUAL
    var open = false
    var delay = 3
    var locked = false
        private set
    var active = false
    private var remaining = 0.0

    fun toggle() {
        if (locked) return
        open = !open
        remaining = delay.toDouble()
    }

    fun step(signal: Boolean, dt: Double) {
        locked = mode == DoorMode.LOCK && signal
        if (!signal) remaining = 0.0
        if (signal) when (mode) {
            DoorMode.LOCK -> open = false
            DoorMode.PULSE -> if (!active) open = !open
            DoorMode.OPEN, DoorMode.CLOSE -> {
                remaining -= dt
                if (!active || remaining <= 1e-8) open = mode == DoorMode.OPEN
            }
            DoorMode.MANUAL -> Unit
        }
        active = signal
    }

    fun feedback(source: Double, forward: Boolean) = when {
        open -> 0.0
        forward -> source
        else -> 1.0
    }
}

internal fun fenceVoltage(supply: Double, bus: Boolean, enabled: Boolean) =
    if (supply.isFinite() && (!bus || enabled)) abs(supply) else 0.0

internal fun fenceDamage(voltage: Double) = (abs(voltage) / 50.0).toFloat()
internal fun canShock(now: Long, last: Long) = now < last || now - last >= 20
