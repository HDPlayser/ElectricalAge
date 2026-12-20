package mods.eln.transparentnode.fence

import mods.eln.Eln
import mods.eln.GuiHandler
import mods.eln.generic.GenericItemUsingDamageDescriptor
import mods.eln.ghost.GhostBlock
import mods.eln.ghost.GhostGroup
import mods.eln.i18n.I18N.tr
import mods.eln.item.BrushDescriptor
import mods.eln.misc.*
import mods.eln.node.NodeBase
import mods.eln.node.NodeConnectionEndpoint
import mods.eln.node.transparent.*
import mods.eln.sim.ElectricalLoad
import mods.eln.sim.IProcess
import mods.eln.sim.mna.component.Resistor
import mods.eln.sim.nbt.NbtElectricalGateOutput
import mods.eln.sim.nbt.NbtElectricalGateOutputProcess
import mods.eln.sim.nbt.NbtElectricalLoad
import mods.eln.sixnode.electricalcable.ElectricalSignalBusCableElement
import mods.eln.sixnode.electricalcable.UtilityCableDescriptor
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.util.AxisAlignedBB
import net.minecraft.world.World
import net.minecraftforge.client.IItemRenderer
import java.io.DataInputStream
import java.io.DataOutputStream

enum class FenceKind { PLAIN, ELECTRIC, DOOR }

class FenceDescriptor(name: String, val kind: FenceKind) :
    TransparentNodeDescriptor(name, FenceElement::class.java, FenceRender::class.java) {
    init {
        setDefaultIcon("empty-texture")
        ghostGroup = GhostGroup().apply {
            addElement(0, 1, 0, Eln.ghostBlock, GhostBlock.tFence)
            if (kind != FenceKind.DOOR) addElement(0, 2, 0, Eln.ghostBlock, GhostBlock.tFenceTop)
        }
    }

    override fun handleRenderType(item: ItemStack, type: IItemRenderer.ItemRenderType) = true
    override fun shouldUseRenderHelper(type: IItemRenderer.ItemRenderType, item: ItemStack, helper: IItemRenderer.ItemRendererHelper) = true
    override fun renderItem(type: IItemRenderer.ItemRenderType, item: ItemStack, vararg data: Any) =
        drawFence(FenceView(kind), null)

    override fun addInformation(itemStack: ItemStack?, entityPlayer: EntityPlayer?, list: MutableList<String>, par4: Boolean) {
        super.addInformation(itemStack, entityPlayer, list, par4)
        if (kind == FenceKind.DOOR) {
            list.add(tr("Right-click with an empty hand to operate the door."))
            list.add(tr("Right-click with a wrench to configure the door."))
            list.add(tr("Connect the signal bus at the front."))
            list.add(tr("An open door is always unpowered."))
            list.add(tr("Without a bus cable the closed door carries the full fence voltage."))
        } else {
            list.add(tr("Three blocks high. Use a brush to paint the fence."))
            if (kind == FenceKind.ELECTRIC) list.add(tr("Deals one heart of damage per 100 V every second on contact."))
        }
    }

    override fun addCollisionBoxesToList(par5AxisAlignedBB: AxisAlignedBB, list: MutableList<AxisAlignedBB?>,
        world: World?, x: Int, y: Int, z: Int) {
        if (world == null) return
        val tile = world.getTileEntity(x, y, z) as? TransparentNodeEntity ?: return
        fenceBoxes(tile) { box ->
            if (box.intersectsWith(par5AxisAlignedBB) && box.minY == y.toDouble()) list.add(box)
        }
    }
}

internal class FenceView(val kind: FenceKind) {
    var front = Direction.ZN
    var paint = -1
    var open = false
    var locked = false
    var connected = false
    var railLive = false
    var volts = 0.0
    // Same channel order as PLC monitor, starting with black.
    val options = intArrayOf(0, 1, 3, 0, 2, 11, 4)
    val door get() = kind == FenceKind.DOOR
}

class FenceElement(node: TransparentNode, desc: TransparentNodeDescriptor) : TransparentNodeElement(node, desc) {
    internal val view = FenceView((desc as FenceDescriptor).kind)
    private val control = DoorControl()
    private val settings = view.options
    internal var cable: FloorCable? = null
    private val rail = NbtElectricalLoad("rail")
    private val out = NbtElectricalGateOutput("contact")
    private val driver = NbtElectricalGateOutputProcess("feedback", out)

