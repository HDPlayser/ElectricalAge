package mods.eln.sixnode.lampsocket.objrender

import mods.eln.misc.LRDU
import mods.eln.misc.lampSurface
import mods.eln.misc.withModelColor
import mods.eln.sixnode.lampsocket.LampSocketDescriptor
import mods.eln.sixnode.lampsocket.LampSocketRender
import net.minecraftforge.client.IItemRenderer.ItemRenderType
import org.lwjgl.opengl.GL11.*

enum class Fixture : ILampSocketObjRender {
    SPOT, FLOOD, WALL, HIGH_BAY, RECESSED;

    override fun draw(descriptor: LampSocketDescriptor, type: ItemRenderType, distanceToPlayer: Double) {
        if (this == HIGH_BAY) {
            glRotated(180.0, 0.0, 0.0, 1.0)
            glScaled(0.5, 0.5, 0.5)
            glTranslated(0.0, -0.5, 0.0)
        }
        render(LRDU.Left, 0.0, 0)
    }

    override fun draw(render: LampSocketRender, distanceToPlayer: Double) {
        render(render.front!!, render.projectionRotationAngle, render.lightValue, render.surfaceTint)
    }

    // Local X points away from the support. Dimensions below are in sixteenths of a block.
    // Bind white just like the tube: KUDA samples the diffuse texture even for solid colors.
    private fun render(front: LRDU, angle: Double, light: Int, tint: Int? = null) = withModelColor {
        glDisable(GL_LIGHTING)
        glDisable(GL_CULL_FACE)
        glScaled(0.0625, 0.0625, 0.0625)
        if (this != WALL) front.glRotateOnX()
        val dark = 0x303743
        val steel = 0x909BA9
        val rim = 0xD4DBDE
        when (this) {
            RECESSED -> {
                // Stepped circular trim with a shallow inner lip, clear of the support face.
                for (i in 0..7) {
                    glPushMatrix()
                    glRotated(i * 22.5, 1.0, 0.0, 0.0)
                    box(dark, 0.06, 0.0, 0.0, 0.1, 5.2, 1.04)
                    box(steel, 0.13, 0.0, 0.0, 0.1, 4.9, 0.98)
                    box(dark, 0.18, 0.0, 0.0, 0.06, 3.9, 0.78)
                    for (edge in listOf(-2.2, 2.2)) {
                        box(rim, 0.22, edge, 0.0, 0.16, 0.46, 0.91)
                    }
                    glPopMatrix()
                }
                lenses(light, tint) {
                    box(it, 0.22, 0.0, 0.0, 0.04, 3.2, 1.6)
                    box(it, 0.22, 0.0, 0.0, 0.04, 2.6, 2.6)
                    box(it, 0.22, 0.0, 0.0, 0.04, 1.6, 3.2)
                }
            }
            SPOT, FLOOD -> {
                val width = if (this == SPOT) 5.0 else 12.0
                box(dark, 0.5, 0.0, 0.0, 1.0, 5.0, 6.0)
                box(steel, 1.3, 0.0, 0.0, 0.7, 1.5, width + 1)
                for (s in listOf(-1, 1)) {
                    box(steel, 3.6, 0.0, s * (width + 0.6) / 2, 5.0, 1.5, 0.5)
                    box(dark, 6.0, 0.0, s * (width + 1.4) / 2, 1.0, 1.0, 0.7)
                }
                glTranslated(6.0, 0.0, 0.0)
                glRotated(-angle, 0.0, 0.0, 1.0)
                if (this == SPOT) {
                    box(dark, -0.5, 0.0, 0.0, 4.5, 4.5, 4.5)
                    box(steel, 1.8, 0.0, 0.0, 1.0, 5.0, 5.0)
                    box(dark, 2.4, 0.0, 0.0, 0.6, 4.4, 4.4)
                    lenses(light, tint) { box(it, 2.7, 0.0, 0.0, 0.2, 3.6, 3.6) }
                } else {
                    box(dark, 0.0, 0.0, 0.0, 2.4, 7.5, width)
                    for (i in -4..4) box(steel, -1.5, 0.0, i.toDouble(), 0.8, 6.0, 0.4)
                    box(steel, 1.2, 0.0, 0.0, 0.3, 6.6, 11.0)
                    lenses(light, tint) {
                        for (y in -1..1) for (z in -2..2)
                            box(it, 1.4, y * 2.0, z * 2.1, 0.25, 1.7, 1.8)
                    }
                }
            }
            WALL -> {
                box(dark, 0.6, 0.0, 0.0, 1.2, 5.0, 4.0)
                box(steel, 2.5, 0.0, 0.0, 3.0, 6.0, 6.0)
                box(dark, 3.0, 0.0, 0.0, 3.0, 5.6, 6.4)
                lenses(light, tint) {
                    for (s in listOf(-1, 1)) box(it, 2.5, s * 3.0, 0.0, 2.6, 0.3, 5.5)
                }
            }
            HIGH_BAY -> {
                // Center the housing between the anchor and the adjacent ghost block.
                glTranslated(0.0, 8.0, 0.0)
                for (s in listOf(-1, 1)) {
                    val y = s * 13.8
                    box(dark, 0.3, y, 0.0, 0.6, 1.5, 1.5)
                    for (i in 0..3) {
                        val x = 1.4 + i * 1.9
                        for (edge in listOf(-0.4, 0.4)) {
                            box(steel, x, y + if (i % 2 == 0) edge else 0.0,
                                if (i % 2 == 1) edge else 0.0, 2.1, 0.19, 0.19)
                            box(steel, x + edge * 2.5, y, 0.0, 0.2,
                                if (i % 2 == 0) 1.0 else 0.2, if (i % 2 == 1) 1.0 else 0.2)
                        }
                    }
                }
                box(dark, 4.0, -13.0, 0.0, 8.0, 0.2, 0.2)
                box(steel, 8.6, 0.0, 0.0, 1.6, 30.6, 4.8)
                box(dark, 9.0, 0.0, 0.0, 1.0, 31.0, 5.5)
                box(rim, 9.6, 0.0, 0.0, 0.4, 31.5, 6.0)
                for (s in listOf(-1, 1)) box(steel, 9.9, 0.0, s * 1.4, 0.3, 30.8, 2.55)
                lenses(light, tint) {
                    for (row in listOf(-2.0, -0.8, 0.8, 2.0)) for (i in -13..13)
                        box(it, 10.1, i * 1.1, row, 0.2, 0.88, 0.93)
                }
            }
        }
    }

