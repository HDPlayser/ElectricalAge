package mods.eln.lift

import kotlin.math.*

data class Landing(val y:Int, val side:Int, val start:Int, val width:Int, val height:Int) {
    // Measured from the centre of the opening, viewed from the landing.
    val buttonOffset get() = width/2.0+0.5
    val buttonAxis get() = start+width/2.0 + if(side==0 || side==3) buttonOffset else -buttonOffset
    val buttonY get() = min(1.17,height-0.4)
}

data class Label(val code:String, val name:String)

class Travel {
    val calls = sortedSetOf<Int>()
    var level = 0.0
    var speed = 0.0
    var direction = 1
    var shown = 0
    var opening = 0
    var waitTicks = 0
    var locked = false
    var hatch = false
    var manual = -1
    var height = 3
    var floors = listOf<Int>()
    val fraction get() = opening / 30.0
    fun configure(doors:List<Landing>, ceiling:Int) {
        floors = doors.map { it.y }.distinct().filter { it <= ceiling-2 }.sorted()
        height = min(max(3, doors.filter { it.y in floors }.maxOfOrNull { it.height } ?: 3), ceiling-(floors.lastOrNull() ?: 0))
        calls.retainAll(floors.toSet())
    }

    fun reset(clear:Boolean):Boolean {
        if (!clear || hatch || manual >= 0 || opening != 0) return false
        locked = false
        return true
    }

    fun needsClearance(power:Boolean)=power && !locked && !hatch && manual<0 && floors.isNotEmpty() &&
        opening==0 && waitTicks==0 && calls.isNotEmpty() &&
        !(speed==0.0 && level==level.toInt().toDouble() && level.toInt() in calls)

    fun arrivedFrom(previous:Double)=previous!=level && speed==0.0 && waitTicks>0

    fun step(power:Boolean, clear:Boolean, beam:Boolean) {
        if (!power || locked || hatch || manual >= 0 || floors.isEmpty()) {
            speed = 0.0
            return
        }
        val here = level.roundToInt()
        if (opening > 0 || waitTicks > 0 || (speed == 0.0 && level == here.toDouble() && here in calls)) {
            if (calls.remove(here) || beam) waitTicks = 100
            if (waitTicks > 0) {
                if (opening < 30) opening++ else if (!beam) waitTicks--
            } else opening--
            return
        }
        if (!clear || calls.isEmpty()) { speed = 0.0; return }
        // Only accept an intermediate stop if normal deceleration can reach it.
        val braking = speed*speed / (2*ACCEL) - abs(speed)/2
        fun next() = calls.filter { (it-level)*direction >= max(0.0, braking-1e-6) }.minByOrNull { abs(it-level) }
        val goal = next() ?: run {
            if (speed != 0.0) { speed=0.0; return }
            direction *= -1
            next() ?: return
        }
        val left = abs(goal-level)
        val old = level
        val safe = sqrt(2*ACCEL*left + ACCEL*ACCEL/4) - ACCEL/2
        speed = direction * minOf(abs(speed)+ACCEL, 0.18, safe)
        if (left <= abs(speed)+1e-6) {
            level = goal.toDouble()
            speed = 0.0
            waitTicks = 100
        } else level += speed
        floors.filter { (it-old)*direction > 0 && (it-level)*direction <= 0 }
            .forEach { shown = it }
    }

    companion object { const val ACCEL = 0.009 }
}

internal object Ride {
    // Two ticks of travel at maximum speed, plus a small rounding allowance.
    const val contact=0.38
    fun feet(feet:Double,old:Double,floor:Double,grounded:Boolean,velocity:Double):Double {
        val relative=feet-old
        if(relative<=0.0 || (velocity<=0.0 && relative<=if(grounded) contact else 0.015)) return floor
        return floor+relative
    }
}
