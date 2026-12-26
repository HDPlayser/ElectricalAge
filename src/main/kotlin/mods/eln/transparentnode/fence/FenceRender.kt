package mods.eln.transparentnode.fence

import mods.eln.Eln
import mods.eln.gui.*
import mods.eln.i18n.I18N.tr
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.misc.LRDUMask
import mods.eln.cable.CableRenderDescriptor
import mods.eln.sixnode.genericcable.GenericCableDescriptor
import mods.eln.sixnode.thermalcable.ThermalCableDescriptor
import mods.eln.sixnode.electricalcable.MoltenMetalPileDescriptor
import mods.eln.node.transparent.*
import mods.eln.sixnode.plc.PlcMonitor
import net.minecraft.entity.player.EntityPlayer
import java.io.DataInputStream

class FenceRender(tile: TransparentNodeEntity, desc: TransparentNodeDescriptor) :
    TransparentNodeElementRender(tile, desc) {
    internal val view = FenceView((desc as FenceDescriptor).kind)

    private val swing = if (view.door) DoorSwing() else null
    private var floorRender: CableRenderDescriptor? = null
    private var cableAxis = Direction.XP
    private val floorMask = LRDUMask()

    override fun refresh(deltaT: Float) {
        super.refresh(deltaT)
        swing?.advance(deltaT)
    }

    override fun cameraDrawOptimisation() = false

    override fun unoptimizedRenderBoundingBox() = with(tileEntity) {
        net.minecraft.util.AxisAlignedBB.getBoundingBox(xCoord - .5, yCoord.toDouble(), zCoord - .5,
            xCoord + 1.5, yCoord + 3.0, zCoord + 1.5)
    }

    override fun draw() {
        if (view.door || !mods.eln.client.SectionModels.draw(tileEntity, transparentNodeDescriptor)) {
            drawFence(view, tileEntity, swing?.degrees ?: 0f)
        }
        floorRender?.let { drawCable(Direction.YN, it, floorMask, null) }
    }

    override fun getCableRenderSide(side: Direction, lrdu: LRDU) =
        if (view.door && side == front && lrdu == LRDU.Down) Eln.instance.stdCableRenderSignalBus
        else if (cableAxis.carriesCable(side, lrdu)) floorRender else null

    override fun networkUnserialize(stream: DataInputStream) {
        super.networkUnserialize(stream)
        if (!view.door || view.front != front) mods.eln.client.SectionModels.changed(tileEntity)
        view.front = front!!
        view.paint = stream.readInt()
        if (!view.door) {
            val id = stream.readInt()
            floorRender = null
            if (id >= 0) {
                cableAxis = Direction.fromInt(stream.readUnsignedByte())!!
                floorRender = when (val desc = Eln.sixNodeItem.getDescriptor(id)) {
                    is GenericCableDescriptor -> desc.render
                    is ThermalCableDescriptor -> desc.render
                    is MoltenMetalPileDescriptor -> desc.render
                    else -> null
                }
                for (port in LRDU.values()) {
                    floorMask[port] = cableAxis.carriesCable(Direction.YN.applyLRDU(port), LRDU.Down)
                }
            }
        }
        if (view.kind == FenceKind.ELECTRIC) view.railLive = stream.readBoolean()
        if (!view.door) return
        view.options.indices.forEach { view.options[it] = stream.readUnsignedByte() }
        view.open = stream.readBoolean()
        swing?.target(view.open)
        view.locked = stream.readBoolean()
        view.connected = stream.readBoolean()
        view.volts = stream.readDouble()
    }

    override fun newGuiDraw(side: Direction, player: EntityPlayer) = DoorGui(this)
}

class DoorGui(private val render: FenceRender) : GuiScreenEln() {
    private val view = render.view
    private val buttons = mutableListOf<GuiButtonEln>()
    private val modes = listOf(tr("Manual"), tr("Close"), tr("Open"), tr("Lock"), tr("Pulse"))
    private val colors = listOf(tr("Black"), tr("Red"), tr("Green"), tr("Brown"), tr("Blue"), tr("Purple"),
        tr("Cyan"), tr("Light gray"), tr("Gray"), tr("Pink"), tr("Lime"), tr("Yellow"),
        tr("Light blue"), tr("Magenta"), tr("Orange"), tr("White"))
    private val labels = listOf(tr("Door control"), tr("Control channel"), tr("Delay"), tr("Feedback"),
        tr("Source channel"), tr("Output channel"), tr("Electrification"))

    override fun newHelper() = GuiHelper(this, 252, 218)

    override fun initGui() {
        super.initGui()
        buttons.clear()
        labels.indices.forEach { buttons.add(newGuiButton(128, 16 + 22 * it, 116, "")) }
    }

    override fun preDraw(f: Float, x: Int, y: Int) {
        val options = view.options
        buttons.forEachIndexed { i, button ->
            val value = options[i]
            button.enabled = when (i) {
                1 -> options[0] != 0
                2 -> options[0] in 1..2
                4 -> options[3] == 1
                else -> true
            }
            button.displayString = when (i) {
                0 -> modes[value]
                2 -> tr("%1$ s", value)
                3 -> if (value == 1) tr("Forward signal") else tr("Door closed")
                else -> colors[value]
            }
        }
    }

    override fun postDraw(f: Float, x: Int, y: Int) {
        drawString(9, 6, tr("Safety Door"))
        labels.forEachIndexed { i, label -> drawString(9, 22 + 22 * i, label) }
        for (i in intArrayOf(1, 4, 5, 6)) {
            val top = 22 + 22 * i
            helper.drawRect(115, top, 123, top + 8, PlcMonitor.colors[view.options[i]] or 0xFF000000.toInt())
        }
        drawString(9, 174, tr("Signal bus"))
        drawString(130, 174, if (view.connected) tr("Connected") else tr("Not connected"))
        drawString(9, 188, tr("Door voltage"))
        drawString(130, 188, tr("%1$ V", view.volts.toInt()))
        drawString(9, 202, tr("Door state"))
        drawString(130, 202, when {
            view.locked -> tr("Locked")
            view.open -> tr("Open")
            else -> tr("Closed")
        })
    }

    override fun guiObjectEvent(`object`: IGuiObject?) {
        val index = buttons.indexOfFirst { it === `object` }
        if (index >= 0) render.clientSendId((10 + index).toByte())
    }
}
