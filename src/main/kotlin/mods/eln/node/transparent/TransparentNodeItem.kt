@file:Suppress("NAME_SHADOWING")
package mods.eln.node.transparent

import mods.eln.Eln
import mods.eln.gridnode.electricalpole.ElectricalPoleDescriptor
import mods.eln.generic.GenericItemBlockUsingDamage
import mods.eln.misc.Coordinate
import mods.eln.misc.Direction.Companion.fromIntMinecraftSide
import mods.eln.misc.Utils.addChatMessage
import mods.eln.misc.Utils.nullCheck
import mods.eln.node.NodeBlock
import mods.eln.misc.Utils.entityLivingHorizontalViewDirection
import mods.eln.transparentnode.fence.WalkDescriptor
import mods.eln.transparentnode.fence.extension
import mods.eln.transparentnode.fence.walkTile
import mods.eln.transparentnode.fence.walkView
import net.minecraft.block.Block
import net.minecraft.client.Minecraft
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemStack
import net.minecraft.world.World
import net.minecraftforge.client.IItemRenderer
import net.minecraftforge.client.IItemRenderer.ItemRenderType
import net.minecraftforge.client.IItemRenderer.ItemRendererHelper
import org.lwjgl.opengl.GL11

class TransparentNodeItem(b: Block?) : GenericItemBlockUsingDamage<TransparentNodeDescriptor?>(b), IItemRenderer {
    // The client preflight has no hit coordinates. The actual target is checked in onItemUse.
    override fun func_150936_a(world: World, x: Int, y: Int, z: Int, side: Int, player: EntityPlayer, stack: ItemStack): Boolean {
        if (getDescriptor(stack) is WalkDescriptor && world.walkTile(x, y, z)?.walkView() != null) return true
        return super.func_150936_a(world, x, y, z, side, player, stack)
    }

    override fun onItemUse(stack: ItemStack, player: EntityPlayer, world: World, x: Int, y: Int, z: Int,
                           side: Int, hitX: Float, hitY: Float, hitZ: Float): Boolean {
        val desc = getDescriptor(stack) as? WalkDescriptor
        val source = if (desc != null) world.walkTile(x, y, z)?.walkView() else null
        if (source == null || desc == null)
            return super.onItemUse(stack, player, world, x, y, z, side, hitX, hitY, hitZ)
        val face = fromIntMinecraftSide(side) ?: return false
        val target = source.extension(desc.kind, entityLivingHorizontalViewDirection(player), face, hitX, hitZ)
        val offset = target.side.toForge()
        val clicked = target.side.toSideValue()
        if (target.dy == offset.offsetY)
            return super.onItemUse(stack, player, world, x, y, z, clicked, hitX, hitY, hitZ)
        val tx = x + offset.offsetX
        val ty = y + target.dy
        val tz = z + offset.offsetZ
        val block = Block.getBlockFromItem(this)
        if (stack.stackSize <= 0 || !world.blockExists(tx, ty, tz) || ty !in 0 until world.height ||
            !player.canPlayerEdit(tx, ty, tz, clicked, stack) ||
            !world.canPlaceEntityOnSide(block, tx, ty, tz, false, clicked, player, stack)) return false
        if (world.isRemote) return true
        val meta = block.onBlockPlaced(world, tx, ty, tz, clicked, hitX, hitY, hitZ, getMetadata(stack.itemDamage))
        if (!placeBlockAt(stack, player, world, tx, ty, tz, clicked, hitX, hitY, hitZ, meta)) return false
        val sound = block.stepSound
        world.playSoundEffect(tx + .5, ty + .5, tz + .5, sound.func_150496_b(), (sound.getVolume() + 1f) / 2f, sound.pitch * .8f)
        stack.stackSize--
        return true
    }

    override fun placeBlockAt(stack: ItemStack, player: EntityPlayer, world: World, x: Int, y: Int, z: Int, side: Int, hitX: Float, hitY: Float, hitZ: Float, metadata: Int): Boolean {
        var x = x
        var y = y
        var z = z
        if (world.isRemote) return false
        val descriptor = getDescriptor(stack)
        if (descriptor is ElectricalPoleDescriptor && descriptor.isShunt &&
            !Eln.config.getBooleanOrElse("world.poles.directPlacementEnabled", true)) return false
        val direction = fromIntMinecraftSide(side)!!.inverse
        val front = descriptor!!.getFrontFromPlace(direction, player)
        val v = intArrayOf(descriptor.spawnDeltaX, descriptor.spawnDeltaY, descriptor.spawnDeltaZ)
        front!!.rotateFromXN(v)
        x += v[0]
        y += v[1]
        z += v[2]
        val coord = Coordinate(x, y, z, world)
        var error: String?
        if (descriptor.checkCanPlace(coord, front).also { error = it } != null) {
            addChatMessage(player, error)
            return false
        }
        val ghostgroup = descriptor.getGhostGroupFront(front)
        ghostgroup?.plot(coord, coord, descriptor.ghostGroupUuid)
        val node = TransparentNode()
        node.onBlockPlacedBy(coord, front, player, stack)
        world.setBlock(x, y, z, Block.getBlockFromItem(this), node.blockMetadata, 0x03) //caca1.5.1
        (Block.getBlockFromItem(this) as NodeBlock).onBlockPlacedBy(world, x, y, z, direction, player, metadata)
        node.checkCanStay(true)
        return true
    }

    override fun handleRenderType(item: ItemStack, type: ItemRenderType): Boolean {
        val d = getDescriptor(item)
        return if (nullCheck(d)) false else d!!.handleRenderType(item, type)
    }

    override fun shouldUseRenderHelper(type: ItemRenderType, item: ItemStack,
                                       helper: ItemRendererHelper): Boolean {
        val descriptor = getDescriptor(item) ?: return false
        return descriptor.shouldUseRenderHelper(type, item, helper)
    }

    fun shouldUseRenderHelperEln(type: ItemRenderType?, item: ItemStack?, helper: ItemRendererHelper?): Boolean {
        val descriptor = getDescriptor(item) ?: return false
        return descriptor.shouldUseRenderHelperEln(type, item, helper)
    }

    override fun renderItem(type: ItemRenderType, item: ItemStack, vararg data: Any) {
        Minecraft.getMinecraft().mcProfiler.startSection("TransparentNodeItem")
        if (shouldUseRenderHelperEln(type, item, null)) {
            when (type) {
                ItemRenderType.ENTITY -> GL11.glTranslatef(0.00f, 0.3f, 0.0f)
                ItemRenderType.EQUIPPED_FIRST_PERSON -> GL11.glTranslatef(0.50f, 1f, 0.5f)
                ItemRenderType.EQUIPPED -> GL11.glTranslatef(0.50f, 1f, 0.5f)
                ItemRenderType.FIRST_PERSON_MAP -> {
                }
                ItemRenderType.INVENTORY -> GL11.glRotatef(90f, 0f, 1f, 0f)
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
        unlocalizedName = "TransparentNodeItem"
    }
}
