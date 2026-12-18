package mods.eln.transparentnode

import org.lwjgl.opengl.GL11.*
import org.lwjgl.util.glu.Cylinder
import org.lwjgl.util.glu.Disk

internal fun drawBoiler(highVoltage: Boolean, item: Boolean) {
    glPushAttrib(GL_ENABLE_BIT or GL_CURRENT_BIT)
    glPushMatrix()
    glDisable(GL_TEXTURE_2D)
    glEnable(GL_NORMALIZE)
    if (item) {
        glScalef(.53f, .53f, .53f)
        glTranslatef(0f, -.5f, 0f)
    }
    val tube = Cylinder()
    val cap = Disk()
    val steel = 0x586472
    val dark = 0x263342
    val copper = 0xCB773F
    val accent = if (highVoltage) 0xC24127 else 0x2679AB
    fun part(x: Double, y: Double, z: Double, radius: Float, length: Float, color: Int,
             axis: Char = 'y', square: Boolean = false) {
        glPushMatrix()
        glTranslated(x, y, z)
        when (axis) {
            'y' -> glRotatef(-90f, 1f, 0f, 0f)
            'x' -> glRotatef(90f, 0f, 1f, 0f)
        }
        val sides = if (square) 4 else 32
        if (square) glRotatef(45f, 0f, 0f, 1f)
        glColor3ub((color shr 16).toByte(), (color shr 8).toByte(), color.toByte())
        tube.draw(radius, radius, length, sides, 1)
        glPushMatrix()
        glRotatef(180f, 1f, 0f, 0f)
        cap.draw(0f, radius, sides, 1)
        glPopMatrix()
        glTranslatef(0f, 0f, length)
        cap.draw(0f, radius, sides, 1)
        glPopMatrix()
    }
    part(0.0, -.5, 0.0, .59f, .09f, dark, square = true)
    part(0.0, -.41, 0.0, .39f, 1.65f, 0xDDDCD2)
    for (y in listOf(-.41, 1.19)) part(0.0, y, 0.0, .403f, .06f, steel)
    part(0.0, 1.12, 0.0, .395f, .045f, accent)
    part(0.0, 1.25, 0.0, .09f, .25f, steel)
    part(0.0, 1.44, 0.0, .15f, .06f, dark)
    part(.34, 0.0, 0.0, .09f, .16f, 0x287DBC, 'x')
    part(0.0, 0.0, -.5, .085f, 1f, copper, 'z')
    for (z in listOf(-.46, .4)) part(0.0, 0.0, z, .12f, .06f, steel, 'z')
    part(-.48, .68, 0.0, .27f, .18f, dark, 'x', true)
    part(-.49, .72, 0.0, .15f, .02f, steel, 'x', true)
    for (z in listOf(-.09, 0.0, .09)) part(-.5, .55, z, .027f, .02f, if (z == 0.0) 0x72D281 else accent, 'x')
    part(-.36, -.31, .19, .026f, 1.62f, copper)
    part(-.4, 1.33, .19, .09f, .08f, dark, 'x')
    part(-.41, 1.33, .19, .072f, .02f, 0xF4F2DE, 'x')
    part(-.422, 1.35, .19, .009f, .05f, dark)
    part(-.38, -.31, -.19, .075f, .35f, accent)
    part(-.48, 0.0, 0.0, .11f, .15f, dark, 'x')
    part(-.495, 0.0, 0.0, .085f, .02f, accent, 'x')
    part(-.5, 0.0, 0.0, .05f, .01f, copper, 'x')
    glPopMatrix()
    glPopAttrib()
}
