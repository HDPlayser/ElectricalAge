package mods.eln.transparentnode

import mods.eln.gui.GuiContainerEln
import mods.eln.gui.GuiHelperContainer
import mods.eln.gui.GuiTextFieldEln
import mods.eln.gui.GuiVerticalProgressBar
import mods.eln.gui.IGuiObject
import net.minecraft.client.gui.GuiButton
import mods.eln.i18n.I18N.tr
import mods.eln.misc.*
import mods.eln.node.transparent.*
import mods.eln.sound.LoopedSound
import mods.eln.wiki.Data
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.Item
import net.minecraft.util.AxisAlignedBB
import net.minecraft.world.World
import org.lwjgl.opengl.GL11.*
import java.io.DataInputStream
import java.util.Locale

internal fun TransparentNodeEntity.hybridBounds(): AxisAlignedBB? {
    val facing = if (worldObj.isRemote) (elementRender as? HybridRender)?.front
        else ((node as? TransparentNode)?.element as? HybridElement)?.front
    val normal = facing?.toForge() ?: return null
    val x = xCoord.toDouble()
    val y = yCoord.toDouble()
    val z = zCoord.toDouble()
    val inset = 11.0 / 16
    return AxisAlignedBB.getBoundingBox(
        x + inset * maxOf(0, -normal.offsetX), y, z + inset * maxOf(0, -normal.offsetZ),
        x + 1 - inset * maxOf(0, normal.offsetX), y + 1, z + 1 - inset * maxOf(0, normal.offsetZ))
}

class HybridDescriptor(name: String, val master: Boolean) :
    TransparentNodeDescriptor(name, HybridElement::class.java, HybridRender::class.java) {
    override fun mustHaveFloor() = false
    override fun mustHaveWallFrontInverse() = true
    override val frontType = TransparentNode.FrontType.BlockSideInv
    override fun checkCanPlace(coord: Coordinate?, front: Direction): String? =
        if (front.isY) tr("Mount this device on a wall.") else super.checkCanPlace(coord, front)

    override fun addCollisionBoxesToList(par5AxisAlignedBB: AxisAlignedBB, list: MutableList<AxisAlignedBB?>,
                                         world: World?, x: Int, y: Int, z: Int) {
        val box = (world?.getTileEntity(x, y, z) as? TransparentNodeEntity)?.hybridBounds() ?: return
        if (box.intersectsWith(par5AxisAlignedBB)) list.add(box)
    }

    override fun setParent(item: Item, damage: Int) {
        super.setParent(item, damage)
        Data.addWiring(newItemStack())
    }
}

