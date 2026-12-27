package mods.eln.shade

import cpw.mods.fml.common.registry.GameRegistry
import mods.eln.Eln
import mods.eln.node.six.SixNode
import mods.eln.node.six.SixNodeDescriptor
import mods.eln.node.six.SixNodeEntity
import mods.eln.sixnode.ConduitCableDescriptor
import mods.eln.sixnode.currentcable.CurrentCableDescriptor
import mods.eln.sixnode.electricalcable.ElectricalCableDescriptor
import mods.eln.sixnode.groundcable.GroundCableDescriptor
import mods.eln.sixnode.plc.LedDescriptor
import mods.eln.sixnode.plc.LedKind
import mods.eln.sixnode.rs485cable.Rs485CableDescriptor
import mods.eln.sixnode.thermalcable.ThermalCableDescriptor
import net.minecraft.block.Block
import net.minecraft.init.Blocks
import net.minecraft.util.AxisAlignedBB
import net.minecraft.world.World

internal data class ShadeObstacle(val x: Int, val y: Int, val z: Int, val id: Int)

// Resolve after mod registration. Railcraft is optional and numeric IDs vary by save.
private val residualHeat: Block? by lazy { GameRegistry.findBlock("Railcraft", "residual.heat") }

private fun cable(d: SixNodeDescriptor) = when (d) {
    is ElectricalCableDescriptor, is CurrentCableDescriptor, is GroundCableDescriptor,
    is ConduitCableDescriptor, is Rs485CableDescriptor, is ThermalCableDescriptor -> true
    is LedDescriptor -> d.kind == LedKind.DATA
    else -> false
}

internal inline fun <T> cablesOnly(covered: Boolean, faces: Array<T?>, isCable: (T) -> Boolean): Boolean {
    if (covered) return false
    var found = false
    for (face in faces) {
        if (face == null) continue
        if (!isCable(face)) return false
        found = true
    }
    return found
}

internal fun World.shadeCable(x: Int, y: Int, z: Int): Boolean {
    val tile = getTileEntity(x, y, z) as? SixNodeEntity ?: return false
    if (isRemote) return cablesOnly(tile.sixNodeCacheBlock !== Blocks.air, tile.elementRenderList) {
        cable(it.sixNodeDescriptor)
    }
    val node = tile.node as? SixNode ?: return false
    return cablesOnly(node.sixNodeCacheBlock !== Blocks.air, node.sideElementList) { cable(it.sixNodeElementDescriptor) }
}

internal fun World.shadePassage(x: Int, y: Int, z: Int, block: Block, orientation: Int): Boolean {
    if (block === Blocks.air || block === Eln.lightBlock || block === residualHeat) return true
    if (block === Eln.sixNodeBlock) return shadeCable(x, y, z)
    return if (ShadeMount.fromMeta(orientation).horizontal)
        Shades.isRoof(block) && (getBlockMetadata(x, y, z) and 3) == (orientation and 3)
    else Shades.isCurtain(block)
}

// A cable or light occupies its own block, so the shade cannot install a collision block there.
internal fun World.sharedShadeBox(x: Int, y: Int, z: Int): AxisAlignedBB? {
    for (mount in ShadeMount.entries) {
        val limit = if (mount.horizontal) ROOF_REACH else height - y - 1
        for (i in 1..limit) {
            val sx = x - mount.dx * i
            val sy = y - mount.dy * i
            val sz = z - mount.dz * i
            if (!blockExists(sx, sy, sz)) break
            val block = getBlock(sx, sy, sz)
            if (block === Shades.housing) {
                val tile = getTileEntity(sx, sy, sz) as? ShadeTile ?: break
                val dir = tile.getBlockMetadata()
                if (tile.kind == 0 || ShadeMount.fromMeta(dir) != mount) break
                val distance = tile.drop - HOUSING_BOTTOM
                if (mount.horizontal) return roofBox(x, y, z, roofMeta(distance, i, dir) ?: break)
                return curtainBox(x, y, z, dir, curtainMeta(distance, i, dir) ?: break)
            }
            if (block === Eln.sixNodeBlock || block === Eln.lightBlock || block === residualHeat) continue
            if (mount.horizontal) {
                if (!Shades.isRoof(block)) break
            } else if (!Shades.isCurtain(block)) break
        }
    }
    return null
}
