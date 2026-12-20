@file:Suppress("NAME_SHADOWING")
package mods.eln.node.six

import mods.eln.Eln
import mods.eln.generic.GenericItemBlockUsingDamage
import mods.eln.misc.Coordinate
import mods.eln.misc.Direction
import mods.eln.sixnode.plc.LedDescriptor
import mods.eln.sixnode.plc.LedElement
import mods.eln.sixnode.plc.LedKind
import mods.eln.misc.Direction.Companion.fromIntMinecraftSide
import mods.eln.misc.Utils.addChatMessage
import mods.eln.sixnode.electricalcable.UtilityCableDescriptor
import mods.eln.transparentnode.fence.FenceElement
import mods.eln.transparentnode.fence.isFloorCable
import mods.eln.transparentnode.fence.fenceView
import mods.eln.node.transparent.TransparentNodeEntity
import mods.eln.node.transparent.TransparentNode
import net.minecraft.block.Block
import net.minecraft.client.Minecraft
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.player.EntityPlayerMP
import net.minecraft.init.Blocks
import net.minecraft.item.ItemStack
import net.minecraft.world.World
import net.minecraftforge.client.IItemRenderer
import net.minecraftforge.client.IItemRenderer.ItemRenderType
import net.minecraftforge.client.IItemRenderer.ItemRendererHelper
import org.lwjgl.opengl.GL11

class SixNodeItem(b: Block?) : GenericItemBlockUsingDamage<SixNodeDescriptor?>(b), IItemRenderer {
    private fun shouldConsumeUtilityCableLength(player: EntityPlayer): Boolean {
        val creativeFreeLength = Eln.config.getBooleanOrElse("gameplay.cables.creativeFreeLength", true)
        return !(creativeFreeLength && player is EntityPlayerMP && mods.eln.misc.Utils.isCreative(player))
    }

    override fun getMetadata(damageValue: Int): Int {
        return damageValue
    }

    /**
     * Callback for item usage. If the item does something special on right clicking, he will have one of those. Return True if something happen and false if it don't. This is for ITEMS, not BLOCKS
     */
    override fun onItemUse(stack: ItemStack, player: EntityPlayer, world: World, x: Int, y: Int, z: Int, side: Int, hitX: Float, hitY: Float, hitZ: Float): Boolean {
        var x = x
        var y = y
        var z = z
        var side = side
        val block = world.getBlock(x, y, z)
        if (block === Blocks.snow_layer && world.getBlockMetadata(x, y, z) and 0x7 < 1) {
            side = 1
        } else if (block !== Blocks.vine && block !== Blocks.tallgrass && block !== Blocks.deadbush && !block.isReplaceable(world, x, y, z)) {
            if (side == 0) y--
            if (side == 1) y++
            if (side == 2) z--
            if (side == 3) z++
            if (side == 4) x--
            if (side == 5) x++
        }
        if (stack.stackSize == 0) return false
        val descriptor = getDescriptor(stack)
        if (descriptor is UtilityCableDescriptor && !descriptor.hasLengthForPlacement(stack)) {
            addChatMessage(player, "Not enough wire length remaining to place another segment")
            return false
        }
        if (!player.canPlayerEdit(x, y, z, side, stack)) return false
        if (y == 255 && field_150939_a.material.isSolid) return false
        val i1 = getMetadata(stack.itemDamage)
        val metadata = field_150939_a.onBlockPlaced(world, x, y, z, side, hitX, hitY, hitZ, i1)
        if (placeBlockAt(stack, player, world, x, y, z, side, hitX, hitY, hitZ, metadata)) {
            world.playSoundEffect((x + 0.5f).toDouble(), (y + 0.5f).toDouble(), (z + 0.5f).toDouble(), field_150939_a.stepSound.func_150496_b(), (field_150939_a.stepSound.getVolume() + 1.0f) / 2.0f, field_150939_a.stepSound.pitch * 0.8f)
            consumePlacement(stack, player, descriptor)
        }
        return true
    }

