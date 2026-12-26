package mods.eln.transparentnode.fence

import mods.eln.Eln
import mods.eln.i18n.I18N.tr
import mods.eln.misc.Direction
import mods.eln.misc.Utils
import mods.eln.node.transparent.*
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.ChatComponentText
import net.minecraft.world.World
import net.minecraftforge.client.IItemRenderer
import java.io.DataInputStream
import java.io.DataOutputStream

class WalkDescriptor(name: String, val kind: WalkKind) :
    TransparentNodeDescriptor(name, WalkElement::class.java, WalkRender::class.java) {
    init { setDefaultIcon("empty-texture") }

    override fun mustHaveFloor() = false
    override fun handleRenderType(item: ItemStack, type: IItemRenderer.ItemRenderType) = true
    override fun shouldUseRenderHelper(type: IItemRenderer.ItemRenderType, item: ItemStack, helper: IItemRenderer.ItemRendererHelper) = true
    override fun renderItem(type: IItemRenderer.ItemRenderType, item: ItemStack, vararg data: Any) =
        drawWalk(WalkView(kind), null)

    override fun addInformation(itemStack: ItemStack?, entityPlayer: EntityPlayer?, list: MutableList<String>, par4: Boolean) {
        super.addInformation(itemStack, entityPlayer, list, par4)
        if (kind == WalkKind.SUPPORT) list.add(tr("Place below a walkway or hang it from the ceiling."))
        else list.add(tr("Use a wrench on an edge to cycle its railing between automatic, on and off."))
    }

    override fun addCollisionBoxesToList(par5AxisAlignedBB: AxisAlignedBB, list: MutableList<AxisAlignedBB?>,
        world: World?, x: Int, y: Int, z: Int) {
        val tile = world?.walkTile(x,y,z) ?: return
        walkBoxes(tile, tile.walkView() ?: return) {
            if (it.intersectsWith(par5AxisAlignedBB)) list.add(it)
        }
    }
}

class WalkElement(node: TransparentNode, desc: TransparentNodeDescriptor) : TransparentNodeElement(node, desc) {
    internal val view = WalkView((desc as WalkDescriptor).kind)

    override fun initialize() {
        view.up = front.inverse
        connect()
    }

    override fun readItemStackNBT(nbt: NBTTagCompound?) {
        view.up = front.inverse
        if (view.kind == WalkKind.SUPPORT) return
        val pos = coordinate()
        // The node is initialized before its tile is placed in the world.
        for (edge in horizontal) {
            val neighbor = world().joinedAt(pos.x, pos.y, pos.z, view, edge)?.walkView() ?: continue
            view.set(edge, neighbor.mode(edge.inverse))
        }
    }

    private fun update(edge: Direction, mode: RailMode) {
        view.set(edge, mode)
        needPublish()
        val pos = coordinate()
        world().getTileEntity(pos.x, pos.y, pos.z)?.markDirty()
    }

    override fun onBlockActivated(player: EntityPlayer, side: Direction, vx: Float, vy: Float, vz: Float): Boolean {
        val stack = player.currentEquippedItem ?: return false
        if (view.kind == WalkKind.SUPPORT || !Utils.areSame(stack, Eln.wrenchItemStack)) return false
        val pos = coordinate()
        if (!player.canPlayerEdit(pos.x, pos.y, pos.z, side.toSideValue(), stack)) return false
        val tile = world().walkTile(pos.x, pos.y, pos.z) ?: return false
        val edge = selectedEdge(vx, vz)
        val neighbor = tile.joined(view, edge)
        val peer = (neighbor?.node as? TransparentNode)?.element as? WalkElement
        if (neighbor != null && !player.canPlayerEdit(neighbor.xCoord, neighbor.yCoord, neighbor.zCoord,
                edge.inverse.toSideValue(), stack)) return false
        val current = view.mode(edge)
        val mode = (if (current == RailMode.AUTO && peer != null) peer.view.mode(edge.inverse) else current).next()
        update(edge, mode)
        peer?.update(edge.inverse, mode)
        player.addChatMessage(ChatComponentText(when (mode) {
            RailMode.AUTO -> tr("Railing: automatic")
            RailMode.ON -> tr("Railing: on")
            RailMode.OFF -> tr("Railing: off")
        }))
        return true
    }

    override fun writeToNBT(nbt: NBTTagCompound) {
        super.writeToNBT(nbt)
        nbt.setInteger("walkRails", view.modes)
    }

    override fun readFromNBT(nbt: NBTTagCompound) {
        super.readFromNBT(nbt)
        view.up = front.inverse
        view.modes = nbt.getInteger("walkRails")
    }

    override fun networkSerialize(stream: DataOutputStream) {
        super.networkSerialize(stream)
        stream.writeShort(view.modes)
    }
}

class WalkRender(tile: TransparentNodeEntity, desc: TransparentNodeDescriptor) :
    TransparentNodeElementRender(tile, desc) {
    internal val view = WalkView((desc as WalkDescriptor).kind)
    override fun cameraDrawOptimisation() = false
    override fun unoptimizedRenderBoundingBox() = with(tileEntity) {
        AxisAlignedBB.getBoundingBox(xCoord.toDouble(), yCoord.toDouble(), zCoord.toDouble(),
            xCoord+1.0, yCoord+2.25, zCoord+1.0)
    }
    override fun draw() {
        if (!mods.eln.client.SectionModels.draw(tileEntity, transparentNodeDescriptor)) drawWalk(view, tileEntity)
    }
    override fun networkUnserialize(stream: DataInputStream) {
        super.networkUnserialize(stream)
        view.up = front!!.inverse
        view.modes = stream.readUnsignedShort()
        mods.eln.client.SectionModels.changed(tileEntity)
    }
}