    init {
        if (view.kind != FenceKind.PLAIN) {
            electricalLoadList.add(rail)
            electricalComponentList.add(Resistor(rail, null).apply { setResistance(1e8) })
        }
        if (view.door) {
            electricalLoadList.add(out)
            electricalComponentList.add(driver)
            slowProcessList.add(IProcess { tick(it) })
        } else if (view.kind == FenceKind.ELECTRIC) {
            slowProcessList.add(IProcess {
                val live = railVoltage() > 0.0
                if (live != view.railLive) {
                    view.railLive = live
                    needPublish()
                }
            })
        }
    }

    override fun initialize() {
        view.front = front
        rail.setSerialResistance(0.001)
        connect()
    }

    private fun busPort(side: Direction) = view.door && side == front

    override fun floorElement(side: Direction, lrdu: LRDU) =
        cable?.takeIf { it.axis.carriesCable(side, lrdu) }?.element

    override fun connectJob() {
        super.connectJob()
        cable?.element?.connectJob()
    }

    override fun disconnectJob() {
        cable?.element?.disconnectJob()
        super.disconnectJob()
    }

    internal fun installCable(player: EntityPlayer, stack: ItemStack, side: Direction): Boolean {
        if (view.door || cable != null || stack.stackSize <= 0 || stack.item !== Eln.sixNodeItem) return false
        val desc = Eln.sixNodeItem.getDescriptor(stack) ?: return false
        if (!desc.isFloorCable() || desc is UtilityCableDescriptor && !desc.hasLengthForPlacement(stack)) return false
        val pos = coordinate()
        if (!player.canPlayerEdit(pos.x, pos.y, pos.z, side.toSideValue(), stack)) return false
        val tile = pos.tileEntity as? TransparentNodeEntity ?: return false
        val sides = arms(tile, view)
        val axis = cableAxis(sides, if (side.isNotY) side else Utils.entityLivingHorizontalViewDirection(player))
        val segment = FloorCable(node!!, axis, desc, stack.itemDamage)
        disconnect()
        cable = segment
        connect()
        return true
    }

    override fun onBreakElement() {
        if (Utils.mustDropItem(node!!.removedByPlayer)) cable?.drop(node!!)
        super.onBreakElement()
    }

    override fun getConnectionMask(side: Direction, lrdu: LRDU): Int = when {
        view.kind == FenceKind.PLAIN || lrdu != LRDU.Down || side == Direction.YP || side == Direction.YN -> 0
        busPort(side) -> NodeBase.maskElectricalGate or (settings[5] shl NodeBase.maskColorShift)
        else -> NodeBase.maskElectricalPower
    }

    override fun getElectricalLoad(side: Direction, lrdu: LRDU, remoteEndpoint: NodeConnectionEndpoint): ElectricalLoad? {
        val remote = remoteEndpoint.element
        if (busPort(side)) return if (remote is ElectricalSignalBusCableElement) out else null
        // A neighboring pass-through must never feed a fence rail at an end or bend.
        if (remoteEndpoint.node is TransparentNode && remote is mods.eln.node.six.SixNodeElement) return null
        if (remote is ElectricalSignalBusCableElement) return null
        if (remote is FenceElement && (!canJoin(side) || !remote.canJoin(remoteEndpoint.side))) return null
        return rail
    }

    private fun canJoin(side: Direction) = !view.door || side == front.left() || side == front.right()

    private fun bus(): ElectricalSignalBusCableElement? {
        for (link in node!!.nodeConnectionList) {
            val first = link.N1 === node
            if ((if (first) link.dir1 else link.dir2) != front) continue
            val cable = link.otherEndpoint(first).element
            if (cable is ElectricalSignalBusCableElement) return cable
        }
        return null
    }

    internal fun railVoltage() = fenceVoltage(rail.voltage, false, false)

    internal fun voltage(): Double {
        if (!view.door) return railVoltage()
        if (control.open) return 0.0
        val cable = bus()
        return fenceVoltage(rail.voltage, cable != null,
            cable != null && cable.coloredElectricalLoads[settings[6]].voltage >= Eln.SVU * 0.5)
    }

