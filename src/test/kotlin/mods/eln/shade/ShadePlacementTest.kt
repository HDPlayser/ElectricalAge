package mods.eln.shade

import net.minecraft.entity.player.InventoryPlayer
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import kotlin.test.*

class ShadePlacementTest {
    @Test fun takesOnlyTheSelectedInsertAndStopsWhenEmpty() {
        val inv = InventoryPlayer(null)
        val slats = Item()
        inv.mainInventory[0] = ItemStack(Item(), 3)
        inv.mainInventory[12] = ItemStack(slats, 2)
        repeat(2) {
            val part = assertNotNull(ShadePlacement.takeInsert(inv, slats, false))
            assertSame(slats, part.item)
            assertEquals(1, part.stackSize)
        }
        assertNull(inv.mainInventory[12])
        assertNull(ShadePlacement.takeInsert(inv, slats, false))
        assertEquals(3, inv.mainInventory[0].stackSize)
    }

    @Test fun freeInsertionRequiresStockAndCopiesOne() {
        val inv = InventoryPlayer(null)
        val roller = Item()
        assertNull(ShadePlacement.takeInsert(inv, roller, true))
        inv.mainInventory[8] = ItemStack(roller, 5)
        val part = assertNotNull(ShadePlacement.takeInsert(inv, roller, true))
        assertEquals(1, part.stackSize)
        assertEquals(5, inv.mainInventory[8].stackSize)
    }
}
