package mods.eln.sixnode.plc

import mods.eln.Eln
import mods.eln.i18n.I18N.tr
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.node.six.*
import net.minecraft.client.gui.GuiScreen
import net.minecraft.client.gui.GuiTextField
import org.lwjgl.input.Keyboard
import net.minecraft.client.renderer.OpenGlHelper
import net.minecraft.entity.player.EntityPlayer
import org.lwjgl.opengl.GL11.*
import java.io.DataInputStream

class LedRender(tile: SixNodeEntity, side: Direction, descriptor: SixNodeDescriptor) :
    SixNodeElementRender(tile, side, descriptor) {
    private val led = descriptor as LedDescriptor
    private val panel = if (led.kind == LedKind.SCREEN) ScreenPanel() else null
    private var input = LRDU.Left
    private var output = LRDU.Right
    private val pixels = IntArray(PIXELS)
    private var color = 0xffffff
    private var channel = ""

    override fun publishUnserialize(stream: DataInputStream) {
        super.publishUnserialize(stream)
        panel?.read(stream)
        if (led.kind == LedKind.CONTROLLER) {
            color = stream.readInt()
            channel = stream.readUTF()
        }
        if (led.kind == LedKind.STRIP) {
            input = LRDU.fromInt(stream.readUnsignedByte())
            output = LRDU.fromInt(stream.readUnsignedByte())
            for (i in pixels.indices) pixels[i] = stream.readInt()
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

    override fun drawCableAuto() = panel == null

    override fun draw() {
        super.draw()
        if (panel != null) {
            FlatscreenRenderer.draw(panel, connectedSide.mask)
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
                for (i in pixels.indices) {
                    glPushMatrix()
                    (if (i < 8) input else output).glRotateOnX()
                    val bend = input.inverse() != output
                    val z = -kotlin.math.abs(i - 7.5f)
                    val center = if (bend) z * 0.92f - 0.62f else z
                    face(0.64f, 0f, z, 0.94f, 0.5f, 0x222836)
                    for (edge in -1..1 step 2) {
                        face(0.65f, edge * 0.79f, center, 0.075f, 0.17f, 0xe7a454)
                    }
                    face(0.67f, 0f, center, 0.58f, 0.4f, 0xa2aebb)
                    if (pixels[i] != 0) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240f, 240f)
                    face(0.69f, 0f, center, 0.45f, 0.34f, if (pixels[i] == 0) 0x465063 else pixels[i])
                    if (pixels[i] != 0) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, oldX, oldY)
                    glPopMatrix()
                }
            }
        }
        glPopMatrix()
        glPopAttrib()
    }
}

private class ColorScreen(private val render: LedRender, private var rgb: Int, private var savedChannel: String) : GuiScreen() {
    private val left get() = width / 2 - 80
    private val top get() = height / 2 - 42
    private var drag = -1

    private lateinit var channelField: GuiTextField

    override fun initGui() {
        super.initGui()
        Keyboard.enableRepeatEvents(true)
        val current = if (::channelField.isInitialized) channelField.text else savedChannel
        channelField = GuiTextField(fontRendererObj, left, top + 81, 160, 16).apply {
            setMaxStringLength(CHANNEL_LIMIT)
            text = current
        }
    }

    private fun saveChannel() {
        if (channelField.text == savedChannel) return
        savedChannel = channelField.text
        render.clientSetString(SET_CHANNEL, savedChannel)
    }

    override fun updateScreen() = channelField.updateCursorCounter()

    override fun keyTyped(c: Char, key: Int) {
        if (channelField.isFocused && (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER)) {
            saveChannel()
            channelField.isFocused = false
        } else if (!channelField.textboxKeyTyped(c, key)) {
            super.keyTyped(c, key)
        }
    }

    override fun onGuiClosed() {
        saveChannel()
        Keyboard.enableRepeatEvents(false)
        super.onGuiClosed()
    }

    override fun doesGuiPauseGame() = false
    override fun drawScreen(x: Int, y: Int, partial: Float) {
        drawDefaultBackground()
        drawRect(left - 14, top - 32, left + 174, top + 109, 0xff15202d.toInt())
        fontRendererObj.drawString(tr("Channel"), left, top + 69, 0xffffff)
        channelField.drawTextBox()
        drawRect(left, top - 21, left + 26, top - 7, rgb or -0x1000000)
        fontRendererObj.drawString(tr("LED color"), left + 32, top - 18, 0xffffff)
        fontRendererObj.drawString("#%06X".format(rgb), left + 116, top - 18, 0xffffff)
        for (row in 0..2) {
            val shift = 16 - row * 8
            val v = rgb shr shift and 255
            val yy = top + row * 22
            for (i in 0..127) {
                drawRect(left + i, yy, left + i + 1, yy + 14, -0x1000000 or ((i * 255 / 127) shl shift))
            }
            val xx = left + v / 2
            drawRect(xx, yy - 1, xx + 2, yy + 15, -1)
            fontRendererObj.drawString(v.toString(), left + 136, yy + 3, 0xffffff)
        }
    }

    override fun mouseClicked(x: Int, y: Int, button: Int) {
        channelField.mouseClicked(x, y, button)
        if (!channelField.isFocused) saveChannel()
        if (button == 0 && x - left in 0..127 && y - top in 0..57 && (y - top) % 22 < 14) {
            drag = (y - top) / 22
            change(x)
        }
    }

    private fun change(x: Int) {
        if (drag < 0) return
        val shift = 16 - drag * 8
        val value = (x - left).coerceIn(0, 127) * 255 / 127
        rgb = (rgb and (255 shl shift).inv()) or (value shl shift)
    }

    override fun mouseClickMove(x: Int, y: Int, button: Int, elapsed: Long) = change(x)
    override fun mouseMovedOrUp(x: Int, y: Int, button: Int) {
        if (drag >= 0) render.clientSetInt(SET_COLOR, rgb)
        drag = -1
    }
}
