package mods.eln.lift

import net.minecraft.block.Block
import net.minecraft.block.material.Material
import net.minecraft.item.ItemBlock
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.world.World
import net.minecraft.world.WorldSavedData

// Registry names survive ID remapping. Never copy inventories or tile entity data.
data class Finish(val id:String,val damage:Int) {
    val block get()=Block.blockRegistry.getObject(id) as? Block
    val glass get()=block?.material===Material.glass
    fun stack():ItemStack? = block?.let { ItemStack(it,1,damage) }?.takeIf { it.item!=null }

    companion object {
        fun from(stack:ItemStack?):Finish? {
            val item=stack?.item as? ItemBlock ?: return null
            val block=Block.getBlockFromItem(item)
            if(block is LiftPart || block.material===Material.air) return null
            return Finish(Block.blockRegistry.getNameForObject(block) ?: return null,stack.itemDamage)
        }
    }
}

class LiftDecor {
    // Minecraft face IDs for frame skins. Cabin slots are N, S, W, E, floor, ceiling.
    val faces=mutableMapOf<Int,Finish>()
    val cabin=mutableMapOf<Int,Finish>()
    val landings=mutableMapOf<Int,Finish>()
    val doors=mutableMapOf<Int,Finish>()
    val sills=mutableMapOf<Int,Finish>()
    fun templates(slot:Int)=when(slot) {
        6 -> landings
        7 -> doors
        8 -> sills
        else -> cabin
    }
    fun empty()=faces.isEmpty() && cabin.isEmpty() && landings.isEmpty() && doors.isEmpty() && sills.isEmpty()
    fun write():NBTTagCompound {
        val n=NBTTagCompound()
        fun put(key:String,values:Map<Int,Finish>) {
            n.setIntArray(key,values.keys.toIntArray())
            for((slot,f) in values) {
                n.setString("$key$slot",f.id)
                n.setInteger("$key$slot.meta",f.damage)
            }
        }
        put("frame",faces); put("cab",cabin); put("stop",landings); put("door",doors); put("sill",sills)
        return n
    }
    fun read(n:NBTTagCompound) {
        fun load(key:String,values:MutableMap<Int,Finish>,range:IntRange) {
            values.clear()
            for(slot in n.getIntArray(key)) {
                if(slot !in range) continue
                val id=n.getString("$key$slot")
                if(id.isNotEmpty()) values[slot]=Finish(id,n.getInteger("$key$slot.meta"))
            }
        }
        load("frame",faces,0..5); load("cab",cabin,0..5); load("stop",landings,0..255)
        load("door",doors,0..255); load("sill",sills,0..255)
    }
}

// Only detached frames need a world record. A replacement at the same position
// takes ownership of that record, so clearing a face cannot resurrect an old skin.
class RemovedLiftDecor(key:String):WorldSavedData(key) {
    private var data=NBTTagCompound()
    override fun readFromNBT(n:NBTTagCompound) { data=n.getCompoundTag("locations") }
    override fun writeToNBT(n:NBTTagCompound) { n.setTag("locations",data) }
    fun remember(key:String,n:NBTTagCompound) {
        data.setTag(key,n)
        markDirty()
    }
    fun take(key:String):NBTTagCompound? {
        if(!data.hasKey(key)) return null
        val n=data.getCompoundTag(key)
        data.removeTag(key)
        markDirty()
        return n
    }
    companion object {
        fun of(w:World):RemovedLiftDecor {
            val key="eln.lift.decor."+w.provider.dimensionId
            val storage=w.perWorldStorage
            return storage.loadData(RemovedLiftDecor::class.java,key) as? RemovedLiftDecor
                ?: RemovedLiftDecor(key).also { storage.setData(key,it) }
        }
    }
}
