package mods.eln.transparentnode

import mods.eln.Eln
import mods.eln.config.LiveBalance
import mods.eln.fluid.ThermalRegistry
import mods.eln.generic.GenericItemUsingDamageDescriptor
import mods.eln.item.HeatingCorpElement
import mods.eln.ghost.GhostBlock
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
import mods.eln.sim.nbt.NbtThermalLoad
import mods.eln.sim.process.destruct.VoltageStateWatchDog
import mods.eln.sim.process.destruct.WorldExplosion
import mods.eln.sound.SoundCommand
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.tileentity.TileEntity
import net.minecraftforge.client.IItemRenderer
import net.minecraftforge.common.util.ForgeDirection
import net.minecraftforge.fluids.*

fun ensureSteamFluid() {
    if (ThermalRegistry.resolveFluid("steam") == null) {
        FluidRegistry.registerFluid(Fluid("steam").setGaseous(true).setTemperature(373).setDensity(-1))
    }
}

class SteamBoilerDescriptor(name: String) :
    TransparentNodeDescriptor(name, SteamBoiler::class.java, SteamBoilerRender::class.java, EntityMetaTag.Fluid) {
    init {
        setDefaultIcon("empty-texture") // The item uses the full 3D model.
        ghostGroup = GhostGroup().apply { addElement(0, 1, 0, Eln.ghostBlock, GhostBlock.tSteamOutlet) }
    }

    override fun mustHaveFloor() = false
    override fun handleRenderType(item: ItemStack, type: IItemRenderer.ItemRenderType) = true
    override fun shouldUseRenderHelper(type: IItemRenderer.ItemRenderType, item: ItemStack, helper: IItemRenderer.ItemRendererHelper) = true
    override fun renderItem(type: IItemRenderer.ItemRenderType, item: ItemStack, vararg data: Any) =
        drawBoiler(item = true)

    override fun addInformation(itemStack: ItemStack?, entityPlayer: EntityPlayer?, list: MutableList<String>, par4: Boolean) {
        super.addInformation(itemStack, entityPlayer, list, par4)
        list.add(tr("Insert a heating element for electrical operation."))
        list.add(tr("Power at the front, water at the lower rear, steam on top."))
        list.add(tr("Copper thermal cables on either side can supplement or replace electricity."))
    }
}

// One mB of feedwater represents one gram. ELN steam carries 2.257 J/mB.
internal const val STEAM_BATCH = 1000
internal const val BOILING_ENERGY = 2257.0 + 4.18 * (100.0 - 20.0)

internal fun batches(availableJoules: Double, water: Int, room: Int, batchEnergy: Double = BOILING_ENERGY) =
    minOf((availableJoules / batchEnergy).toInt().coerceAtLeast(0), water, room / STEAM_BATCH)

private const val HEATER_EFFICIENCY = 0.98

internal fun elementPower(volts: Double, resistance: Double, elementLimit: Double): Double =
    if (resistance > 0.0) minOf(volts * volts / resistance, elementLimit) else 0.0

internal fun maximumSteamRate(watts: Double, batchEnergy: Double = BOILING_ENERGY) =
    (watts * HEATER_EFFICIENCY * STEAM_BATCH / batchEnergy).toInt()

internal fun steamBatchEnergy(factor: Double) = BOILING_ENERGY / factor

internal fun heaterDemand(rating: Double, thermalWatts: Double, water: Int, room: Int): Double {
    if (water <= 0 || room < STEAM_BATCH) return 0.0
    return (rating - thermalWatts / HEATER_EFFICIENCY).coerceIn(0.0, rating)
}

