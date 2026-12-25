package mods.eln.transparentnode

import mods.eln.misc.withModelColor
import org.lwjgl.opengl.GL11.*

internal fun drawPump(item: Boolean) = withModelColor {
    glEnable(GL_NORMALIZE)
    if (item) {
        glScalef(.36f, .36f, .36f)
        glTranslatef(0f, -.5f, 0f)
    }
    pumpGeometry.draw()
}

private val pumpGeometry = machineGeometry {
    val steel = 0x586472
    val dark = 0x263342
    val copper = 0xCB773F
    val accent = 0x2679AB
    val yellow = 0xECB526
    val orange = 0xDF6025
    for (x in listOf(-.39, .39)) {
        box(x, -.41, 0.0, .19, .18, 2.98, dark)
        box(x, -.31, 0.0, .2, .04, 2.98, steel)
        for (z in listOf(-.67, .67)) {
            box(x, .42, z, .074, 1.44, .074, yellow)
            box(x, -.26, z, .14, .06, .16, steel)
        }
        box(x, 1.14, 0.0, .1, .1, 1.53, yellow)
    }
    for (z in listOf(-.67, .67)) {
        box(0.0, 1.14, z, .8, .1, .1, yellow)
        box(0.0, .36, z, .78, .05, .06, yellow)
    }
    part(0.0, 1.31, -.66, .13f, 1.32f, 0x247967, 'z')
    for (z in listOf(-.56, -.31, .26, .51)) part(0.0, 1.31, z, .18f, .05f, orange, 'z')
    for (z in listOf(-.38, .38)) {
        part(0.0, .52, z, .012f, .79f, dark)
        box(0.0, .5, z, .08, .08, .12, yellow)
    }
    box(0.0, .46, 0.0, .07, .06, .82, steel)
    part(0.0, -.49, 0.0, .215f, .94f, dark)
    for (y in listOf(-.46, -.28, .22, .39)) part(0.0, y, 0.0, .25f, .045f, steel)
    for (sign in listOf(-1.0, 1.0)) {
        box(sign * .23, -.35, 0.0, .03, .14, .06, steel)
        box(0.0, -.35, sign * .23, .06, .14, .03, steel)
    }
    box(0.0, -.25, 1.1, .81, .1, .74, dark)
    box(0.0, .08, 1.1, .74, .59, .7, orange)
    box(-.38, .19, 1.1, .03, .19, .39, dark)
    box(-.399, .19, 1.1, .012, .13, .33, 0x73B8BE)
    for (i in 0..3) box(-.38, -.13 + i * .05, 1.1, .03, .02, .38, steel)
    box(-.345, -.44, 0.0, .30, .12, .25, dark)
    box(-.493, -.47, 0.0, .014, .06, .185, copper)
    part(.16, 0.0, 0.0, .105f, .33f, steel, 'x')
    part(.43, 0.0, 0.0, .15f, .07f, accent, 'x')
    part(.49, 0.0, 0.0, .09f, .011f, dark, 'x')
}
