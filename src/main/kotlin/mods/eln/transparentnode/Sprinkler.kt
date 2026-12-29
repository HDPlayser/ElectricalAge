package mods.eln.transparentnode

import mods.eln.misc.Direction
import mods.eln.misc.Coordinate
import mods.eln.i18n.I18N.tr
import mods.eln.misc.LRDU
import mods.eln.node.NodeBase
import mods.eln.node.transparent.*
import mods.eln.sim.SignalRp
import mods.eln.sim.nbt.NbtElectricalGateInput
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.player.EntityPlayerMP
import mods.eln.misc.BasicContainer
import net.minecraft.inventory.IInventory
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.util.AxisAlignedBB
import net.minecraft.world.World
import net.minecraftforge.client.IItemRenderer
import net.minecraftforge.common.util.ForgeDirection
import net.minecraftforge.fluids.*
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.WeakHashMap

class SprinklerDescriptor(val kind: Sprayer, name: String) : TransparentNodeDescriptor(
    name, SprinklerElement::class.java, SprinklerRender::class.java,
    if (kind == Sprayer.SUPPLY) EntityMetaTag.Fluid else EntityMetaTag.Basic
) {
    init { setDefaultIcon("empty-texture") }
    // Place against the clicked face. Keep old free-standing supplies valid on world load.
    override val frontType get() = if (kind == Sprayer.SUPPLY) TransparentNode.FrontType.BlockSideInv else super.frontType
    override fun checkCanPlace(coord: Coordinate?, front: Direction): String? =
        if (kind == Sprayer.SUPPLY && front.isY) tr("Mount this device on a wall.")
        else super.checkCanPlace(coord, front)

    override fun mustHaveFloor() = kind != Sprayer.SUPPLY && kind != Sprayer.CEILING
    override fun mustHaveCeiling() = kind == Sprayer.CEILING
    override fun handleRenderType(item: ItemStack, type: IItemRenderer.ItemRenderType) = true
    override fun shouldUseRenderHelper(type: IItemRenderer.ItemRenderType, item: ItemStack, helper: IItemRenderer.ItemRendererHelper) = true
    override fun renderItem(type: IItemRenderer.ItemRenderType, item: ItemStack, vararg data: Any) =
        drawSprinkler(kind, 1f, 0.0, true)

    override fun addCollisionBoxesToList(par5AxisAlignedBB: AxisAlignedBB, list: MutableList<AxisAlignedBB?>,
                                         world: World?, x: Int, y: Int, z: Int) {
        val box = when (kind) {
            Sprayer.SUPPLY -> (world?.getTileEntity(x,y,z) as? TransparentNodeEntity)?.supplyBounds() ?: return
            Sprayer.CEILING -> AxisAlignedBB.getBoundingBox(x+.32,y+.7,z+.32,x+.68,y+1.0,z+.68)
            else -> AxisAlignedBB.getBoundingBox(x+.1,y+.0,z+.1,x+.9,y+.09,z+.9)
        }
        if (box.intersectsWith(par5AxisAlignedBB)) list.add(box)
    }
}

internal fun TransparentNodeEntity.supplyBounds(): AxisAlignedBB? {
    val facing = if (worldObj.isRemote) {
        (elementRender as? SprinklerRender)?.takeIf { it.kind == Sprayer.SUPPLY }?.front
    } else {
        ((node as? TransparentNode)?.element as? SprinklerElement)?.takeIf { it.kind == Sprayer.SUPPLY }?.front
    } ?: return null
    val normal = facing.toForge()
    val x = xCoord + .5 - normal.offsetX * .36
    val z = zCoord + .5 - normal.offsetZ * .36
    val dx = if (normal.offsetX == 0) .4 else .14
    val dz = if (normal.offsetZ == 0) .4 else .14
    return AxisAlignedBB.getBoundingBox(x-dx,yCoord+.14,z-dz,x+dx,yCoord+.94,z+dz)
}

class SprayContainer(player: EntityPlayer, inventory: IInventory, val unit: SprinklerElement?) :
    BasicContainer(player, inventory, emptyArray()) {
    override fun canInteractWith(player: EntityPlayer): Boolean {
        val device = unit ?: return true
        val at = device.coordinate()
        return device.node?.element === device && player.worldObj === at.world() &&
            player.getDistanceSq(at.x+.5, at.y+.5, at.z+.5) <= 64
    }
}