class SteamBoiler(node: TransparentNode, descriptor: TransparentNodeDescriptor) :
    TransparentNodeElement(node, descriptor), IFluidHandler {
    private var installed: HeatingCorpElement? = null
    private val input = NbtElectricalLoad("input")
    private val heater = Resistor(input, null)
    private val vessel = NbtThermalLoad("vessel")
    private val water = FluidTank(8000)
    val steam = FluidTank(16000)
    private var heating = false
    private val flow = BoilerFlow()
    private var boiled = 0
    private var bubbleCooldown = 0.0

    override val inventory = TransparentNodeElementInventory(1, 1, this)

    private val voltageWatchdog = VoltageStateWatchDog(input).apply {
        setDestroys(WorldExplosion(this@SteamBoiler).machineExplosion())
    }

    private fun updateElement() {
        val element = GenericItemUsingDamageDescriptor.getDescriptor(inventory.getStackInSlot(0)) as? HeatingCorpElement
        if (element === installed) return
        installed = element
        if (element == null) {
            input.highImpedance()
        } else {
            element.applyTo(input)
            voltageWatchdog.setNominalVoltage(element.electricalNominalU)
            voltageWatchdog.boot = true
        }
    }

    private fun ratedPower() = installed?.let {
        elementPower(it.electricalNominalU, it.electricalResistance, it.maximumPower)
    } ?: 0.0

    override fun hasGui() = true
    override fun newContainer(side: Direction, player: EntityPlayer) = BoilerContainer(player, inventory, this)

    internal fun readings() = intArrayOf(
        heater.power.toInt(), (vessel.temperatureCelsius + getAmbientTemperatureCelsius()).toInt(),
        water.fluidAmount, steam.fluidAmount, flow.waterIn, flow.waterUsed, flow.steamOut, flow.steamProduced,
        ratedPower().toInt(), maximumSteamRate(ratedPower(), steamBatchEnergy(LiveBalance.current.steamBoiler))
    )

    init {
        electricalLoadList.add(input)
        electricalComponentList.add(heater)
        thermalLoadList.add(vessel)
        slowProcessList.add(IProcess { dt -> tick(dt) })
    }

    override fun initialize() {
        updateElement()
        vessel.set(0.01, 2.0, 1000.0)
        connect()
    }

    private fun tick(dt: Double) {
        bubbleCooldown -= dt
        val boilingPoint = 100.0 - getAmbientTemperatureCelsius()
        val capacity = vessel.heatCapacity
        if (heating) vessel.temperatureCelsius += heater.power * dt * HEATER_EFFICIENCY / capacity
        val room = steam.capacity - steam.fluidAmount
        val batchEnergy = steamBatchEnergy(LiveBalance.current.steamBoiler)
        val count = batches((vessel.temperatureCelsius - boilingPoint) * capacity, water.fluidAmount, room, batchEnergy)
        if (count > 0) {
            val fluid = ThermalRegistry.resolveFluid("steam") ?: return
            val stack = FluidStack(fluid, count * STEAM_BATCH)
            if (steam.fill(stack, false) == stack.amount) {
                boiled += count
                water.drain(count, true)
                steam.fill(stack, true)
                if (bubbleCooldown <= 0.0) {
                    val pitch = 0.94f + kotlin.random.Random.nextFloat() * 0.12f
                    play(SoundCommand("eln:boiler_bubbling").smallRange().mulVolume(0.42f, pitch))
                    bubbleCooldown = 0.45
                }
                vessel.temperatureCelsius -= count * batchEnergy / capacity
            }
        }
        flow.sample(water.fluidAmount, steam.fluidAmount, boiled)
        // Pc measures the net thermal network input, including standing losses.
        updateElement()
        if (installed != null) voltageWatchdog.process(dt)
        val demand = heaterDemand(ratedPower(), vessel.Pc, water.fluidAmount, steam.capacity - steam.fluidAmount)
        heating = demand > 0.0
        if (heating) {
            // Limit the duty cycle above nominal voltage, retain resistive behavior below it.
            val voltage = maxOf(requireNotNull(installed).electricalNominalU, kotlin.math.abs(input.voltage))
            heater.setResistance(voltage * voltage / demand)
        } else heater.highImpedance()
    }

    override fun getElectricalLoad(side: Direction, lrdu: LRDU) = if (side == front) input else null
    override fun getThermalLoad(side: Direction, lrdu: LRDU) =
        if (side == front.left() || side == front.right()) vessel else null
    override fun getConnectionMask(side: Direction, lrdu: LRDU) = when (side) {
        front -> NodeBase.maskElectricalPower
        front.left(), front.right() -> NodeBase.maskThermal
        else -> 0
    }

    override fun multiMeterString(side: Direction) = Utils.plotUIP(input.voltage, input.current)
    override fun thermoMeterString(side: Direction) = plotAmbientCelsius("", vessel.temperatureCelsius)
    override fun getWaila() = mapOf(
        tr("Temperature") to thermoMeterString(front),
        tr("Water") to Utils.plotBuckets("", water.fluidAmount / 1000.0),
        tr("Steam") to Utils.plotBuckets("", steam.fluidAmount / 1000.0),
        tr("Power") to Utils.plotPower(heater.power)
    )

    override fun getFluidHandler() = this
    override fun canFill(from: ForgeDirection, fluid: Fluid?) = from == front.inverse.toForge() && fluid == FluidRegistry.WATER
    override fun fill(from: ForgeDirection, resource: FluidStack?, doFill: Boolean) =
        if (resource != null && resource.amount > 0 && canFill(from, resource.getFluid())) water.fill(resource, doFill) else 0
    override fun canDrain(from: ForgeDirection, fluid: Fluid?) = false
    override fun drain(from: ForgeDirection, resource: FluidStack?, doDrain: Boolean): FluidStack? = null
    override fun drain(from: ForgeDirection, maxDrain: Int, doDrain: Boolean): FluidStack? = null
    override fun getTankInfo(from: ForgeDirection) = if (from == front.inverse.toForge()) arrayOf(water.info) else emptyArray()

    override fun writeToNBT(nbt: NBTTagCompound) {
        super.writeToNBT(nbt)
        nbt.setTag("water", water.writeToNBT(NBTTagCompound()))
        nbt.setTag("steam", steam.writeToNBT(NBTTagCompound()))
    }

    override fun readFromNBT(nbt: NBTTagCompound) {
        super.readFromNBT(nbt)
        water.readFromNBT(nbt.getCompoundTag("water"))
        steam.readFromNBT(nbt.getCompoundTag("steam"))
    }
}

