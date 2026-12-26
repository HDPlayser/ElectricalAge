package mods.eln.transparentnode.fence

import mods.eln.misc.Direction
import mods.eln.misc.withModelColor
import mods.eln.misc.StaticGeometry
import mods.eln.node.transparent.TransparentNodeEntity
import mods.eln.sixnode.plc.PlcMonitor
import net.minecraft.client.renderer.OpenGlHelper
import net.minecraft.client.renderer.texture.DynamicTexture
import org.lwjgl.opengl.GL11.*
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private const val DARK = 0x222930
private const val YELLOW = 0xFFCE19

private fun color(rgb: Int) = glColor3ub((rgb shr 16).toByte(), (rgb shr 8).toByte(), rgb.toByte())

// Coordinates in sixteenths of a block, measured from the base centre.
internal fun box(x: Double, y: Double, z: Double, width: Double, height: Double, depth: Double, rgb: Int? = null) {
    val l = x - width/2
    val r = x + width/2
    val b = y - height/2
    val t = y + height/2
    val n = z - depth/2
    val f = z + depth/2
    if (rgb != null) color(rgb)
    glBegin(GL_QUADS)
    glNormal3f(0f,0f,1f)
    glVertex3d(l,b,f); glVertex3d(r,b,f); glVertex3d(r,t,f); glVertex3d(l,t,f)
    glNormal3f(0f,0f,-1f)
    glVertex3d(r,b,n); glVertex3d(l,b,n); glVertex3d(l,t,n); glVertex3d(r,t,n)
    glNormal3f(1f,0f,0f)
    glVertex3d(r,b,f); glVertex3d(r,b,n); glVertex3d(r,t,n); glVertex3d(r,t,f)
    glNormal3f(-1f,0f,0f)
    glVertex3d(l,b,n); glVertex3d(l,b,f); glVertex3d(l,t,f); glVertex3d(l,t,n)
    glNormal3f(0f,1f,0f)
    glVertex3d(l,t,f); glVertex3d(r,t,f); glVertex3d(r,t,n); glVertex3d(l,t,n)
    glNormal3f(0f,-1f,0f)
    glVertex3d(l,b,n); glVertex3d(r,b,n); glVertex3d(r,b,f); glVertex3d(l,b,f)
    glEnd()
}

private fun bolt(x: Double, y: Double, z: Double, scale: Double, rgb: Int) {
    glPushMatrix()
    glTranslated(x,y,z)
    glScaled(scale,scale,scale)
    color(rgb)
    glBegin(GL_TRIANGLES)
    glNormal3f(0f, 0f, if (z < 0) -1f else 1f)
    glVertex2d(-.12,1.0); glVertex2d(.5,1.0); glVertex2d(-.54,-.14)
    glVertex2d(-.54,-.14); glVertex2d(.54,.14); glVertex2d(-.12,.34)
    glVertex2d(.54,.14); glVertex2d(-.18,.1); glVertex2d(-.45,-1.0)
    glEnd()
    glPopMatrix()
}

// Triangulated arrow, in the reference sign's 600 x 520 coordinate system.
private val flash = intArrayOf(290,168, 340,168, 281,300, 361,256, 317,420, 338,407,
    294,470, 282,396, 298,417, 313,303, 239,342)
private val core = intArrayOf(295,175, 329,175, 266,316, 350,270, 308,434, 315,430,
    298,451, 294,422, 302,434, 322,291, 250,328)
private val flashTriangles = intArrayOf(0,1,2, 0,2,10, 10,2,9, 2,3,9, 3,4,9, 4,8,9, 7,8,6, 8,4,6, 4,5,6)

private fun drawFlash(points: IntArray, depth: Double, rgb: Int) {
    color(rgb)
    glBegin(GL_TRIANGLES)
    for (i in flashTriangles) glVertex3d(points[i*2].toDouble(), points[i*2+1].toDouble(), depth)
    glEnd()
}

