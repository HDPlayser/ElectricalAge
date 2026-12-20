package mods.eln.sixnode.plc

import mods.eln.misc.LRDU
import mods.eln.misc.LRDUMask
import net.minecraft.client.renderer.OpenGlHelper
import org.lwjgl.opengl.GL11.*

/** Local units are sixteenths of a block. X points down, negative Z along the arm. */
internal object LedTubeRenderer {
    private val profile = arrayOf(
        -2f to -1.65f, -1.65f to -2f, -0.25f to -2f, 0f to -1.9f,
        1.45f to -1.9f, 2f to -1.35f, 2f to 1.35f, 1.45f to 1.9f,
        0f to 1.9f, -0.25f to 2f, -1.65f to 2f, -2f to 1.65f
    )
    private val housing = intArrayOf(0xb8bdc2, 0x929aa2, 0x535b63, 0x838991, 0x939ba2, 0xa2a9af,
        0x939ba2, 0x838991, 0x535b63, 0x929aa2, 0xb8bdc2, 0xc3c8cc)

    private fun color(rgb: Int) {
        glColor3f((rgb shr 16 and 255) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f)
    }

    private fun surface(edge: Int, start: Float, end: Float) {
        val a = profile[edge]
        val b = profile[(edge + 1) % profile.size]
        glVertex3f(a.first, a.second, -start)
        glVertex3f(b.first, b.second, -start)
        glVertex3f(b.first, b.second, -end)
        glVertex3f(a.first, a.second, -end)
    }

    fun draw(arms: List<LRDU>, pixels: IntArray, controller: Boolean, diffuse: Boolean, links: LRDUMask) {
        val oldX = OpenGlHelper.lastBrightnessX
        val oldY = OpenGlHelper.lastBrightnessY
        glPushAttrib(GL_ENABLE_BIT or GL_CURRENT_BIT)
        glDisable(GL_CULL_FACE)
        glDisable(GL_TEXTURE_2D)
        glDisable(GL_LIGHTING)
        glPushMatrix()
        glTranslatef(TUBE_RADIUS.toFloat(), 0f, 0f)
        glScalef(1 / 16f, 1 / 16f, 1 / 16f)
        for ((index, arm) in arms.withIndex()) {
            glPushMatrix()
            arm.glRotateOnX()
            glBegin(GL_QUADS)
            for (edge in profile.indices) {
                if (!controller && edge in 3..7) continue
                color(housing[edge])
                surface(edge, 0f, if (controller) 7.55f else 8f)
                if (controller) {
                    color(0x50565c)
                    surface(edge, 7.55f, 8f)
                }
            }
            glEnd()
            if (!controller) {
                for (step in 0 until PIXELS / 2) {
                    val pixel = pixels[if (index == 0) PIXELS / 2 - 1 - step else PIXELS / 2 + step]
                    if (pixel != 0) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240f, 240f)
                    glBegin(GL_QUADS)
                    color(if (pixel == 0) 0xc7cdd0 else pixel)
                    val seam = if (diffuse) 0f else 0.06f
                    for (edge in 3..7) surface(edge, step.toFloat(), step + 1f - seam)
                    if (!diffuse) {
                        color(0x858d93)
                        for (edge in 3..7) surface(edge, step + 1f - seam, step + 1f)
                    }
                    glEnd()
                    if (pixel != 0) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, oldX, oldY)
                }
            }
            if (!links[arm]) {
                color(0x757d84)
                glBegin(GL_POLYGON)
                for ((x, y) in profile) glVertex3f(x, y, -8f)
                glEnd()
            }
            glPopMatrix()
        }
        glPopMatrix()
        glPopAttrib()
    }
}
