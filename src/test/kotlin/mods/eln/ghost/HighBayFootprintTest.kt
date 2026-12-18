package mods.eln.ghost

import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import net.minecraft.block.Block
import net.minecraft.block.material.Material
import kotlin.test.Test
import kotlin.test.assertEquals

class HighBayFootprintTest {
    @Test
    fun ceilingExtensionFollowsEachQuarterTurn() {
        val block = object : Block(Material.iron) {}
        val group = GhostGroup().apply {
            rotateWithFront = true
            addElement(0, 1, 0, block, 0)
        }
        for ((front, offset) in mapOf(
            LRDU.Left to (1 to 0), LRDU.Up to (0 to 1),
            LRDU.Right to (-1 to 0), LRDU.Down to (0 to -1)
        )) {
            val extension = group.newRotate(Direction.YP, front).elementList.single()
            assertEquals(GhostGroupElement(offset.first, 0, offset.second, block, 0), extension)
        }
    }
}
