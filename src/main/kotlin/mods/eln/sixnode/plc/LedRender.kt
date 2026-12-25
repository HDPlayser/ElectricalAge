package mods.eln.sixnode.plc

import mods.eln.Eln
import mods.eln.i18n.I18N.tr
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.node.six.*
import net.minecraft.client.gui.GuiScreen
import mods.eln.gui.*
import org.lwjgl.input.Keyboard
import net.minecraft.client.renderer.OpenGlHelper
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher
import net.minecraft.entity.player.EntityPlayer
import org.lwjgl.opengl.GL11.*
import java.io.DataInputStream

class LedRender(tile: SixNodeEntity, side: Direction, descriptor: SixNodeDescriptor) :
    SixNodeElementRender(tile, side, descriptor) {
    private val led = descriptor as LedDescriptor
    private val panel = if (led.kind == LedKind.SCREEN) ScreenPanel() else null
    internal var tubeMounted = led.tube
        private set
    private var arms = listOf(LRDU.Left, LRDU.Right)
    internal var tubeLight: TubeLight? = null
        private set
    private var nextProbe = 0L
    private var depth = 64

    internal fun clippedLight(light: TubeLight, now: Long): TubeLight {
        // Keep the receiver on the first solid floor. Stagger probes to avoid frame spikes.
        if (now >= nextProbe) {
            val tile = tileEntity
            val world = tile.worldObj
            depth = 64
            for (i in 1..minOf(tile.yCoord, 64)) {
                if (world.getBlock(tile.xCoord, tile.yCoord - i, tile.zCoord).isOpaqueCube) {
                    depth = i
                    break
                }
            }
            nextProbe = now + 400_000_000L + ((tile.xCoord * 31 + tile.zCoord) and 15) * 10_000_000L
        }
        return if (depth == light.depth) light else light.copy(depth = depth)
    }

    private var runAxis: LRDU? = null
    private val pixels = IntArray(PIXELS)
    private var color = 0xffffff
    internal var channel = ""
        private set
    internal var channelConnected = false
        private set
    internal var settings = LedSettings()
    internal var limit = 500.0
    internal var strips = 0
    internal var equivalent = 0.0
    internal var voltage = 0.0
    internal var plcActive = false

    override fun publishUnserialize(stream: DataInputStream) {
        super.publishUnserialize(stream)
        panel?.read(stream)
        if (led.kind == LedKind.CONTROLLER) {
            color = stream.readInt()
            channel = stream.readUTF()
            settings = LedSettings.read(stream)
            limit = stream.readDouble()
            strips = stream.readUnsignedByte()
            equivalent = stream.readDouble()
            voltage = stream.readDouble()
            plcActive = stream.readBoolean()
            channelConnected = stream.readBoolean()
            tubeMounted = stream.readBoolean()
        }
        if (led.kind == LedKind.STRIP) {
            settings.diffuser = stream.readBoolean()
            val a = stream.readUnsignedByte()
            val b = stream.readUnsignedByte()
            val input = LRDU.fromInt(a and 3)
            val output = LRDU.fromInt(b and 3)
            arms = if (led.tube && connectedSide.mask == 0) tubeArms(connectedSide, front ?: LRDU.Left)
                else stripArms(connectedSide, input, output)
            for (i in pixels.indices) pixels[i] = stream.readInt()
            if (led.tube && side == Direction.YP) {
                val axis = arms.firstOrNull() ?: input
                tubeLight = tubeLightAt(tileEntity.xCoord, tileEntity.yCoord, tileEntity.zCoord,
                    axis == LRDU.Down || axis == LRDU.Up, readTubeOptics(a, b), settings.diffuser, pixels)
            }
            runAxis = if (led.tube && side == Direction.YP)
                straightTubeAxis(arms, connectedSide, settings.diffuser, pixels) else null
        }
    }

    override fun getCableRender(lrdu: LRDU) = when {
        led.kind == LedKind.DATA || led.kind == LedKind.SCREEN -> led.dataCable
        led.kind == LedKind.CONTROLLER && (lrdu == front?.left() || lrdu == front?.right()) -> led.dataCable
        else -> led.cable
    }

    private val housing = if (led.kind == LedKind.CONTROLLER) Eln.obj.getPart("electricalsensor", "main") else null

    override fun newGuiDraw(side: Direction, player: EntityPlayer): GuiScreen = ColorScreen(this, color, channel)

    private fun face(h: Float, y: Float, z: Float, dy: Float, dz: Float, rgb: Int) {
        glColor3f((rgb shr 16 and 255) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f)
        glBegin(GL_QUADS)
        glVertex3f(h, y - dy, z - dz)
        glVertex3f(h, y + dy, z - dz)
        glVertex3f(h, y + dy, z + dz)
        glVertex3f(h, y - dy, z + dz)
        glEnd()
    }

    override fun cameraDrawOptimisation() = runAxis == null

    override fun getRenderBoundingBox(tileEntity: SixNodeEntity): net.minecraft.util.AxisAlignedBB? {
        val axis = runAxis ?: return null
        // Every possible leader must stay visible when only the far end is on screen.
        val x = tileEntity.xCoord
        val y = tileEntity.yCoord
        val z = tileEntity.zCoord
        val dx = if (axis == LRDU.Up) TUBE_WINDOW - (x and (TUBE_WINDOW - 1)) else 1
        val dz = if (axis == LRDU.Right) TUBE_WINDOW - (z and (TUBE_WINDOW - 1)) else 1
        return net.minecraft.util.AxisAlignedBB.getBoundingBox(x.toDouble(), y.toDouble(), z.toDouble(),
            (x + dx).toDouble(), y + 1.0, (z + dz).toDouble())
    }

    private fun drawRun(axis: LRDU) {
        val tile = tileEntity
        val alongX = axis == LRDU.Up
        val position = if (alongX) tile.xCoord else tile.zCoord
        val length = tubeRunLength(position) { step ->
            val x = if (alongX) position + step else tile.xCoord
            val z = if (alongX) tile.zCoord else position + step
            val other = tile.worldObj.getTileEntity(x, tile.yCoord, z) as? SixNodeEntity
            val render = other?.elementRenderList?.get(side.int) as? LedRender
            render != null && !other.isInvalid && render.runAxis == axis && render.pixels[0] == pixels[0] &&
                other.getDistanceFrom(TileEntityRendererDispatcher.staticPlayerX,
                    TileEntityRendererDispatcher.staticPlayerY,
                    TileEntityRendererDispatcher.staticPlayerZ) < other.getMaxRenderDistanceSquared()
        }
        if (length > 0) LedTubeRenderer.drawRun(axis, length, pixels[0])
    }

    override fun drawCableAuto() = panel == null && !tubeMounted

    override fun draw() {
        runAxis?.let { return drawRun(it) }
        super.draw()
        if (panel != null) {
            FlatscreenRenderer.draw(panel, connectedSide.mask)
            return
        }
        if (tubeMounted) {
            val controller = led.kind == LedKind.CONTROLLER
            val axis = front ?: LRDU.Left
            LedTubeRenderer.draw(if (controller) listOf(axis, axis.inverse()) else arms, pixels, controller, settings.diffuser, connectedSide)
            return
        }
        if (led.kind == LedKind.CONTROLLER) {
            glPushMatrix()
            front?.glRotateOnX()
            housing?.draw()
            glPopMatrix()
        }
        glPushAttrib(GL_ENABLE_BIT or GL_CURRENT_BIT)
        glDisable(GL_TEXTURE_2D)
        glDisable(GL_LIGHTING)
        glPushMatrix()
        glScalef(1 / 16f, 1 / 16f, 1 / 16f)
        when (led.kind) {
            LedKind.SCREEN -> Unit
            LedKind.CONTROLLER -> {
                front?.glRotateOnX()
                // Small terminal markings on the probe housing, in sixteenths of a block.
                face(1.52f, 0f, -3.4f, 0.6f, 0.3f, 0xe6e8ed)
                face(1.52f, 0f, 3.4f, 0.6f, 0.3f, 0xd98036)
                for (y in listOf(-3.5f, 3.5f)) face(2.02f, y, 0f, 0.22f, 0.55f, 0x915cb6)
            }
            LedKind.DATA -> {
                face(0.65f, 0f, 0f, 0.8f, 0.8f, 0x32174f)
                face(0.67f, 0f, 0f, 0.52f, 0.52f, 0xbb73ff)
            }
            LedKind.STRIP -> {
                val oldX = OpenGlHelper.lastBrightnessX
                val oldY = OpenGlHelper.lastBrightnessY
                val bend = arms.size != 2 || arms[0].inverse() != arms[1]
                for ((index, arm) in arms.withIndex()) {
                    glPushMatrix()
                    arm.glRotateOnX()
                    for (step in 0 until PIXELS / 2) {
                        val i = if (index == 0) PIXELS / 2 - 1 - step else PIXELS / 2 + step
                        val z = -step - 0.5f
                        val center = if (bend) z * 0.92f - 0.62f else z
                        face(0.64f, 0f, z, 0.94f, 0.5f, 0x222836)
                        for (edge in -1..1 step 2) {
                            face(0.65f, edge * 0.79f, center, 0.075f, 0.17f, 0xe7a454)
                        }
                        face(0.67f, 0f, center, 0.58f, 0.4f, 0xa2aebb)
                        if (pixels[i] != 0) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240f, 240f)
                        val tint = if (pixels[i] == 0) 0x465063 else pixels[i]
                        if (settings.diffuser) face(0.69f, 0f, z, 0.94f, 0.5f, tint)
                        else face(0.69f, 0f, center, 0.45f, 0.34f, tint)
                        if (pixels[i] != 0) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, oldX, oldY)
                    }
                    glPopMatrix()
                }
            }
        }
        glPopMatrix()
        glPopAttrib()
    }
}