    private fun tick(dt: Double) {
        val cable = bus()
        fun level(index: Int) = (cable?.coloredElectricalLoads?.get(settings[index])?.voltage ?: 0.0) / Eln.SVU
        control.mode = DoorMode.values()[settings[0]]
        control.delay = settings[2]
        control.step(level(1) >= 0.5, dt)
        driver.setOutputNormalizedSafe(control.feedback(level(4), settings[3] == 1))
        val volts = voltage()
        if (view.connected != (cable != null) || view.open != control.open || view.locked != control.locked ||
            view.volts.toInt() != volts.toInt() || (volts > 0) != (view.volts > 0)) {
            view.connected = cable != null
            view.volts = volts
            view.open = control.open
            view.locked = control.locked
            needPublish()
        }
    }

    // Keep the generic node GUI fallback disabled for all other held items.
    override fun onBlockActivated(player: EntityPlayer, side: Direction, vx: Float, vy: Float, vz: Float): Boolean {
        val stack = player.currentEquippedItem
        if (!view.door && stack != null && stack.item === Eln.sixNodeItem) {
            if (installCable(player, stack, side)) {
                Eln.sixNodeItem.consumePlacement(stack, player, Eln.sixNodeItem.getDescriptor(stack))
                if (stack.stackSize <= 0) player.inventory.setInventorySlotContents(player.inventory.currentItem, null)
                return true
            }
        }
        if (cable != null && stack != null && Utils.areSame(stack, Eln.wrenchItemStack)) {
            val pos = coordinate()
            if (!player.canPlayerEdit(pos.x, pos.y, pos.z, side.toSideValue(), stack)) return false
            disconnect()
            if (!player.capabilities.isCreativeMode) cable!!.drop(node!!)
            cable = null
            connect()
            return true
        }
        if (view.door && stack != null && Utils.areSame(stack, Eln.wrenchItemStack)) {
            val pos = coordinate()
            player.openGui(Eln.instance, GuiHandler.nodeBaseOpen + side.int, world(), pos.x, pos.y, pos.z)
            return true
        }
        val brush = GenericItemUsingDamageDescriptor.getDescriptor(stack)
        if (brush is BrushDescriptor) {
            if (brush.getColor(stack) != view.paint && brush.use(stack, player)) {
                view.paint = brush.getColor(stack)
                needPublish()
            }
            return true
        }
        if (!view.door || player.isSneaking || stack != null) return false
        control.toggle()
        tick(0.0)
        return true
    }

    override fun multiMeterString(side: Direction) = Utils.plotVolt("", voltage())

    override fun networkSerialize(stream: DataOutputStream) {
        super.networkSerialize(stream)
        stream.writeInt(view.paint)
        if (!view.door) {
            stream.writeInt(cable?.damage ?: -1)
            cable?.let { stream.writeByte(it.axis.int) }
        }
        if (view.kind == FenceKind.ELECTRIC) stream.writeBoolean(view.railLive)
        if (!view.door) return
        settings.forEach { stream.writeByte(it) }
        stream.writeBoolean(view.open)
        stream.writeBoolean(view.locked)
        stream.writeBoolean(view.connected)
        stream.writeDouble(view.volts)
    }

    override fun networkUnserialize(stream: DataInputStream): Byte {
        val id = super.networkUnserialize(stream)
        val i = id.toInt() - 10
        if (!view.door || i !in settings.indices) return id
        val count = when (i) { 0 -> 5; 2 -> 61; 3 -> 2; else -> 16 }
        settings[i] = (settings[i] + 1) % count
        if (i == 5) reconnect()
        tick(0.0)
        needPublish()
        return unserializeNulldId
    }

    override fun writeToNBT(nbt: NBTTagCompound) {
        super.writeToNBT(nbt)
        cable?.let { nbt.setTag("floorCable", it.save()) }
        nbt.setInteger("paint", view.paint)
        nbt.setIntArray("doorSettings", settings)
        nbt.setBoolean("open", control.open)
        nbt.setBoolean("active", control.active)
    }

    override fun readFromNBT(nbt: NBTTagCompound) {
        super.readFromNBT(nbt)
        if (!view.door && nbt.hasKey("floorCable")) {
            cable = FloorCable.load(node!!, nbt.getCompoundTag("floorCable"))
        }
        view.paint = nbt.getInteger("paint").coerceIn(-1, 15)
        val saved = nbt.getIntArray("doorSettings")
        if (saved.size == settings.size) saved.forEachIndexed { i, value ->
            settings[i] = value.coerceIn(0, when (i) { 0 -> 4; 2 -> 60; 3 -> 1; else -> 15 })
        }
        control.open = nbt.getBoolean("open")
        control.active = nbt.getBoolean("active")
        view.open = control.open
        view.front = front
    }
}
