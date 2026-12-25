package mods.eln.sixnode.plc

import mods.eln.Eln
import mods.eln.i18n.I18N.tr
import mods.eln.misc.UtilsClient
import net.minecraft.util.ResourceLocation
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.OpenGlHelper
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11.*
import kotlin.math.*

internal object FlatscreenRenderer {
    private val white = ResourceLocation("eln", "sprites/white.png")

    // KUDA samples the bound texture even on fixed-function solid-color quads.
    private fun solidColor() {
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit)
        glEnable(GL_TEXTURE_2D)
        UtilsClient.bindTexture(white)
        glTexCoord2f(.5f, .5f)
        glNormal3f(0f, 0f, 1f)
    }

    private val plane = BufferUtils.createDoubleBuffer(4)

    private fun clip(index: Int, x: Double, y: Double, offset: Double) {
        plane.clear()
        plane.put(x).put(y).put(0.0).put(offset)
        plane.flip()
        glClipPlane(GL_CLIP_PLANE0 + index, plane)
        glEnable(GL_CLIP_PLANE0 + index)
    }

    private val model by lazy { Eln.obj.getObj("IndustrialPanel") }
    private val housing by lazy { model?.getPart("main") }

    // SixNode local +X points out of the wall, -Z is screen right.
    // Fit the recessed glass of IndustrialPanel.obj to the active area. Clip
    // the housing on joined edges so neither bezels nor controls cross a seam.
    fun draw(tile: ScreenPanel, connections: Int) = render(tile) {
        glRotated(90.0, 0.0, 1.0, 0.0)
        glTranslated(-0.5, 0.5, 0.0)
        glScaled(1.0, -1.0, 1.0)
        val edges = PanelEdges(tile.column, tile.row, tile.size)
        val left = edges.left
        val right = edges.right
        val top = edges.top
        val bottom = edges.bottom
        clip(0, 1.0, 0.0, 0.0)
        clip(1, -1.0, 0.0, 1.0)
        clip(2, 0.0, 1.0, 0.0)
        clip(3, 0.0, -1.0, 1.0)
        if (edges.hasFrame) with(edges) {
            glPushMatrix()
            glTranslated((glassLeft + glassRight) / 2, glassTop, 0.0)
            glScaled((glassRight - glassLeft) / 0.70, (glassBottom - glassTop) / 0.55, 1.0)
            glTranslated(0.0, 0.334513, 0.0)
            glRotated(-90.0, 0.0, 1.0, 0.0)
            glRotated(90.0, 1.0, 0.0, 0.0)
            glScaled(1.0, 1.0, -1.0)
            glEnable(GL_TEXTURE_2D)
            glColor3f(1f, 1f, 1f)
            model?.bindTexture("IndustrialPanel.png")
            housing?.drawNoBind()
            glPopMatrix()
        }
        solidColor()
        glDisable(GL_CULL_FACE)
        glDisable(GL_LIGHTING)
        glTranslated(0.0, 0.0, PANEL_DEPTH)
        glColor3f(0.64f, 0.32f, 0.84f)
        if (left > 0 && connections and 1 != 0) rect(0.0, 0.475, 0.045, 0.525)
        if (right < 1 && connections and 2 != 0) rect(0.955, 0.475, 1.0, 0.525)
        if (bottom < 1 && connections and 4 != 0) rect(0.475, 0.955, 0.525, 1.0)
        if (top > 0 && connections and 8 != 0) rect(0.475, 0.0, 0.525, 0.045)
        // The metal lip reaches 0.07448. Keep the image just in front of it
        // so an oblique view cannot expose the lip of the neighboring module.
        glTranslated(left, top, 0.0)
        glScaled(right - left, bottom - top, 1.0)
    }

    private inline fun render(tile: ScreenPanel, position: () -> Unit) {
        val lightX = OpenGlHelper.lastBrightnessX
        val lightY = OpenGlHelper.lastBrightnessY
        glPushAttrib(GL_ENABLE_BIT or GL_CURRENT_BIT or GL_TRANSFORM_BIT or GL_TEXTURE_BIT or GL_DEPTH_BUFFER_BIT)
        glPushMatrix()
        try {
            position()
            glDisable(GL_LIGHTING)
            glDisable(GL_CULL_FACE)
            // Reserved near-fullbright pair identifies just the active glass in KUDA-ELN.
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 239f, 238f)
            glDepthFunc(GL_LEQUAL)
            glDepthMask(true)
            glColor3f(0f, 0f, 0f)
            rect(0.0, 0.0, 1.0, 1.0)
            glDepthMask(false)
            glTranslated(0.0, 0.0, .0005)
            if (!tile.conflict && tile.image == null) return
            clip(0, 1.0, 0.0, 0.0)
            clip(1, -1.0, 0.0, 1.0)
            clip(2, 0.0, 1.0, 0.0)
            clip(3, 0.0, -1.0, 1.0)
            glTranslated(-tile.column.toDouble(), -tile.row.toDouble(), 0.0)
            if (tile.conflict) {
                val message = tr("Multiple Inputs")
                val font = Minecraft.getMinecraft().fontRenderer
                val width = font.getStringWidth(message).coerceAtLeast(1)
                val factor = min(tile.size.width * 0.85 / width, tile.size.height * 0.6 / font.FONT_HEIGHT)
                glTranslated((tile.size.width - width * factor) / 2, (tile.size.height - font.FONT_HEIGHT * factor) / 2, 0.0)
                label(message, factor, 0xff6644)
                return
            }
            val image = tile.image ?: return
            glScaled(1.0 / image.scale, 1.0 / image.scale, 1.0)
            image.drawings.forEach(::draw)
        } finally {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lightX, lightY)
            glPopMatrix()
            glPopAttrib()
        }
    }

    private fun label(message: String, factor: Double, color: Int) {
        glScaled(factor, factor, 1.0)
        glEnable(GL_TEXTURE_2D)
        Minecraft.getMinecraft().fontRenderer.drawString(message, 0, 0, color or -0x1000000)
        solidColor()
    }

    private fun rect(x: Double, y: Double, u: Double, v: Double) {
        glBegin(GL_QUADS)
        glVertex2d(x, y)
        glVertex2d(u, y)
        glVertex2d(u, v)
        glVertex2d(x, v)
        glEnd()
    }

    private fun draw(d: Drawing) {
        glColor3ub((d.color shr 16).toByte(), (d.color shr 8).toByte(), d.color.toByte())
        val x = d.x.toDouble()
        val y = d.y.toDouble()
        val u = d.endX.toDouble()
        val v = d.endY.toDouble()
        val width = d.thickness.toDouble()
        when (d.type) {
            Primitive.Text -> {
                glPushMatrix()
                glTranslated(x, y, 0.0)
                label(d.text, width / Minecraft.getMinecraft().fontRenderer.FONT_HEIGHT, d.color)
                glPopMatrix()
            }
            Primitive.RectFilled -> rect(x, y, u, v)
            Primitive.Rect -> {
                val l = min(x, u)
                val r = max(x, u)
                val t = min(y, v)
                val b = max(y, v)
                if (min(r - l, b - t) <= width * 2) rect(l, t, r, b)
                else {
                    rect(l, t, r, t + width)
                    rect(l, b - width, r, b)
                    rect(l, t, l + width, b)
                    rect(r - width, t, r, b)
                }
            }
            Primitive.Line -> {
                glPushMatrix()
                glTranslated(x, y, 0.0)
                glRotated(Math.toDegrees(atan2(v - y, u - x)), 0.0, 0.0, 1.0)
                rect(0.0, -width / 2, max(1.0, hypot(u - x, v - y)), width / 2)
                glPopMatrix()
            }
        }
    }
}