class SprinklerElement(node: TransparentNode, descriptor: TransparentNodeDescriptor) :
    TransparentNodeElement(node, descriptor), IFluidHandler {
    override val inventory = TransparentNodeElementInventory(0, 1, this)
    internal val kind = (descriptor as SprinklerDescriptor).kind
    private val supply = kind == Sprayer.SUPPLY
    private val inputs = if (supply) listOf(NbtElectricalGateInput("left"), NbtElectricalGateInput("right")) else emptyList()
    private val tank = FluidTank(1000)
    private var settings = SpraySettings()
    private var flow = 0.0
    private var seen = -1L
    private var demand = 0

    init { electricalLoadList.addAll(inputs) }
    override fun initialize() = connect()
    override fun hasGui() = true
    override fun newContainer(side: Direction, player: EntityPlayer) = SprayContainer(player, inventory, this)
    fun restorePlacement(player: EntityPlayer) {
        settings = settings.copy(channel = lastChannel[player] ?: "")
    }

    override fun networkUnserialize(stream: DataInputStream, player: EntityPlayerMP?): Byte {
        val panel = player?.openContainer as? SprayContainer ?: return 0
        if (panel.unit !== this || !panel.canInteractWith(player) || stream.readByte().toInt() != 1) return 0
        settings = SpraySettings.decode(stream.readUTF(), kind) ?: return 0
        lastChannel[player] = settings.channel
        needPublish()
        return 1
    }

    override fun networkSerialize(stream: DataOutputStream) {
        super.networkSerialize(stream)
        stream.writeUTF(settings.encode())
        stream.writeDouble(flow)
        stream.writeInt(demand)
    }

    override fun writeToNBT(nbt: NBTTagCompound) {
        super.writeToNBT(nbt)
        nbt.setString("spraySettings", settings.encode())
        nbt.setInteger("sprayWater", tank.fluidAmount)
    }

    override fun readFromNBT(nbt: NBTTagCompound) {
        super.readFromNBT(nbt)
        settings = SpraySettings.decode(nbt.getString("spraySettings"), kind) ?: SpraySettings()
        val water = nbt.getInteger("sprayWater").coerceIn(0, tank.capacity)
        tank.fluid = if (water > 0) FluidStack(FluidRegistry.WATER, water) else null
    }

    override fun getElectricalLoad(side: Direction, lrdu: LRDU) = when {
        !supply || (lrdu != LRDU.Down && side.applyLRDU(lrdu) != front.inverse) -> null
        side == front.left() -> inputs[0]
        side == front.right() -> inputs[1]
        else -> null
    }

    override fun getConnectionMask(side: Direction, lrdu: LRDU) =
        if (getElectricalLoad(side, lrdu) != null) NodeBase.maskElectricalInputGate else 0

    private fun enabled() = inputs.any { it.stateHigh() } ||
        inputs.none { input -> input.connectedComponents.any { it !is SignalRp } }

    override fun getFluidHandler() = if (supply) this else null
    override fun canFill(from: ForgeDirection, fluid: Fluid?) =
        supply && from == ForgeDirection.DOWN && fluid == FluidRegistry.WATER
    override fun fill(from: ForgeDirection, resource: FluidStack?, doFill: Boolean) =
        if (resource != null && resource.amount > 0 && canFill(from, resource.getFluid())) tank.fill(resource, doFill) else 0
    override fun canDrain(from: ForgeDirection, fluid: Fluid?) = false
    override fun drain(from: ForgeDirection, resource: FluidStack?, doDrain: Boolean): FluidStack? = null
    override fun drain(from: ForgeDirection, maxDrain: Int, doDrain: Boolean): FluidStack? = null
    override fun getTankInfo(from: ForgeDirection) = if (from == ForgeDirection.DOWN) arrayOf(tank.info) else emptyArray()

    private fun setFlow(rate: Double, requested: Int) {
        if (flow == rate && demand == requested) return
        flow = rate
        demand = requested
        needPublish()
    }

    internal fun serverTick(world: World) {
        val tick = world.totalWorldTime
        val network = networks.getOrPut(world) { Network() }
        seen = tick
        network.members.add(this)
        if (tick % 5 == 0L && network.last != tick) network.distribute(tick)
        if (!supply && flow > 0) {
            val at = coordinate()
            sprayWorld(world, at.x, at.y, at.z, settings, kind, tick, flow / demand)
        }
    }

    override fun unload() {
        networks.values.forEach { it.members.remove(this) }
        super.unload()
    }

    // One metered 5-tick batch per world. Pool supplies once so no head draws twice.
    private class Network {
        val members = linkedSetOf<SprinklerElement>()
        var last = -1L
        fun distribute(tick: Long) {
            last = tick
            members.removeAll { it.seen < tick - 1 || it.node?.element !== it }
            for ((channel, group) in members.groupBy { it.settings.channel }) {
                val (sources, heads) = group.partition { it.supply }
                val requested = heads.sumOf { it.settings.demand(it.kind) }
                var remaining = requested * 5
                for (source in sources) {
                    val amount = if (channel.isNotEmpty() && source.enabled())
                        minOf(source.tank.fluidAmount, remaining) else 0
                    if (amount > 0) source.tank.drain(amount, true)
                    remaining -= amount
                    source.setFlow(amount / 5.0, requested)
                }
                val fraction = flowFraction(requested, requested * 5 - remaining)
                for (head in heads) {
                    val rate = head.settings.demand(head.kind)
                    head.setFlow(rate * fraction, rate)
                }
            }
        }
    }

    companion object {
        private val networks = WeakHashMap<World, Network>()
        private val lastChannel = WeakHashMap<EntityPlayer, String>()
    }
}
