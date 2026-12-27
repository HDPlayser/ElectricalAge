package mods.eln.shade

import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.player.EntityPlayerMP
import mods.eln.gui.ISlotSkin.SlotSkin
import mods.eln.gui.SlotWithSkin
import mods.eln.misc.BasicContainer
import net.minecraft.inventory.InventoryBasic
import net.minecraft.inventory.ICrafting
import net.minecraft.item.ItemStack
import net.minecraft.world.World

class ShadeContainer private constructor(player: EntityPlayer, val tile: ShadeTile, val panel: Boolean) :
    BasicContainer(player, if (panel) InventoryBasic("eln.shadeSwitch", false, 0) else tile.inventory,
        if (panel) emptyArray() else arrayOf(object : SlotWithSkin(tile.inventory, 0, 144, 32, SlotSkin.big) {
            override fun isItemValid(stack: ItemStack) = stack.item === Shades.roller || stack.item === Shades.slats || stack.item === Shades.awning
        })) {
    private val initialKind = tile.kind

    override fun onContainerClosed(player: EntityPlayer) {
        super.onContainerClosed(player)
        if (player !is EntityPlayerMP || !canInteractWith(player)) return
        ShadeNetwork.applyPending(player, this)
        if (!panel) ShadePlacement.save(player, tile, initialKind)
    }

    var radioCount = 0
    var powerCount = 0
    private var ticks = 0

    companion object {
        @JvmStatic fun open(player: EntityPlayer, world: World, x: Int, y: Int, z: Int): ShadeContainer? {
            val tile = world.getTileEntity(x, y, z) as? ShadeTile ?: return null
            return ShadeContainer(player, tile, tile.getBlockType() === Shades.switch)
        }
    }

    override fun canInteractWith(player: EntityPlayer) = !tile.isInvalid && player.worldObj === tile.worldObj &&
        player.getDistanceSq(tile.xCoord + .5, tile.yCoord + .5, tile.zCoord + .5) <= 64

    override fun detectAndSendChanges() {
        super.detectAndSendChanges()
        if (tile.worldObj.isRemote || ticks++ % 5 != 0) return
        val head = if (panel) tile else tile.row().first()
        val radio = ShadeRadio.connections(head, panel)
        val power = if (panel) 0 else head.supplies().map { it.element }.distinct().size
        for (c in crafters.filterIsInstance<ICrafting>()) {
            if (radio != radioCount) c.sendProgressBarUpdate(this, 0, radio)
            if (power != powerCount) c.sendProgressBarUpdate(this, 1, power)
        }
        radioCount = radio
        powerCount = power
    }

    override fun updateProgressBar(id: Int, value: Int) {
        if (id == 0) radioCount = value else powerCount = value
    }
}