class HybridRender(entity: TransparentNodeEntity, desc: TransparentNodeDescriptor) :
    TransparentNodeElementRender(entity, desc) {
    val master = (desc as HybridDescriptor).master
    override val inventory = TransparentNodeElementInventory(0, 1, this)
    var id = ""
    var emergency = false
    var exportEnabled = false
    var batteryWatts = 0.0
    val values = DoubleArray(9)
    private val hum = if (master) SlewLimiter(0.2f) else null

    init {
        hum?.let { volume ->
            addLoopedSound(object : LoopedSound("eln:Transformer", coordinate()) {
                override fun getVolume() = volume.position
            })
        }
    }

    override fun refresh(deltaT: Float) {
        hum?.step(deltaT)
        super.refresh(deltaT)
    }

    override fun networkUnserialize(stream: DataInputStream) {
        super.networkUnserialize(stream)
        id = stream.readUTF()
        emergency = stream.readBoolean()
        exportEnabled = stream.readBoolean()
        batteryWatts = stream.readDouble()
        for (i in values.indices) values[i] = stream.readDouble()
        hum?.target = hybridHumVolume(pv = values[4], grid = values[6], output = values[7])
    }

    override fun newGuiDraw(side: Direction, player: EntityPlayer) = HybridGui(player, this)

    override fun getCableRenderSide(side: Direction, lrdu: LRDU) =
        if (side.applyLRDU(lrdu) == front?.inverse) getAdjacentCableRender(side, lrdu) else null

    override fun cameraDrawOptimisation() = false

    override fun draw() = withCabinetMaterial {
        front!!.glRotateXnRef()
        glScalef(1f / 32, 1f / 32, 1f / 32)
        glTranslatef(11f, 0f, 0f)
        glScalef(0.35f, 1f, 1f)
        if (master) box(0, 0, -14, 9, 6, 4, 0xC87938)
        box(0, 0, 0, 18, 26, 32, 0x27323B)
        box(-3, 0, 0, 17, 27, 30, 0xDCE2E4)
        box(-12, 4, 0, 2, 10, 26, 0x192832)
        box(-13, 4, 0, 1, 6, 14, 0x175361)
        glDisable(GL_LIGHTING)
        box(-14, 4, 0, 1, 1, 10, if (emergency) 0xFFAD36 else 0x53ECCE)
        glEnable(GL_LIGHTING)
        box(-12, -3, 0, 1, 2, 30, if (master) 0xE78332 else 0x159A95)
        for (z in -5..5) box(-12, -9, z * 2, 1, 5, 1, 0x43525C)
        for (y in -5..5) box(11, y * 2, 0, 6, 1, 26, 0x46525C)
        box(0, 14, 0, 7, 4, 7, if (master) 0xC87938 else 0x304355)
        box(0, -14, 0, 7, 4, 7, 0x304355)
    }
}

// Bind ELN's opaque white diffuse texture even on shader paths that ignore GL_TEXTURE_2D.
internal inline fun withCabinetMaterial(draw: () -> Unit) = withModelColor {
    glPushAttrib(GL_LIGHTING_BIT or GL_COLOR_BUFFER_BIT)
    try {
        glDisable(GL_BLEND)
        glDisable(GL_POLYGON_STIPPLE)
        glDisable(org.lwjgl.opengl.GL12.GL_RESCALE_NORMAL)
        glEnable(GL_NORMALIZE)
        glEnable(GL_COLOR_MATERIAL)
        glColorMaterial(GL_FRONT_AND_BACK, GL_AMBIENT_AND_DIFFUSE)
        draw()
    } finally {
        glPopAttrib()
    }
}

internal fun box(x: Int, y: Int, z: Int, w: Int, h: Int, d: Int, rgb: Int) {
    glPushMatrix()
    glTranslatef(x.toFloat(), y.toFloat(), z.toFloat())
    glScalef(w / 2f, h / 2f, d / 2f)
    glColor3ub((rgb shr 16).toByte(), (rgb shr 8).toByte(), rgb.toByte())
    glBegin(GL_QUADS)
    for (s in -1..1 step 2) {
        glNormal3f(s.toFloat(), 0f, 0f)
        glVertex3i(s,-1,-s); glVertex3i(s,1,-s); glVertex3i(s,1,s); glVertex3i(s,-1,s)
        glNormal3f(0f, s.toFloat(), 0f)
        glVertex3i(-s,s,-1); glVertex3i(-s,s,1); glVertex3i(s,s,1); glVertex3i(s,s,-1)
        glNormal3f(0f, 0f, s.toFloat())
        glVertex3i(-s,-1,s); glVertex3i(s,-1,s); glVertex3i(s,1,s); glVertex3i(-s,1,s)
    }
    glEnd()
    glPopMatrix()
}

