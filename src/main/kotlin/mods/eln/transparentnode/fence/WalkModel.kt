package mods.eln.transparentnode.fence

import mods.eln.misc.Direction
import mods.eln.misc.StaticGeometry
import mods.eln.misc.withModelColor
import mods.eln.node.transparent.TransparentNodeEntity
import org.lwjgl.opengl.GL11.*

private const val FRAME = 0x525E69
private const val STEEL = 0xA8B5BD
private const val EDGE = 0xD2DBDE

private fun rotateToX(dir: Direction) {
    val angle = when (dir) {
        Direction.XP -> 0f
        Direction.XN -> 180f
        Direction.ZP -> -90f
        else -> 90f
    }
    glRotatef(angle, 0f, 1f, 0f)
}

private val deck = StaticGeometry {
    for (p in listOf(-7.5, 7.5)) {
        box(0.0,1.0,p,16.0,2.0,1.0,FRAME)
        box(p,1.0,0.0,1.0,2.0,14.0,FRAME)
        box(0.0,1.92,p,16.0,.2,1.02,STEEL)
        box(p,1.92,0.0,1.02,.2,14.0,STEEL)
    }
    box(0.0,.9,0.0,.6,1.3,14.0,FRAME)
    glColor3f(.68f,.73f,.76f)
    glBegin(GL_QUADS)
    glNormal3f(0f,1f,0f)
    glTexCoord2f(.5f,.25f); glVertex3d(-7.0,1.98,-7.0)
    glTexCoord2f(.5f,7.25f); glVertex3d(-7.0,1.98,7.0)
    glTexCoord2f(14.5f,7.25f); glVertex3d(7.0,1.98,7.0)
    glTexCoord2f(14.5f,.25f); glVertex3d(7.0,1.98,-7.0)
    glEnd()
    glTexCoord2f(.5f,.5f)
}

private fun diagonal(y: Double, z: Double, thickness: Double, color: Int) {
    glPushMatrix()
    glTranslated(0.0,y,z)
    glRotated(45.0,0.0,0.0,1.0)
    box(0.0,0.0,0.0,22.627,thickness,.65,color)
    glPopMatrix()
}

private val stairs = StaticGeometry {
    for (i in 0..3) {
        val x = i*4 - 6.0
        val y = i*4 + 3.5
        box(x,y,0.0,4.0,1.0,15.0,STEEL)
        box(x-1.8,y,0.0,.45,1.06,15.05,EDGE)
        for (r in 0..2) box(x-1+r,y+.5,0.0,.22,.11,14.0,FRAME)
    }
    for (z in listOf(-7.5,7.5)) diagonal(8.5,z,1.7,FRAME)
}

// Local +X follows the rail, and the centre line sits on the local Z origin.
private fun railing(slope: Boolean) = StaticGeometry {
    for (x in listOf(-7.55,7.55)) {
        box(x,10.0 + if (slope) x+8 else 0.0,0.0,.7,16.6,.7,STEEL)
    }
    for (h in listOf(7.0,12.0,17.7)) {
        val size = if (h > 17) .72 else .42
        if (slope) diagonal(h+8,0.0,size,EDGE)
        else box(0.0,h,0.0,16.0,size,size,EDGE)
    }
    if (slope) diagonal(10.0,0.0,1.1,FRAME)
    else box(0.0,2.85,0.0,16.0,1.7,.55,FRAME)
}

private val flatRail = railing(false)
private val stairRail = railing(true)

private val posts = StaticGeometry {
    for (x in listOf(-7.0,7.0)) for (z in listOf(-7.0,7.0)) {
        box(x,8.0,z,1.35,16.0,1.35,FRAME)
        for (y in listOf(.35,15.65)) box(x,y,z,1.95,.7,1.95,STEEL)
    }
}

private val braces = StaticGeometry {
    for (z in listOf(-7.0,7.0)) {
        for (angle in listOf(-48.0,48.0)) {
            glPushMatrix()
            glTranslated(0.0,8.0,z + angle/180)
            glRotated(angle,0.0,0.0,1.0)
            box(0.0,0.0,0.0,20.5,.85,.5,STEEL)
            glPopMatrix()
        }
        box(0.0,8.0,z,1.5,1.5,.95,FRAME)
    }
}

internal fun drawWalk(view: WalkView, tile: TransparentNodeEntity?) = withModelColor({ gridTexture.glTextureId }) {
    drawWalkParts(view, tile)
}

internal fun drawWalkParts(view: WalkView, tile: TransparentNodeEntity?) {
    glDisable(GL_CULL_FACE)
    glEnable(GL_NORMALIZE)
    if (tile == null) {
        val scale = if (view.kind == WalkKind.STAIRS) .5f else .78f
        glScalef(scale,scale,scale)
        if (view.kind == WalkKind.STAIRS) glTranslatef(0f,-.5f,0f)
    }
    glTranslatef(0f,-.5f,0f)
    glScalef(.0625f,.0625f,.0625f)
    when (view.kind) {
        WalkKind.DECK -> deck.draw()
        WalkKind.STAIRS -> {
            glPushMatrix()
            rotateToX(view.up)
            stairs.draw()
            glPopMatrix()
        }
        WalkKind.SUPPORT -> {
            posts.draw()
            if (tile == null || tile.braced()) {
                rotateToX(view.up)
                braces.draw()
            }
            return
        }
    }
    for (side in horizontal) {
        if (tile == null && (side == Direction.XN || side == Direction.XP)) continue
        if (!view.rail(side, tile?.joined(view, side)?.walkView())) continue
        val d = side.toForge()
        glPushMatrix()
        glTranslated(7.5*d.offsetX,16.0*view.rise(side),7.5*d.offsetZ)
        if (view.sloped(side)) {
            rotateToX(view.up)
            stairRail.draw()
        } else {
            if (d.offsetX != 0) glRotatef(90f,0f,1f,0f)
            flatRail.draw()
        }
        glPopMatrix()
    }
}
