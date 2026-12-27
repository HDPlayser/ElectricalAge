package mods.eln.lift

import net.minecraft.client.Minecraft
import net.minecraft.client.audio.MovingSound
import net.minecraft.item.ItemRecord
import net.minecraft.util.ResourceLocation
import kotlin.math.abs

internal object LiftAudio {
    private val motors=mutableMapOf<LiftTile,Loop>()
    private var music:Loop?=null

    private class Loop(val tile:LiftTile,val record:ItemRecord?) :
        MovingSound(record?.getRecordResource("records."+record.recordName) ?: ResourceLocation("eln:lift_drive")) {
        init {
            repeat=true
            if(record!=null) field_147666_i=net.minecraft.client.audio.ISound.AttenuationType.NONE
            update()
        }
        override fun update() {
            xPosF=(tile.west+tile.east)*0.5f
            yPosF=tile.travel.level.toFloat()+1.3f
            zPosF=(tile.north+tile.south)*0.5f
            val speed=(abs(tile.travel.speed)/0.18).toFloat().coerceIn(0f,1f)
            if(record==null) {
                volume=0.10f+0.21f*speed
                field_147663_c=0.72f+0.36f*speed
            } else volume=0.48f
        }
    }

    fun tick() {
        val mc=Minecraft.getMinecraft()
        val handler=mc.soundHandler
        val player=mc.thePlayer
        val lifts=mc.theWorld?.let { Lifts.nearby(it) }.orEmpty()
        val moving=lifts.filter {
            player!=null && it.power && it.travel.speed!=0.0 &&
                player.getDistanceSq((it.west+it.east)/2.0,it.travel.level+1.3,(it.north+it.south)/2.0)<256
        }
        for(tile in motors.keys.toList()) if(tile !in moving)
            motors.remove(tile)?.let { handler.stopSound(it) }
        for(tile in moving) motors.getOrPut(tile) {
            Loop(tile,null).also { handler.playSound(it) }
        }

        // Test the local listener's body centre, independent of doors and motor.
        val cabin=if(player==null || player.isDead) null else lifts.firstOrNull {
            it.insideCabin(player.posX,(player.boundingBox.minY+player.boundingBox.maxY)*0.5,player.posZ)
        }
        val record=cabin?.disc?.item as? ItemRecord
        val old=music
        if(old!=null && old.tile===cabin && old.record===record) return
        if(old!=null) handler.stopSound(old)
        music=if(cabin!=null && record!=null) Loop(cabin,record).also { handler.playSound(it) } else null
    }
}
