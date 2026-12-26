package mods.eln.sixnode.lampsocket

import mods.eln.cable.CableItemSlot
import mods.eln.item.lampitem.LampItemSlot
import mods.eln.misc.BasicContainer
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.inventory.IInventory

class LampSocketContainer(player: EntityPlayer, inventory: IInventory, descriptor: LampSocketDescriptor,
    private val remember: ((EntityPlayer) -> Unit)? = null
) :
    BasicContainer(
        player, inventory, arrayOf(
            LampItemSlot(inventory, LAMP_SLOT_ID, 11, 22, 1, descriptor.acceptedLampTypes),
            CableItemSlot(inventory, CABLE_SLOT_ID, 185, 22, 1, false, REQUIRED_CABLE_LENGTH)
        )
    ) {

    override fun onContainerClosed(player: EntityPlayer) {
        super.onContainerClosed(player)
        remember?.invoke(player)
    }

    companion object {
        const val LAMP_SLOT_ID = 0
        const val CABLE_SLOT_ID = 1

        // This applies only for utility cables
        const val REQUIRED_CABLE_LENGTH = 1.0
    }

}