package mods.eln.node

import mods.eln.item.lampitem.LedWhite
import mods.eln.Eln
import mods.eln.item.lampitem.BoilerplateLampData
import mods.eln.item.lampitem.LampDescriptor
import mods.eln.misc.Utils
import mods.eln.sixnode.currentcable.CurrentCableDescriptor
import mods.eln.sixnode.electricalcable.ElectricalCableDescriptor
import mods.eln.sixnode.electricalcable.IUtilityCableInventory
import mods.eln.sixnode.electricalcable.UtilityCableDescriptor
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.inventory.IInventory
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound

internal object LampPlacement {
    private fun enabled(player: EntityPlayer) =
        !player.worldObj.isRemote && Eln.config.getBooleanOrElse("gameplay.qol.rememberLampPlacement", true)

    fun settings(player: EntityPlayer, key: String): NBTTagCompound? =
        if (enabled(player) && player.entityData.hasKey(key)) player.entityData.getCompoundTag(key) else null

    fun save(player: EntityPlayer, key: String, inventory: IInventory?, settings: (NBTTagCompound) -> Unit) {
        if (!enabled(player)) return
        val saved = NBTTagCompound()
        settings(saved)
        for (slot in 0 until (inventory?.sizeInventory ?: 0)) {
            val stack = inventory?.getStackInSlot(slot) ?: continue
            saved.setTag("slot$slot", stack.writeToNBT(NBTTagCompound()))
        }
        player.entityData.setTag(key, saved)
    }

    fun restore(player: EntityPlayer, key: String, inventory: IInventory,
                types: Array<BoilerplateLampData>, cableSlot: Int?): NBTTagCompound? {
        val saved = settings(player, key) ?: return null
        val free = player.capabilities.isCreativeMode &&
            Eln.config.getBooleanOrElse("gameplay.qol.creativeNoConsumeInsertedItems", false)
        for (slot in 0 until inventory.sizeInventory) {
            if (inventory.getStackInSlot(slot) != null || !saved.hasKey("slot$slot")) continue
            val wanted = ItemStack.loadItemStackFromNBT(saved.getCompoundTag("slot$slot")) ?: continue
            val descriptor = Utils.getItemObject(wanted)
            if (slot == cableSlot) {
                if (descriptor !is CurrentCableDescriptor &&
                    (descriptor !is ElectricalCableDescriptor || descriptor.signalWire)) continue
            } else if (descriptor !is LampDescriptor || descriptor.lampData.technology !in types) continue

            // Match the type only. Wear and other item data come from the actual stack.
            for ((index, stack) in player.inventory.mainInventory.withIndex()) {
                if (stack == null || stack.stackSize <= 0 || !wanted.isItemEqual(stack)) continue
                if (descriptor is UtilityCableDescriptor) {
                    if (!IUtilityCableInventory.trimCable(stack, inventory, slot, free)) continue
                    if (stack.stackSize <= 0) player.inventory.setInventorySlotContents(index, null)
                } else {
                    val part = if (free) stack.copy().apply { stackSize = 1 } else player.inventory.decrStackSize(index, 1)
                    LedWhite.read(wanted)?.save(part)
                    inventory.setInventorySlotContents(slot, part)
                }
                player.inventory.markDirty()
                break
            }
        }
        return saved
    }
}