private class ColorScreen(private val render: LedRender, private val rgb: Int, private val savedChannel: String) : GuiScreenEln() {
    private val options = render.settings.copy()
    private lateinit var channelField: GuiTextFieldEln
    private lateinit var wattsField: GuiTextFieldEln
    private lateinit var channels: List<GuiHorizontalTrackBar>
    private lateinit var brightness: GuiHorizontalTrackBar
    private lateinit var angle: GuiHorizontalTrackBar
    private lateinit var diffuser: GuiButtonEln
    private lateinit var beam: GuiButtonEln

    override fun newHelper() = GuiHelper(this, 304, 222)

    private fun slider(x: Int, y: Int, width: Int, range: IntRange, initial: Int) =
        GuiHorizontalTrackBar(x, y, width, 12, helper).also {
            it.setRange(range.first.toFloat(), range.last.toFloat())
            it.setStepIdMax(range.last - range.first)
            it.value = initial.toFloat()
            it.setObserver(this)
            add(it)
        }

    override fun initGui() {
        super.initGui()
        Keyboard.enableRepeatEvents(true)
        val current = if (::channelField.isInitialized) channelField.text else savedChannel
        val power = if (::wattsField.isInitialized) wattsField.text else options.watts.toString()
        val color = if (::channels.isInitialized) selectedColor() else rgb
        channels = List(3) { row ->
            slider(22, 27 + row * 18, 100, 0..255, color shr (16 - row * 8) and 255)
        }
        wattsField = newGuiTextField(11, 94, 65).apply {
            setMaxStringLength(12)
            setText(power)
            setComment(0, tr("Power per strip"))
        }
        brightness = slider(10, 124, 137, 0..100, options.brightness)
        diffuser = newGuiButton(107, 141, 41, "")
        beam = newGuiButton(107, 163, 41, "")
        angle = slider(10, 199, 137, 15..180, options.angle)
        channelField = newGuiTextField(163, 199, 130).apply {
            setMaxStringLength(CHANNEL_LIMIT)
            setText(current)
            setComment(0, tr("Specify the lamp supply channel"))
        }
    }

