package mods.eln.lift

import net.minecraft.nbt.NBTTagCompound

/** Only Travel.step and the supply can change these fields during a tick.
 * Calls can be removed here, but additions always go through requestFloor + sync. */
internal class MotionState(tile:LiftTile) {
    private val level=tile.travel.level
    private val speed=tile.travel.speed
    private val direction=tile.travel.direction
    private val opening=tile.travel.opening
    private val shown=tile.travel.shown
    private val power=tile.power
    private val calls=tile.travel.calls.size

    fun matches(tile:LiftTile)=with(tile.travel) {
        level==this@MotionState.level && speed==this@MotionState.speed &&
            direction==this@MotionState.direction && opening==this@MotionState.opening &&
            shown==this@MotionState.shown && tile.power==this@MotionState.power &&
            calls.size==this@MotionState.calls
    }

    fun changes(tile:LiftTile)=NBTTagCompound().also { n ->
        val t=tile.travel
        n.setBoolean("motion",true)
        if(level!=t.level) n.setDouble("level",t.level)
        if(speed!=t.speed) n.setDouble("speed",t.speed)
        if(direction!=t.direction) n.setInteger("dir",t.direction)
        if(opening!=t.opening) n.setInteger("opening",t.opening)
        if(shown!=t.shown) n.setInteger("shown",t.shown)
        if(power!=tile.power) n.setBoolean("power",tile.power)
        if(calls!=t.calls.size) n.setIntArray("calls",t.calls.toIntArray())
    }

    companion object {
        fun applyChanges(tile:LiftTile,n:NBTTagCompound) {
            val t=tile.travel
            if(n.hasKey("level")) t.level=n.getDouble("level")
            if(n.hasKey("speed")) t.speed=n.getDouble("speed")
            if(n.hasKey("dir")) t.direction=n.getInteger("dir")
            if(n.hasKey("opening")) t.opening=n.getInteger("opening")
            if(n.hasKey("shown")) t.shown=n.getInteger("shown")
            if(n.hasKey("power")) tile.power=n.getBoolean("power")
            if(n.hasKey("calls")) {
                t.calls.clear()
                t.calls.addAll(n.getIntArray("calls").toList())
            }
        }
    }
}