    internal fun consumePlacement(stack: ItemStack, player: EntityPlayer, descriptor: SixNodeDescriptor?) {
        if (descriptor is UtilityCableDescriptor) {
            if (!shouldConsumeUtilityCableLength(player)) return
            descriptor.consumeLengthForPlacement(stack)
            if (!descriptor.hasLengthForPlacement(stack)) stack.stackSize--
        } else if (!player.capabilities.isCreativeMode) stack.stackSize--
    }

    /**
     * Returns true if the given ItemBlock can be placed on the given side of the given block position.
     */
    // func_150936_a <= canPlaceItemBlockOnSide
    override fun func_150936_a(par1World: World, x: Int, y: Int, z: Int, par5: Int, par6EntityPlayer: EntityPlayer, par7ItemStack: ItemStack): Boolean {
        if (!isStackValidToPlace(par7ItemStack)) return false
        val vect = intArrayOf(x, y, z)
        fromIntMinecraftSide(par5)!!.applyTo(vect, 1)
        val descriptor = getDescriptor(par7ItemStack)
        if (par5 == 1 && descriptor.isFloorCable()) {
            val tile = par1World.getTileEntity(x, y + 1, z) as? TransparentNodeEntity
            if (tile != null && tile.fenceView()?.door == false) return true
        }
        if (!descriptor!!.canBePlacedOnSide(par6EntityPlayer, Coordinate(x, y, z, par1World), fromIntMinecraftSide(par5)!!.inverse)) {
            return false
        }
        if (par1World.getBlock(vect[0], vect[1], vect[2]) === Eln.sixNodeBlock) return true
        return super.func_150936_a(par1World, x, y, z, par5, par6EntityPlayer, par7ItemStack)
    }

    fun isStackValidToPlace(stack: ItemStack?): Boolean {
        val descriptor = getDescriptor(stack)
        return descriptor != null
    }

    override fun placeBlockAt(stack: ItemStack, player: EntityPlayer, world: World, x: Int, y: Int, z: Int, side: Int, hitX: Float, hitY: Float, hitZ: Float, metadata: Int): Boolean {
        if (world.isRemote) return false
        if (!isStackValidToPlace(stack)) return false
        val clicked = fromIntMinecraftSide(side)!!.inverse
        val descriptor = getDescriptor(stack) ?: return false
        val led = descriptor as? LedDescriptor
        // All suspended fixtures occupy the upper node slot, with the lens facing down.
        val mountController = if (led?.kind == LedKind.CONTROLLER && clicked.isNotY) {
            val pos = intArrayOf(x, y, z)
            clicked.applyTo(pos, 1)
            val neighbor = world.getTileEntity(pos[0], pos[1], pos[2]) as? SixNodeEntity
            val end = (neighbor?.node as? SixNode)?.getElement(Direction.YP) as? LedElement
            end?.kind == LedKind.STRIP && end.tubeMounted
        } else false
        val suspended = led?.tube == true || mountController
        val direction = if (suspended) Direction.YP else clicked
        val tubeFront = if (suspended) direction.getLRDUGoingTo(clicked) else null
        val blockOld = world.getBlock(x, y, z)
        if (blockOld === Eln.transparentNodeBlock && clicked == Direction.YN && descriptor.isFloorCable()) {
            val tile = world.getTileEntity(x, y, z) as? TransparentNodeEntity ?: return false
            val fence = (tile.node as? TransparentNode)?.element as? FenceElement ?: return false
            return fence.installCable(player, stack, clicked)
        }
        val block = Block.getBlockFromItem(this) as SixNodeBlock
        if (blockOld === Blocks.air || blockOld.isReplaceable(world, x, y, z)) {
            val coord = Coordinate(x, y, z, world)
            val front = tubeFront ?: descriptor.getFrontFromPlace(direction, player)
            val error = descriptor.checkCanPlace(coord, direction, front)
            if (error != null) {
                addChatMessage(player, error)
                return false
            }
            if (suspended || block.getIfOtherBlockIsSolid(world, x, y, z, direction)) {
                val ghostgroup = descriptor.getGhostGroup(direction, front)
                if (ghostgroup != null && !ghostgroup.plot(coord, coord, descriptor.ghostGroupUuid)) return false
                val sixNode = SixNode()
                sixNode.onBlockPlacedBy(Coordinate(x, y, z, world), direction, player, stack)
                if (!sixNode.createSubBlock(stack, direction, player, tubeFront)) return false
                world.setBlock(x, y, z, block, metadata, 0x03)
                block.onBlockPlacedBy(world, x, y, z, direction, player, metadata)
                return true
            }
        } else if (blockOld === block) {
            // A second fixture cannot share the same ghost observer coordinate.
            if (getDescriptor(stack)?.ghostGroup?.rotateWithFront == true) return false
            val sixNode = (world.getTileEntity(x, y, z) as SixNodeEntity).node as SixNode?
            if (sixNode == null) {
                world.setBlockToAir(x, y, z)
                return false
            }
            if (suspended || (sixNode.getElement(Direction.YP) as? LedElement)?.tubeMounted == true) return false
            if (!sixNode.getSideEnable(direction) && block.getIfOtherBlockIsSolid(world, x, y, z, direction)) {
                sixNode.createSubBlock(stack, direction, player)
                block.onBlockPlacedBy(world, x, y, z, fromIntMinecraftSide(side)!!.inverse, player, metadata)
                return true
            }
        } else {
            val sixNode = (world.getTileEntity(x, y, z) as SixNodeEntity).node as SixNode?
            if (sixNode == null) {
                world.setBlockToAir(x, y, z)
                return false
            }
        }
        return false
    }

