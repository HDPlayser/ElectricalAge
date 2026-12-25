package mods.eln.transparentnode

import mods.eln.Eln
import mods.eln.ghost.GhostGroup
import mods.eln.i18n.I18N.tr
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.misc.Utils
import mods.eln.node.NodeBase
import mods.eln.node.transparent.*
import mods.eln.sim.IProcess
import mods.eln.sim.mna.component.Resistor
import mods.eln.sim.nbt.NbtElectricalLoad
import mods.eln.sim.process.destruct.VoltageStateWatchDog
import mods.eln.sim.process.destruct.WorldExplosion
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import net.minecraftforge.client.IItemRenderer
import net.minecraftforge.common.util.ForgeDirection
import net.minecraftforge.fluids.*

class SubmersiblePumpDescriptor(name: String) :
    TransparentNodeDescriptor(name, SubmersiblePump::class.java, SubmersiblePumpRender::class.java, EntityMetaTag.Fluid) {
    init {
        setDefaultIcon("empty-texture") // The item uses the full 3D model.
        ghostGroup = GhostGroup().apply {
            for (z in -1..1) for (y in 0..1) {
                if (y != 0 || z != 0) addElement(0, y, z)
            }
        }
    }

    override fun mustHaveFloor() = false
    override fun handleRenderType(item: ItemStack, type: IItemRenderer.ItemRenderType) = true
    override fun shouldUseRenderHelper(type: IItemRenderer.ItemRenderType, item: ItemStack, helper: IItemRenderer.ItemRendererHelper) = true
    override fun renderItem(type: IItemRenderer.ItemRenderType, item: ItemStack, vararg data: Any) =
        drawPump(item = true)

    override fun addInformation(itemStack: ItemStack?, entityPlayer: EntityPlayer?, list: MutableList<String>, par4: Boolean) {
        list.add(tr("Place the center over water."))
        list.add(tr("Front: 200 V input. Rear: water outlet."))
        list.add(tr("0-500 mB/t, up to 2000 W"))
    }
}

internal const val MAX_FLOW = 500
// Keep full flow within the 2 kW medium-voltage cable rating.
internal const val WATTS_PER_FLOW = 2000 / MAX_FLOW

internal class PumpMeter {
    private var fraction = 0.0

    fun produce(rate: Int, watts: Double, seconds: Double, space: Int): Int {
        val volume = minOf(rate.toDouble(), watts / WATTS_PER_FLOW) * seconds * 20
        if (!volume.isFinite() || volume <= 0 || space <= 0) return 0
        val available = minOf(space.toDouble(), volume + fraction)
        fraction = available % 1
        return available.toInt()
    }
}

