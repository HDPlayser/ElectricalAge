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

class LiftEdit(var x:Int=0,var y:Int=0,var z:Int=0,var floor:Int=0,var style:Int=0,var code:String="",var name:String="",var slot:Int=-1,var source:Int=-1):IMessage {
    override fun toBytes(b:ByteBuf) {
        b.writeInt(x).writeInt(y).writeInt(z).writeInt(floor).writeInt(style)
        ByteBufUtils.writeUTF8String(b,code)
        ByteBufUtils.writeUTF8String(b,name)
        b.writeByte(slot).writeByte(source)
    }
    override fun fromBytes(b:ByteBuf) {
        x=b.readInt(); y=b.readInt(); z=b.readInt(); floor=b.readInt(); style=b.readInt()
        code=ByteBufUtils.readUTF8String(b); name=ByteBufUtils.readUTF8String(b)
        slot=b.readByte().toInt(); source=b.readByte().toInt()
    }
}
object LiftNet:IMessageHandler<LiftEdit,IMessage> {
    val net=NetworkRegistry.INSTANCE.newSimpleChannel("eln.lift")
    private val pending=ConcurrentHashMap<EntityPlayerMP,java.util.concurrent.ArrayBlockingQueue<LiftEdit>>()
    fun register() {
        net.registerMessage(this,LiftEdit::class.java,0,Side.SERVER)
        FMLCommonHandler.instance().bus().register(this)
    }
    override fun onMessage(m:LiftEdit,ctx:MessageContext):IMessage? {
        pending.compute(ctx.serverHandler.playerEntity) { _,q -> (q ?: java.util.concurrent.ArrayBlockingQueue(32)).also { it.offer(m) } }
        return null
    }
    @SubscribeEvent fun tick(e:TickEvent.ServerTickEvent) {
        if(e.phase!=TickEvent.Phase.END) return
        for(p in pending.keys) for(m in pending.remove(p) ?: continue) {
            if(p.isDead || (m.style!=-1 && p.heldItem?.let { Utils.isWrench(it) }!=true)) continue
            if(p.getDistanceSq(m.x+0.5,m.y+0.5,m.z+0.5)>64 || !p.canPlayerEdit(m.x,m.y,m.z,1,p.heldItem)) continue
            val t=Lifts.find(p.worldObj,m.x,m.y,m.z) ?: continue
            if(m.style == -4) {
                if(!t.built || m.source !in -1..35) continue
                val inv=p.inventory
                if(m.source<0) {
                    val old=t.disc ?: continue
                    val free=inv.getFirstEmptyStack()
                    if(free<0) continue
                    inv.setInventorySlotContents(free,old)
                    t.disc=null
                } else {
                    if(t.disc!=null || inv.getStackInSlot(m.source)?.item !is net.minecraft.item.ItemRecord) continue
                    t.disc=inv.decrStackSize(m.source,1)
                }
                inv.markDirty()
                p.inventoryContainer.detectAndSendChanges()
                t.sync()
                continue
            }
            if(m.style == -3) {
                if(m.slot !in 0..8 || m.source !in -1..35 || t.travel.locked) continue
                if(m.slot>=6 && m.floor !in t.travel.floors) continue
                val slots=t.decor.templates(m.slot)
                val key=if(m.slot>=6) m.floor else m.slot
                if(m.source<0) slots.remove(key)
                else slots[key]=Finish.from(p.inventory.getStackInSlot(m.source)) ?: continue
                t.sync()
                continue
            }
            if(m.style<0) {
                val door=t.doorAt(m.x,m.y,m.z)
                if(m.style == -2 && t.travel.locked) t.release(p)
                else if(m.style == -1 && door!=null && t.power && !t.travel.locked && door.y in t.travel.floors) {
                    t.requestFloor(door.y,m.x+0.5,door.y+door.buttonY,m.z+0.5)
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