    override fun handleRenderType(item: ItemStack, type: ItemRenderType): Boolean {
        val descriptor = getDescriptor(item) ?: return false
        return descriptor.handleRenderType(item, type)
    }

    override fun shouldUseRenderHelper(type: ItemRenderType, item: ItemStack, helper: ItemRendererHelper): Boolean {
        if (!isStackValidToPlace(item)) return false
        val descriptor = getDescriptor(item) ?: return false
        return descriptor.shouldUseRenderHelper(type, item, helper)
    }

    fun shouldUseRenderHelperEln(type: ItemRenderType?, item: ItemStack?, helper: ItemRendererHelper?): Boolean {
        if (!isStackValidToPlace(item)) return false
        val descriptor = getDescriptor(item) ?: return false
        return descriptor.shouldUseRenderHelperEln(type, item, helper)
    }

    override fun renderItem(type: ItemRenderType, item: ItemStack, vararg data: Any) {
        if (!isStackValidToPlace(item)) return
        Minecraft.getMinecraft().mcProfiler.startSection("SixNodeItem")
        if (shouldUseRenderHelperEln(type, item, null)) {
            when (type) {
                ItemRenderType.ENTITY -> GL11.glRotatef(90f, 0f, 0f, 1f)
                ItemRenderType.EQUIPPED_FIRST_PERSON -> {
                    GL11.glRotatef(160f, 0f, 1f, 0f)
                    GL11.glTranslatef(-0.70f, 1f, -0.7f)
                    GL11.glScalef(1.8f, 1.8f, 1.8f)
                    GL11.glRotatef(-90f, 1f, 0f, 0f)
                }
                ItemRenderType.EQUIPPED -> {
                    GL11.glRotatef(180f, 0f, 1f, 0f)
                    GL11.glTranslatef(-0.70f, 1f, -0.7f)
                    GL11.glScalef(1.5f, 1.5f, 1.5f)
                }
                ItemRenderType.FIRST_PERSON_MAP -> {
                }
                ItemRenderType.INVENTORY -> {
                    GL11.glRotatef(-90f, 0f, 1f, 0f)
                    GL11.glRotatef(-90f, 1f, 0f, 0f)
                }
                else -> {
                }
            }
        }
        val descriptor = getDescriptor(item)
        if (descriptor != null) {
            descriptor.renderItem(type, item, *data)
        }
        Minecraft.getMinecraft().mcProfiler.endSection()
    }

    init {
        setHasSubtypes(true)
        unlocalizedName = "SixNodeItem"
    }
}