private fun signFaces(highlight: Boolean) = StaticGeometry {
    for (side in 0..1) {
        glPushMatrix()
        glRotatef(180f * side, 0f, 1f, 0f)
        glScaled(.0065, -.0065, 1.0)
        glTranslated(-300.0, -260.0, 0.0)
        glNormal3f(0f, 0f, 1f)
        if (highlight) {
            drawFlash(core, .25, 0xFFFFDB)
        } else {
            glBegin(GL_TRIANGLES)
            color(0x080808)
            glVertex3d(300.0,0.0,.19)
            glVertex3d(0.0,520.0,.19)
            glVertex3d(600.0,520.0,.19)
            color(0xFFC313)
            glVertex3d(300.0,50.0,.21)
            glVertex3d(44.0,491.0,.21)
            glVertex3d(556.0,491.0,.21)
            glEnd()
            drawFlash(flash,.23,0x050505)
        }
        glPopMatrix()
    }
}

private val sign = signFaces(false)
private val glow = signFaces(true)

private fun warningSign(x: Double, live: Boolean) {
    glPushAttrib(GL_ENABLE_BIT)
    glPushMatrix()
    glTranslated(x, 1.62 * 16.0, 0.0)
    glDisable(GL_LIGHTING)
    sign.draw()
    if (live) {
        val oldX = OpenGlHelper.lastBrightnessX
        val oldY = OpenGlHelper.lastBrightnessY
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240f, 240f)
        glow.draw()
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, oldX, oldY)
    }
    glPopMatrix()
    glPopAttrib()
}

// A repeat spans one model unit horizontally and four vertically. The center
// texel is solid white, so posts and signs can use the same binding as the mesh.
internal fun fenceGridPixels() = IntArray(16 * 64) { index ->
    val x = index % 16
    val y = index / 16
    if (x in 7..8 || y in 14..17) -1 else 0x00ffffff
}

internal val gridTexture by lazy {
    DynamicTexture(16, 64).apply {
        fenceGridPixels().copyInto(textureData)
        updateDynamicTexture()
        glBindTexture(GL_TEXTURE_2D, glTextureId)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
    }
}

private val panels = mutableMapOf<Int, StaticGeometry>()

private fun mesh(x: Double, width: Double, height: Double, metal: Int) {
    val key = width.toInt() * 64 + height.toInt()
    val panel = panels.getOrPut(key) {
        StaticGeometry {
            val r = width / 2
            val v = (height - .5) / 4
            glBegin(GL_QUADS)
            glNormal3f(0f, 0f, 1f)
            glTexCoord2d(.5, .125); glVertex3d(-r, .5, 0.0)
            glTexCoord2d(width+.5, .125); glVertex3d(r, .5, 0.0)
            glTexCoord2d(width+.5, v); glVertex3d(r, height-.5, 0.0)
            glTexCoord2d(.5, v); glVertex3d(-r, height-.5, 0.0)
            glEnd()
            glTexCoord2f(.5f, .5f)
            box(0.0, height-.6, 0.0, width, .34, .4)
        }
    }
    color(metal)
    glPushMatrix()
    glTranslated(x, 0.0, 0.0)
    panel.draw()
    glPopMatrix()
}

private fun orient(front: Direction) {
    glRotatef(when (front) {
        Direction.XP -> 90f
        Direction.XN -> -90f
        Direction.ZN -> 180f
        else -> 0f
    }, 0f, 1f, 0f)
}