    private fun selectedColor() = channels.fold(0) { color, bar -> (color shl 8) or bar.value.toInt() }

    private fun enteredPower() = wattsField.text.replace(',', '.').toDoubleOrNull()
        ?.takeIf { it.isFinite() && it >= 0 }?.coerceAtMost(render.limit)

    override fun updateScreen() {
        channelField.updateCursorCounter()
        wattsField.updateCursorCounter()
    }

    override fun onGuiClosed() {
        channelField.isFocused = false
        wattsField.isFocused = false
        Keyboard.enableRepeatEvents(false)
        super.onGuiClosed()
    }

    override fun guiObjectEvent(obj: IGuiObject) {
        when (obj) {
            channelField -> render.clientSetString(SET_CHANNEL, channelField.text)
            wattsField -> {
                options.watts = enteredPower() ?: options.watts
                wattsField.setText(options.watts.toString())
                render.clientSetDouble(SET_WATTS, options.watts)
            }
            diffuser -> {
                options.diffuser = !options.diffuser
                render.clientSetInt(SET_DIFFUSER, if (options.diffuser) 1 else 0)
            }
            beam -> {
                options.beam = !options.beam
                render.clientSetInt(SET_BEAM, if (options.beam) 1 else 0)
            }
            brightness -> {
                options.brightness = brightness.value.toInt()
                render.clientSetInt(SET_DIMMER, options.brightness)
            }
            angle -> {
                options.angle = angle.value.toInt()
                render.clientSetInt(SET_ANGLE, options.angle)
            }
            else -> if (obj in channels) render.clientSetInt(SET_COLOR, selectedColor())
        }
    }