class SubmersiblePump(node: TransparentNode, descriptor: TransparentNodeDescriptor) :
    TransparentNodeElement(node, descriptor), IFluidHandler {
    override val inventory = TransparentNodeElementInventory(0, 1, this)
    private val input = NbtElectricalLoad("input")
    private val motor = Resistor(input, null)
    private val tank = FluidTank(MAX_FLOW)
    private val meter = PumpMeter()
    private var target = 20
    private var demand = 0
    private var wet = false
    private var produced = 0
    private var watts = 0
    private val outlet get() = front.inverse.toForge()

    init {
        electricalLoadList.add(input)
        electricalComponentList.add(motor)
        slowProcessList.add(IProcess { tick(it) })
        slowProcessList.add(VoltageStateWatchDog(input).apply {
            setNominalVoltage(Eln.MVU)
            setDestroys(WorldExplosion(this@SubmersiblePump).machineExplosion())
        })
    }

    override fun initialize() {
        Eln.instance.meduimVoltageCableDescriptor.applyTo(input)
        motor.highImpedance()
        connect()
    }

    fun adjust(delta: Int) {
        target = (target + delta).coerceIn(0, MAX_FLOW)
    }

    fun readings() = intArrayOf(target, watts, produced, tank.fluidAmount, if (wet) 1 else 0)

    private fun tick(dt: Double) {
        val at = coordinate()
        wet = world().getBlock(at.x, at.y - 1, at.z).material == net.minecraft.block.material.Material.water
        val power = if (demand > 0) motor.power else 0.0
        watts = power.toInt().coerceIn(0, 32767)
        produced = if (wet) meter.produce(minOf(target, demand), power, dt, tank.capacity - tank.fluidAmount) else 0
        if (produced > 0) tank.fill(FluidStack(FluidRegistry.WATER, produced), true)

        val offer = tank.drain(target, false)
        if (offer != null && offer.amount > 0) {
            val receiver = at.moved(front.inverse).tileEntity as? IFluidHandler
            val accepted = receiver?.fill(outlet.opposite, offer, true) ?: 0
            if (accepted > 0) tank.drain(accepted, true)
        }
        demand = if (wet) minOf(target, tank.capacity - tank.fluidAmount) else 0
        if (demand == 0) motor.highImpedance()
        else {
            val voltage = maxOf(Eln.MVU, kotlin.math.abs(input.voltage))
            motor.setResistance(voltage * voltage / (demand * WATTS_PER_FLOW))
        }
    }

    override fun getElectricalLoad(side: Direction, lrdu: LRDU) = if (side == front && lrdu == LRDU.Down) input else null
    override fun getConnectionMask(side: Direction, lrdu: LRDU) = if (side == front && lrdu == LRDU.Down) NodeBase.maskElectricalPower else 0
    override fun multiMeterString(side: Direction) = Utils.plotUIP(input.voltage, input.current)
    override fun hasGui() = true
    override fun newContainer(side: Direction, player: EntityPlayer) = PumpContainer(player, inventory, this)
    override fun getFluidHandler() = this
    override fun canFill(from: ForgeDirection, fluid: Fluid?) = false
    override fun fill(from: ForgeDirection, resource: FluidStack?, doFill: Boolean) = 0
    override fun canDrain(from: ForgeDirection, fluid: Fluid?) =
        from == outlet && (fluid == null || fluid == FluidRegistry.WATER)
    override fun drain(from: ForgeDirection, resource: FluidStack?, doDrain: Boolean) =
        if (resource != null && resource.isFluidEqual(tank.fluid)) drain(from, resource.amount, doDrain) else null
    override fun drain(from: ForgeDirection, maxDrain: Int, doDrain: Boolean): FluidStack? =
        if (from == outlet && maxDrain > 0) tank.drain(maxDrain, doDrain) else null
    override fun getTankInfo(from: ForgeDirection) = if (from == outlet) arrayOf(tank.info) else emptyArray()

    override fun writeToNBT(nbt: NBTTagCompound) {
        super.writeToNBT(nbt)
        nbt.setInteger("pumpRate", target)
        nbt.setInteger("pumpWater", tank.fluidAmount)
    }

    override fun readFromNBT(nbt: NBTTagCompound) {
        super.readFromNBT(nbt)
        target = nbt.getInteger("pumpRate").coerceIn(0, MAX_FLOW)
        val amount = nbt.getInteger("pumpWater").coerceIn(0, tank.capacity)
        tank.fluid = if (amount > 0) FluidStack(FluidRegistry.WATER, amount) else null
    }
}

class SubmersiblePumpRender(tile: TransparentNodeEntity, descriptor: TransparentNodeDescriptor) :
    TransparentNodeElementRender(tile, descriptor) {
    override val inventory = TransparentNodeElementInventory(0, 1, this)
    override fun newGuiDraw(side: Direction, player: EntityPlayer) =
        PumpGui(PumpContainer(player, inventory, null), transparentNodeDescriptor.newItemStack().displayName)

    override fun draw() {
        front!!.glRotateXnRef()
        drawPump(item = false)
    }
}