class HybridGui(player: EntityPlayer, private val render: HybridRender) :
    GuiContainerEln(BasicContainer(player, render.inventory, emptyArray())) {
    private val fields = mutableListOf<GuiTextFieldEln>()
    private lateinit var idField: GuiTextFieldEln
    private lateinit var socBar: GuiVerticalProgressBar
    private var exportButton: GuiButton? = null
    override fun newHelper(): GuiHelperContainer {
        return if (render.master) GuiHelperContainer(this, 304, 230, 71, 148)
            else GuiHelperContainer(this, 176, 174, 8, 92)
    }

    override fun initGui() {
        super.initGui()
        fields.clear()
        idField = newGuiTextField(8, 5, if (render.master) 192 else 160, 24).apply {
            setText(render.id)
            setEnabled(render.master)
            if (render.master) setComment(arrayOf(tr("Unique ID: 4-24 letters, digits, - or _")))
        }
        socBar = newGuiVerticalProgressBar(if (render.master) 136 else 152, 22, 16, 60)
        socBar.setColor(0.2f, 0.5f, 0.8f)
        if (render.master) exportButton = newGuiButton(71, 120, 162, "")
        if (render.master) for (i in 0..1) {
            val field = newGuiTextField(8 + 152 * i, 102, 136, 12)
            field.setText(render.values[i].toString())
            field.setObserver(this)
            fields.add(field)
        }
    }

    override fun textFieldNewValue(textField: GuiTextFieldEln, value: String) {
        if (textField === idField) {
            if (render.master && value != render.id) render.clientSendString(3, value)
            return
        }
        val i = fields.indexOf(textField)
        if (i < 0) return
        val number = value.replace(',', '.').toDoubleOrNull()
        if (number != null && number in 0.0..(if (i == 0) 3200.0 else 100.0)) {
            render.values[i] = number
            render.clientSendDouble(i.toByte(), number)
        }
        textField.setText(render.values[i].toString())
    }

    override fun guiObjectEvent(sender: IGuiObject?) {
        super.guiObjectEvent(sender)
        if (sender != null && sender === exportButton) render.clientSendId(2)
    }

    override fun preDraw(f: Float, x: Int, y: Int) {
        super.preDraw(f, x, y)
        if (!idField.isFocused && idField.text != render.id) idField.setText(render.id)
        socBar.setValue((render.values[5] / 100).toFloat())
        exportButton?.displayString = if (render.exportEnabled) tr("Feed-in: on") else tr("Feed-in: off")
    }

    override fun postDraw(f: Float, x: Int, y: Int) {
        super.postDraw(f, x, y)
        fun value(watts: Double) = String.format(Locale.ROOT, "%.2f", watts)
        fun v(i: Int) = value(render.values[i])
        val flow = HybridFlow(render.values[4], render.batteryWatts, render.values[6], render.values[7])
        drawString(8, 22, tr("PV: %1$ kWp", v(2)))
        drawString(8, 32, tr("PV: %1$ W", v(4)))
        drawString(8, 42, tr("Battery: %1$ kWh", v(3)))
        drawString(8, 52, tr("SOC: %1$ %", v(5)))
        drawString(8, 62, when {
            flow.battery < 0 -> tr("Charging: %1$ W", value(flow.charging))
            flow.battery > 0 -> tr("Discharging: %1$ W", value(flow.discharging))
            else -> tr("Battery idle")
        })
        if (render.master) {
            drawString(8, 72, tr("Output: %1$ W", v(7)))
            drawString(160, 22, when {
                flow.grid < 0 -> tr("Export: %1$ W", value(flow.exported))
                flow.grid > 0 -> tr("Import: %1$ W", value(flow.imported))
                else -> tr("Grid: 0 W")
            })
            drawString(160, 32, tr("PV to load: %1$ W", value(flow.pvToLoad)))
            drawString(160, 42, tr("Battery to load: %1$ W", value(flow.batteryToLoad)))
            drawString(160, 52, tr("Grid to load: %1$ W", value(flow.gridToLoad)))
            drawString(160, 62, tr("PV to battery: %1$ W", value(flow.charging)))
            drawString(160, 72, tr("Loss: %1$ W", value(flow.heat)))
            drawString(206, 7, tr("%1$ °C", v(8)))
            if (render.emergency) drawString(254, 7, tr("Backup"))
            drawString(8, 90, tr("Output (V)"))
            drawString(160, 90, tr("Min SOC (%)"))
        }
    }
}
