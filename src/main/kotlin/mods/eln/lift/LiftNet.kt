package mods.eln.lift

import cpw.mods.fml.common.FMLCommonHandler
import cpw.mods.fml.common.eventhandler.SubscribeEvent
import cpw.mods.fml.common.gameevent.TickEvent
import cpw.mods.fml.common.network.ByteBufUtils
import cpw.mods.fml.common.network.NetworkRegistry
import cpw.mods.fml.common.network.simpleimpl.*
import cpw.mods.fml.relauncher.Side
import io.netty.buffer.ByteBuf
import net.minecraft.util.ChatAllowedCharacters
import mods.eln.misc.Utils
import net.minecraft.entity.player.EntityPlayerMP
import java.util.concurrent.ConcurrentHashMap

class LiftEdit(var x:Int=0,var y:Int=0,var z:Int=0,var floor:Int=0,var style:Int=0,var code:String="",var name:String=""):IMessage {
    override fun toBytes(b:ByteBuf) {
        b.writeInt(x).writeInt(y).writeInt(z).writeInt(floor).writeInt(style)
        ByteBufUtils.writeUTF8String(b,code)
        ByteBufUtils.writeUTF8String(b,name)
    }
    override fun fromBytes(b:ByteBuf) {
        x=b.readInt(); y=b.readInt(); z=b.readInt(); floor=b.readInt(); style=b.readInt()
        code=ByteBufUtils.readUTF8String(b); name=ByteBufUtils.readUTF8String(b)
    }
}
object LiftNet:IMessageHandler<LiftEdit,IMessage> {
    val net=NetworkRegistry.INSTANCE.newSimpleChannel("eln.lift")
    private val pending=ConcurrentHashMap<EntityPlayerMP,LiftEdit>()
    fun register() {
        net.registerMessage(this,LiftEdit::class.java,0,Side.SERVER)
        FMLCommonHandler.instance().bus().register(this)
    }
    override fun onMessage(m:LiftEdit,ctx:MessageContext):IMessage? {
        pending[ctx.serverHandler.playerEntity]=m
        return null
    }
    @SubscribeEvent fun tick(e:TickEvent.ServerTickEvent) {
        if(e.phase!=TickEvent.Phase.END) return
        for((p,m) in pending) {
            if(!pending.remove(p,m) || p.isDead || (m.style!=-1 && p.heldItem?.let { Utils.isWrench(it) }!=true)) continue
            if(p.getDistanceSq(m.x+0.5,m.y+0.5,m.z+0.5)>64 || !p.canPlayerEdit(m.x,m.y,m.z,1,p.heldItem)) continue
            val t=Lifts.find(p.worldObj,m.x,m.y,m.z) ?: continue
            if(m.style<0) {
                val door=t.doorAt(m.x,m.y,m.z)
                if(m.style == -2 && t.travel.locked) t.release(p)
                else if(m.style == -1 && door!=null && t.power && !t.travel.locked && door.y in t.travel.floors) {
                    t.travel.calls.add(door.y)
                    t.sync()
                }
                continue
            }
            if(t.travel.locked || m.style !in 0..2) continue
            if(t.travel.floors.isEmpty()) {
                t.style=m.style
                t.sync()
                continue
            }
            if(m.floor !in t.travel.floors) continue
            val code=ChatAllowedCharacters.filerAllowedCharacters(m.code).trim().take(6)
            val name=ChatAllowedCharacters.filerAllowedCharacters(m.name).trim().take(48)
            if(code.isEmpty()) continue
            t.style=m.style
            t.labels[m.floor]=Label(code,name)
            t.sync()
        }
    }
}