    override fun preDraw(f: Float, x: Int, y: Int) {
        channelField.setComment(1, when {
            channelField.text != render.channel -> "§6" + tr("Not applied")
            render.channelConnected -> "§2" + tr("Connected to %1$", render.channel)
            else -> "§4" + tr("Disconnected")
        })
        diffuser.displayString = if (options.diffuser) tr("On") else tr("Off")
        beam.displayString = if (options.beam) tr("On") else tr("Off")
        angle.setEnable(options.beam)
        angle.sliderDrawEnable = options.beam
        brightness.setComment(0, tr("%1$ %", brightness.value.toInt()))
        angle.setComment(0, tr("%1$°", angle.value.toInt()))
    }

    private fun right(edge: Int, y: Int, text: String) {
        drawString(edge - fontRendererObj.getStringWidth(text), y, text)
    }

    override fun postDraw(f: Float, x: Int, y: Int) {
        val color = selectedColor()
        helper.drawRect(153, 9, 154, 213, 0xff808080.toInt())
        helper.drawRect(154, 9, 155, 213, -1)
        drawString(10, 11, tr("LED color"))
        helper.drawRect(66, 8, 95, 22, 0xff555555.toInt())
        helper.drawRect(67, 9, 94, 21, color or -0x1000000)
        right(147, 11, "#%06X".format(color))
        channels.forEachIndexed { row, bar ->
            val y = 29 + row * 18
            helper.drawRect(10, y, 18, y + 8, -0x1000000 or (255 shl (16 - row * 8)))
            right(147, y, bar.value.toInt().toString())
        }
        drawString(10, 81, tr("Power per strip"))
        right(147, 96, tr("Max. %1$ W", render.limit))
        drawString(10, 112, tr("LED brightness"))
        right(147, 112, tr("%1$ %", brightness.value.toInt()))
        drawString(10, 147, tr("Diffuser"))
        drawString(10, 169, tr("Long range lighting"))
        drawString(10, 187, if (options.beam) 0x404040 else 0x808080, tr("Beam angle"))
        if (options.beam) right(147, 187, tr("%1$°", angle.value.toInt()))

        drawString(162, 11, tr("Electrical data"))
        val effective = if (render.plcActive) render.equivalent else equivalentStrips(null, color, render.strips)
        val preview = options.copy(watts = enteredPower() ?: options.watts, brightness = brightness.value.toInt())
        val expected = preview.power(effective)
        val actual = ledActualPower(render.settings.power(render.equivalent), render.voltage)
        fun metric(row: Int, title: String, value: String) {
            val yy = 27 + row * 24
            drawString(162, yy, title)
            right(294, yy + 10, value)
        }
        fun watts(value: Double) = tr("%1$ W", "%.2f".format(value))
        metric(0, tr("Connected strips"), render.strips.toString())
        metric(1, tr("Maximum power"), watts(preview.watts * render.strips))
        metric(2, tr("Expected power"), watts(expected))
        metric(3, tr("Expected current at %1$ V", LED_VOLTAGE.toInt()), tr("%1$ A", "%.2f".format(expected / LED_VOLTAGE)))
        metric(4, tr("Actual power"), watts(actual))
        metric(5, tr("Supply voltage"), tr("%1$ V", "%.2f".format(render.voltage)))
        drawString(162, 172, if (render.plcActive) tr("PLC control") else tr("Manual control"))
        drawString(162, 187, tr("Channel"))
    }
}
