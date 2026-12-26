package mods.eln.transparentnode.floodlight

import mods.eln.item.lampitem.LampItemSlot
import mods.eln.misc.BasicContainer
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.inventory.IInventory

class FloodlightContainer(player: EntityPlayer, inventory: IInventory, descriptor: FloodlightDescriptor,
    private val remember: ((EntityPlayer) -> Unit)? = null
) :
    BasicContainer(player, inventory, arrayOf(
        LampItemSlot(inventory, LAMP_SLOT_1_ID, 70+1, 61+1, 1, descriptor.acceptedLampTypes),
        LampItemSlot(inventory, LAMP_SLOT_2_ID, 88+1, 61+1, 1, descriptor.acceptedLampTypes)
    )) {

    override fun onContainerClosed(player: EntityPlayer) {
        super.onContainerClosed(player)
        remember?.invoke(player)
    }

    companion object {
        const val LAMP_SLOT_1_ID: Int = 0
        const val LAMP_SLOT_2_ID: Int = 1
    }

}