package mods.eln.shade

import mods.eln.Eln
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.player.InventoryPlayer
import net.minecraft.item.Item
import net.minecraft.item.ItemStack

internal object ShadePlacement {
    private const val KEY = "eln.ShadePlacement"
    private val enabled get() = Eln.config.getBooleanOrElse("gameplay.qol.rememberShadePlacement", true)

    fun save(player: EntityPlayer, tile: ShadeTile, initialKind: Int) {
        if (!enabled) return
        val saved = player.entityData.getCompoundTag(KEY)
        // Inspecting a housing placed without stock should not forget the insert.
        if (tile.kind != 0 || initialKind != 0) saved.setInteger("kind", tile.kind)
        saved.setString("channel", tile.channel)
        saved.setString("supply", tile.supply)
        player.entityData.setTag(KEY, saved)
    }

    fun restore(player: EntityPlayer, tile: ShadeTile) {
        if (!enabled || !player.entityData.hasKey(KEY) || tile.inventory.getStackInSlot(0) != null) return
        val saved = player.entityData.getCompoundTag(KEY)
        // Insert last so ShadeTile.insert can inherit channels from an adjoining row.
        tile.channel = saved.getString("channel")
        tile.supply = saved.getString("supply")
        tile.changed()
        val wanted = when (saved.getInteger("kind")) {
            1 -> Shades.roller
            2 -> Shades.slats
            AWNING -> Shades.awning
            else -> return
        }
        val free = player.capabilities.isCreativeMode &&
            Eln.config.getBooleanOrElse("gameplay.qol.creativeNoConsumeInsertedItems", false)
        val insert = takeInsert(player.inventory, wanted, free) ?: return
        tile.inventory.setInventorySlotContents(0, insert)
    }

    internal fun takeInsert(inv: InventoryPlayer, wanted: Item, free: Boolean): ItemStack? {
        val index = inv.mainInventory.indexOfFirst { it != null && it.stackSize > 0 && it.item === wanted }
        if (index < 0) return null
        if (free) return inv.mainInventory[index].copy().apply { stackSize = 1 }
        val insert = inv.decrStackSize(index, 1)
        inv.markDirty()
        return insert
    }
}