class SteamOutlet : TileEntity(), IFluidHandler {
    private val tank: FluidTank?
        get() {
            if (worldObj.isRemote) return null
            val base = worldObj.getTileEntity(xCoord, yCoord - 1, zCoord) as? TransparentNodeEntity ?: return null
            return ((base.node as? TransparentNode)?.element as? SteamBoiler)?.steam
        }

    override fun updateEntity() {
        if (worldObj.isRemote) return
        val source = tank ?: return
        val offer = source.drain(1000, false) ?: return
        val target = worldObj.getTileEntity(xCoord, yCoord + 1, zCoord) as? IFluidHandler ?: return
        val accepted = target.fill(ForgeDirection.DOWN, offer, true)
        if (accepted > 0) source.drain(accepted, true)
    }

    override fun canFill(from: ForgeDirection, fluid: Fluid?) = false
    override fun fill(from: ForgeDirection, resource: FluidStack?, doFill: Boolean) = 0
    override fun canDrain(from: ForgeDirection, fluid: Fluid?) =
        from == ForgeDirection.UP && (fluid == null || fluid == tank?.fluid?.getFluid())
    override fun drain(from: ForgeDirection, resource: FluidStack?, doDrain: Boolean) =
        if (resource != null && resource.isFluidEqual(tank?.fluid)) drain(from, resource.amount, doDrain) else null
    override fun drain(from: ForgeDirection, maxDrain: Int, doDrain: Boolean) =
        if (from == ForgeDirection.UP && maxDrain > 0) tank?.drain(maxDrain, doDrain) else null
    override fun getTankInfo(from: ForgeDirection) =
        if (from == ForgeDirection.UP) listOfNotNull(tank?.info).toTypedArray() else emptyArray()
}

class SteamBoilerRender(tile: TransparentNodeEntity, descriptor: TransparentNodeDescriptor) :
    TransparentNodeElementRender(tile, descriptor) {
    override val inventory = TransparentNodeElementInventory(1, 1, this)

    override fun newGuiDraw(side: Direction, player: EntityPlayer) =
        BoilerGui(BoilerContainer(player, inventory, null), transparentNodeDescriptor.newItemStack().displayName)

    override fun draw() {
        front!!.glRotateXnRef()
        drawBoiler(item = false)
    }
}
