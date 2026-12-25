package mods.eln.sixnode.plc

import mods.eln.misc.LRDU
import mods.eln.misc.StaticGeometry
import mods.eln.misc.LRDUMask
import mods.eln.misc.withModelColor
import kotlin.math.hypot
import net.minecraft.client.renderer.OpenGlHelper
import org.lwjgl.opengl.GL11.*

/** Local units are sixteenths of a block. X points down, negative Z along the arm. */
internal object LedTubeRenderer {
    private val profile = arrayOf(
        -2f to -2f, 0f to -2f, 2f to -2f, 2f to 2f, 0f to 2f, -2f to 2f
    )
    private val normals = profile.mapIndexed { i, (x, y) ->
        val next = profile[(i + 1) % profile.size]
        val dx = next.first - x
        val dy = next.second - y
        val length = hypot(dx, dy)
        dy / length to -dx / length
    }

    private val housing = intArrayOf(0x929aa2, 0x838991, 0xa2a9af, 0x838991, 0x929aa2, 0xc3c8cc)

    private fun color(rgb: Int) {
        glColor3f((rgb shr 16 and 255) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f)
    }

    private fun surface(edge: Int, start: Float, end: Float) {
        val (nx, ny) = normals[edge]
        glNormal3f(nx, ny, 0f)
        val a = profile[edge]
        val b = profile[(edge + 1) % profile.size]
        glVertex3f(a.first, a.second, -start)
        glVertex3f(b.first, b.second, -start)
        glVertex3f(b.first, b.second, -end)
        glVertex3f(a.first, a.second, -end)
    }

    private fun shell(controller: Boolean, start: Float = 0f) = StaticGeometry {
        glBegin(GL_QUADS)
        for (edge in profile.indices) {
            if (!controller && edge in 1..3) continue
            color(housing[edge])
            surface(edge, start, if (controller) 7.55f else 8f)
            if (controller) {
                color(0x50565c)
                surface(edge, 7.55f, 8f)
            }
        }
        glEnd()
    }

    private val controllerShell = shell(true)
    private val tubeShell = shell(false)

    private val straightShell = shell(false, -8f)

    private fun lens(start: Float) = StaticGeometry {
        glBegin(GL_QUADS)
        for (edge in 1..3) surface(edge, start, 8f)
        glEnd()
    }

    private val diffuser = lens(0f)
    private val straightLens = lens(-8f)

    fun drawRun(axis: LRDU, length: Int, pixel: Int) = withModelColor {
        glDisable(GL_CULL_FACE)
        glDisable(GL_LIGHTING)
        glTranslatef(TUBE_RADIUS.toFloat(), 0f, 0f)
        axis.glRotateOnX()
        glTranslatef(0f, 0f, -.5f * (length - 1))
        glScalef(1 / 16f, 1 / 16f, length / 16f)
        drawStraight(pixel, OpenGlHelper.lastBrightnessX, OpenGlHelper.lastBrightnessY)
    }

    private fun drawStraight(pixel: Int, oldX: Float, oldY: Float) {
        straightShell.draw()
        if (pixel != 0) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240f, 240f)
        color(if (pixel == 0) 0xc7cdd0 else pixel)
        straightLens.draw()
        if (pixel != 0) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, oldX, oldY)
    }

    private fun pixelGeometry(step: Int, diffuse: Boolean) = StaticGeometry {
        val end = step + 1f
        val seam = if (diffuse) 0f else 0.06f
        glBegin(GL_QUADS)
        for (edge in 1..3) surface(edge, step.toFloat(), end - seam)
        if (!diffuse) {
            color(0x858d93)
            for (edge in 1..3) surface(edge, end - seam, end)
        }
        glEnd()
    }

    private val smooth = Array(PIXELS / 2) { pixelGeometry(it, true) }
    private val segmented = Array(PIXELS / 2) { pixelGeometry(it, false) }

    private fun drawPixels(index: Int, pixels: IntArray, diffuse: Boolean, oldX: Float, oldY: Float) {
        val half = PIXELS / 2
        val first = if (index == 0) half - 1 else half
        val direction = if (index == 0) -1 else 1
        val uniform = diffuse && (1 until half).all { pixels[first + direction * it] == pixels[first] }
        val geometry = if (diffuse) smooth else segmented
        var lit = false
        try {
            for (step in 0 until half) {
                val pixel = pixels[first + direction * step]
                if (lit != (pixel != 0)) {
                    lit = pixel != 0
                    OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
                        if (lit) 240f else oldX, if (lit) 240f else oldY)
                }
                color(if (lit) pixel else 0xc7cdd0)
                if (uniform) {
                    diffuser.draw()
                    break
                }
                geometry[step].draw()
            }
        } finally {
            if (lit) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, oldX, oldY)
        }
    }

    fun draw(arms: List<LRDU>, pixels: IntArray, controller: Boolean, diffuse: Boolean, links: LRDUMask) = withModelColor {
        val oldX = OpenGlHelper.lastBrightnessX
        val oldY = OpenGlHelper.lastBrightnessY
        glDisable(GL_CULL_FACE)
        glDisable(GL_LIGHTING)
        glTranslatef(TUBE_RADIUS.toFloat(), 0f, 0f)
        glScalef(1 / 16f, 1 / 16f, 1 / 16f)
        // A straight, connected strip needs no end caps or per-pixel boundaries.
        if (!controller && diffuse && arms.size == 2 && arms[0].inverse() == arms[1] &&
            links[arms[0]] && links[arms[1]] && pixels.all { it == pixels[0] }) {
            arms[0].glRotateOnX()
            drawStraight(pixels[0], oldX, oldY)
            return@withModelColor
        }
        for ((index, arm) in arms.withIndex()) {
            glPushMatrix()
            arm.glRotateOnX()
            (if (controller) controllerShell else tubeShell).draw()
            if (!controller) drawPixels(index, pixels, diffuse, oldX, oldY)
            if (!links[arm]) {
                color(0x757d84)
                glNormal3f(0f, 0f, -1f)
                glBegin(GL_POLYGON)
                for ((x, y) in profile) glVertex3f(x, y, -8f)
                glEnd()
            }
            glPopMatrix()
        }
    }
}