    private inline fun lenses(light: Int, tint: Int?, draw: (Int) -> Unit) {
        val on = if (this == RECESSED || tint != null) light > 0 else light >= LampSocketRender.MIN_LIGHT_ON_VALUE
        lampSurface(on) { draw(if (on) tint ?: 0xFFF9E6 else 0xBCC6CC) }
    }

    private fun box(rgb: Int, x: Double, y: Double, z: Double, dx: Double, dy: Double, dz: Double) {
        fun shade(f: Double) = glColor3d((rgb shr 16) * f / 255, (rgb shr 8 and 255) * f / 255, (rgb and 255) * f / 255)
        val a = x - dx / 2
        val b = x + dx / 2
        val c = y - dy / 2
        val d = y + dy / 2
        val e = z - dz / 2
        val h = z + dz / 2
        glBegin(GL_QUADS)
        shade(1.0)
        for (u in listOf(a, b)) {
            glVertex3d(u,c,e); glVertex3d(u,d,e); glVertex3d(u,d,h); glVertex3d(u,c,h)
        }
        shade(0.83)
        for (v in listOf(c, d)) {
            glVertex3d(a,v,e); glVertex3d(b,v,e); glVertex3d(b,v,h); glVertex3d(a,v,h)
        }
        shade(0.68)
        for (w in listOf(e, h)) {
            glVertex3d(a,c,w); glVertex3d(b,c,w); glVertex3d(b,d,w); glVertex3d(a,d,w)
        }
        glEnd()
    }
}
