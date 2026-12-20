package mods.eln.transparentnode.fence

import mods.eln.Eln
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.node.six.SixNode
import mods.eln.node.six.SixNodeDescriptor
import mods.eln.node.six.SixNodeElement
import mods.eln.node.transparent.TransparentNode
import mods.eln.sixnode.electricalcable.MoltenMetalPileDescriptor
import mods.eln.sixnode.electricalcable.UtilityCableDescriptor
import mods.eln.sixnode.electricalcable.UtilityCableElement
import mods.eln.sixnode.genericcable.GenericCableDescriptor
import mods.eln.sixnode.thermalcable.ThermalCableDescriptor
import net.minecraft.nbt.NBTTagCompound

internal fun SixNodeDescriptor?.isFloorCable() = this is GenericCableDescriptor || this is ThermalCableDescriptor

internal fun Direction.carriesCable(side: Direction, edge: LRDU) =
    edge == LRDU.Down && (side == this || side == inverse)

internal fun cableAxis(arms: List<Direction>, clicked: Direction): Direction {
    val along = arms.firstOrNull() ?: return clicked
    return if (arms.all { it == along || it == along.inverse }) along.left() else clicked
}

// The fence remains the only world node. A local floor slot supplies the normal
// cable element with its side, coordinates and id, including after heat damage.
internal class FloorCable(
    owner: TransparentNode, val axis: Direction, descriptor: SixNodeDescriptor, id: Int,
    saved: NBTTagCompound? = null
) {
    private val slot = Direction.YN
    private val mount = SixNode().apply {
        coordinate = owner.coordinate
        sideElementIdList[slot.int] = id
    }
    val element get() = requireNotNull(mount.sideElementList[slot.int])
    val damage get() = mount.sideElementIdList[slot.int]

    init {
        require(axis.isNotY && (descriptor.isFloorCable() || descriptor is MoltenMetalPileDescriptor))
        val cable = descriptor.ElementClass
            .getConstructor(SixNode::class.java, Direction::class.java, SixNodeDescriptor::class.java)
            .newInstance(mount, slot, descriptor) as SixNodeElement
        mount.sideElementList[slot.int] = cable
        if (cable is UtilityCableElement) cable.mountedOwner = owner
        if (saved != null) cable.readFromNBT(saved)
        cable.initialize()
    }

    fun save() = NBTTagCompound().also {
        it.setInteger("id", damage)
        it.setInteger("axis", axis.int)
        element.writeToNBT(it)
    }

    fun drop(owner: TransparentNode) {
        val descriptor = element.sixNodeElementDescriptor
        val stack = descriptor.newItemStack()
        if (descriptor is UtilityCableDescriptor)
            descriptor.setRemainingLengthMeters(stack, descriptor.placementLengthMeters())
        owner.dropItem(stack)
    }

    companion object {
        fun load(owner: TransparentNode, tag: NBTTagCompound): FloorCable? {
            val id = tag.getInteger("id")
            val desc = Eln.sixNodeItem.getDescriptor(id) ?: return null
            val axis = Direction.fromInt(tag.getInteger("axis")) ?: return null
            if (!axis.isNotY || (!desc.isFloorCable() && desc !is MoltenMetalPileDescriptor)) return null
            return FloorCable(owner, axis, desc, id, tag)
        }
    }
}