private fun door(view: FenceView, metal: Int, angle: Float) {
    orient(view.front)
    for (x in listOf(-7.2, 7.2)) box(x,16.0,0.0,1.6,32.0,1.9,metal)
    for (y in listOf(4.0, 27.0)) box(-6.4,y,-.55,.65,2.0,.65,DARK)
    glPushMatrix()
    glTranslated(-6.4,0.0,-.55)
    glRotatef(angle,0f,1f,0f)
    glTranslated(6.4,0.0,.55)
    mesh(0.0,12.0,31.0,metal)
    for (x in listOf(-5.95,5.95)) box(x,15.8,0.0,.8,30.8,1.0,metal)
    for (y in listOf(.8,30.8)) box(0.0,y,0.0,12.0,.8,1.0,metal)
    box(5.1,15.0,0.0,2.1,.55,2.2,DARK)
    glPopMatrix()
    box(-7.2,2.0,1.5,1.6,3.2,1.2,0xDDDDE0)
    box(-7.2,1.6,2.2,1.0,.9,.3,DARK)
    if (view.connected) {
        box(-7.2,1.2,3.2,.45,.45,2.0,DARK)
        box(-3.6,.6,4.0,7.65,.45,.45,DARK)
        box(0.0,.6,6.0,.45,.45,4.2,DARK)
    }
    box(-7.2,22.0,0.0,1.7,4.0,2.2,DARK)
    glDisable(GL_LIGHTING)
    box(-7.2,23.0,0.0,1.05,.8,2.3,if (view.locked) 0xFF3232 else 0x40FC65)
    for (z in listOf(-1.13,1.13)) bolt(-7.2,21.2,z,.86,if (view.volts > 0) YELLOW else 0x55585B)
}

private fun FenceView.metalColor() = PlcMonitor.colors.getOrNull(paint) ?: 0x939CA4

private const val LEAN_ANGLE = 32f
private val insulators = doubleArrayOf(2.5, 6.0)
private val tilt = Math.toRadians(LEAN_ANGLE.toDouble())
private val wireOffsets = insulators.map { it * sin(tilt) + 1.42 * cos(tilt) }
private val wireHeights = insulators.map { it * cos(tilt) - 1.42 * sin(tilt) - .5 }

private fun wire(a: WirePoint, b: WirePoint, y: Double) {
    val dx = b.x - a.x
    val dz = b.z - a.z
    glPushMatrix()
    glTranslated((a.x + b.x) / 2, y, (a.z + b.z) / 2)
    glRotated(Math.toDegrees(atan2(-dz, dx)), 0.0, 1.0, 0.0)
    box(0.0, 0.0, 0.0, hypot(dx, dz) + .04, .23, .23, 0xC8D1D8)
    glPopMatrix()
}

// The colored post and bracket precede the dark base and insulators so a single
// list can inherit any paint color. Wire ends still follow neighboring posts.
private data class Post(val height: Double, val lean: Direction?)
private val posts = mutableMapOf<Post, StaticGeometry>()

private fun post(height: Double, lean: Direction?, metal: Int) {
    color(metal)
    posts.getOrPut(Post(height, lean)) {
        StaticGeometry {
            box(0.0,height/2,0.0,1.6,height,1.6)
            if (lean != null) {
                glPushMatrix()
                orient(lean)
                glTranslated(0.0,height-.5,0.0)
                glRotatef(LEAN_ANGLE,1f,0f,0f)
                box(0.0,3.4,0.0,1.4,6.9,1.4)
                for (y in insulators) box(0.0,y,.84,1.0,.92,1.0,DARK)
                glPopMatrix()
            }
            box(0.0,.5,0.0,2.0,1.0,2.0,DARK)
        }
    }.draw()
}

private data class WireRun(val lean: Direction, val side: Direction, val neighborLean: Direction?)
private val runs = mutableMapOf<WireRun, StaticGeometry>()

private fun fenceTop(tile: TransparentNodeEntity?, view: FenceView, sides: List<Direction>, h: Double) {
    glPushMatrix()
    glTranslated(0.0,h,0.0)
    for (side in sides) {
        val neighbor = tile?.adjoiningFence(side)
        val key = WireRun(view.lean, side, neighbor?.takeIf { it.kind == FenceKind.ELECTRIC }?.lean)
        runs.getOrPut(key) {
            // Capture endpoints only. Never keep a reference to a world or mutable fence.
            val segments = wireOffsets.map { offset ->
                val start = view.anchor(offset)
                start to start.wireEnd(side, neighbor, offset)
            }
            StaticGeometry {
                segments.forEachIndexed { i, (start, end) -> wire(start, end, wireHeights[i]) }
            }
        }.draw()
    }
    glPopMatrix()
}

private fun header(tile: TransparentNodeEntity, view: FenceView) {
    // The fixed header follows its neighbors independently of the door hinge.
    val axis = if (view.front == Direction.XN || view.front == Direction.XP) Direction.XP else Direction.ZP
    val left = tile.adjoiningFence(axis.left())
    val right = tile.adjoiningFence(axis.right())
    if (left == null && right == null) return
    glPushMatrix()
    orient(axis)
    glTranslated(0.0,32.0,0.0)
    for (sign in listOf(-1.0,1.0)) {
        val panel = (if (sign < 0) left else right) ?: left ?: right ?: continue
        val metal = panel.metalColor()
        val electric = panel.kind == FenceKind.ELECTRIC
        val h = if (electric) 10.0 else 16.0
        val x = sign * 4
        mesh(x,8.0,h,metal)
        box(sign*7.2,h/2,0.0,1.6,h,1.6,metal)
        box(x,.2,0.0,8.0,.4,.45,metal)
    }
    glPopMatrix()
    val a = left ?: right ?: return
    val b = right ?: a
    for (i in wireOffsets.indices) {
        val start = a.anchor(wireOffsets[i]).edge(axis.left())
        val end = b.anchor(wireOffsets[i]).edge(axis.right())
        val middle = start.midpoint(end)
        if (a.kind == FenceKind.ELECTRIC) wire(start, middle, 42.0 + wireHeights[i])
        if (b.kind == FenceKind.ELECTRIC) wire(middle, end, 42.0 + wireHeights[i])
    }
}

internal fun drawFence(view: FenceView, tile: TransparentNodeEntity?, angle: Float = 0f) = withModelColor({ gridTexture.glTextureId }) {
    drawFenceParts(view, tile, angle)
}

internal fun drawFenceParts(view: FenceView, tile: TransparentNodeEntity?, angle: Float) {
    glDisable(GL_CULL_FACE)
    glEnable(GL_NORMALIZE)
    if (tile == null) {
        val scale = if (view.door) .48f else .32f
        glScalef(scale,scale,scale)
        glTranslatef(0f,if (view.door) -.5f else -1f,0f)
    }
    glTranslatef(0f,-.5f,0f)
    glScalef(.0625f,.0625f,.0625f)
    val metal = view.metalColor()
    if (view.door) {
        if (tile != null && tile.hasFenceTop()) header(tile, view)
        door(view,metal,angle)
    } else {
        val electric = view.kind == FenceKind.ELECTRIC
        val height = if (tile == null || tile.hasFenceTop()) 48.0 else 32.0
        val h = if (electric) height - 6.0 else height
        post(h, if (electric) view.lean else null, metal)
        val sides = arms(tile,view)
        forDeckCorners(tile, view, sides) { corner ->
            glPushMatrix()
            glRotatef(corner.angle, 0f, 1f, 0f)
            mesh(5.65, 11.3, h, metal)
            box(11.0, h/2, 0.0, 1.0, h, 1.0, metal)
            glPopMatrix()
        }
        if (electric) fenceTop(tile, view, sides, h)
        for (axis in listOf(Direction.ZP, Direction.XP)) {
            val left = axis.left() in sides
            val right = axis.right() in sides
            if (!left && !right) continue
            glPushMatrix()
            orient(axis)
            val width = if (left && right) 16.0 else 8.0
            val x = if (left && right) 0.0 else if (left) -4.0 else 4.0
            mesh(x,width,h,metal)
            if (electric) {
                if (left) signOffset(false, tile?.adjoiningFence(axis.left())?.kind)?.let {
                    warningSign(it, view.railLive)
                }
                if (right) signOffset(true, tile?.adjoiningFence(axis.right())?.kind)?.let {
                    warningSign(it, view.railLive)
                }
            }
            glPopMatrix()
        }
    }
}
