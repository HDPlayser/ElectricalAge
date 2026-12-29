package mods.eln.transparentnode

import mods.eln.misc.UtilsClient
import mods.eln.node.transparent.TransparentNodeEntity
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.ActiveRenderInfo
import net.minecraft.client.renderer.Tessellator
import net.minecraft.util.ResourceLocation
import org.lwjgl.opengl.GL11.*
import kotlin.math.*

private val particleAtlas = ResourceLocation("textures/particle/particles.png")

// Retain a short, fading trail of collision-clipped paths without spawning world entities.
internal class SprayMist {
    private class Frame {
        var time = -1L
        var size = 0
        var data = DoubleArray(0)

        fun segment(x: Double, y: Double, z: Double, dx: Double, dy: Double, dz: Double, width: Double) {
            if (size + 7 > data.size) data = data.copyOf(max(448, data.size * 2))
            data[size++] = x
            data[size++] = y
            data[size++] = z
            data[size++] = dx
            data[size++] = dy
            data[size++] = dz
            data[size++] = width
        }
    }

    private val frames = Array(5) { Frame() }

    fun clear() { frames.forEach { it.size = 0 } }

    fun sample(tile: TransparentNodeEntity, settings: SpraySettings, kind: Sprayer, tick: Long, fraction: Double) {
        val frame = frames[(tick % frames.size).toInt()]
        frame.time = tick
        frame.size = 0
        val x = tile.xCoord
        val y = tile.yCoord
        val z = tile.zCoord
        settings.jets(kind,tick,fraction) { jet ->
            traceJet(tile.worldObj,x,y,z,jet,kind == Sprayer.CEILING) { a,b,_ ->
                val px = a.xCoord-x-.5
                val py = a.yCoord-y-.5
                val pz = a.zCoord-z-.5
                val distance = sqrt(px*px + pz*pz + (py-jet.y)*(py-jet.y))
                val width = when (kind) {
                    Sprayer.POPUP -> min(.64, .04 + .12*distance)
                    Sprayer.IMPACT -> min(.19, .035 + .025*distance)
                    else -> min(.4, .045 + .09*distance)
                }
                frame.segment(px,py,pz,b.xCoord-a.xCoord,b.yCoord-a.yCoord,b.zCoord-a.zCoord,width)
            }
        }
    }

    fun draw(tile: TransparentNodeEntity, tick: Long, kind: Sprayer) {
        val mc = Minecraft.getMinecraft()
        val distance = mc.renderViewEntity.getDistanceSq(tile.xCoord+.5,tile.yCoord+.5,tile.zCoord+.5)
        val lifetime = when {
            mc.gameSettings.particleSetting == 2 || distance > 1024 -> 1
            kind == Sprayer.IMPACT -> 2
            mc.gameSettings.particleSetting == 1 || distance > 256 -> 3
            else -> frames.size
        }
        val tess = Tessellator.instance
        glPushAttrib(GL_ENABLE_BIT or GL_TEXTURE_BIT or GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT or GL_CURRENT_BIT)
        try {
            glDisable(GL_LIGHTING)
            glDisable(GL_CULL_FACE)
            glEnable(GL_TEXTURE_2D)
            glEnable(GL_BLEND)
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            glAlphaFunc(GL_GREATER, .003f)
            glDepthMask(false)
            UtilsClient.bindTexture(particleAtlas)
            tess.startDrawingQuads()
            for (frame in frames) {
                val age = tick - frame.time
                if (age !in 0L until lifetime.toLong()) continue
                val fade = 1f - age.toFloat()/lifetime
                val data = frame.data
                for (i in 0 until frame.size step 7) {
                    val seed = i * 0.75487766 + frame.time * .61803399
                    val t = (seed + age * .28) % 1
                    val x = data[i]+data[i+3]*t
                    val y = data[i+1]+data[i+4]*t
                    val z = data[i+2]+data[i+5]*t
                    val width = data[i+6]
                    // The broad translucent layer fills the spaces between the finer rain sprites.
                    tess.setColorRGBA_F(.78f,.92f,1f,fade * if (kind == Sprayer.POPUP) .16f else .12f)
                    sprite(tess,x,y,z,width,0)
                    tess.setColorRGBA_F(.83f,.96f,1f,.84f*fade)
                    val jitter = width * .85
                    val dx = ((seed*.73)%1-.5)*jitter
                    val dy = ((seed*.39)%1-.5)*jitter
                    val dz = ((seed*.51)%1-.5)*jitter
                    sprite(tess,x+dx,y+dy,z+dz,.035 + width*.14,19+(i/7)%4)
                    if (lifetime >= 3)
                        sprite(tess,x-dz,y-dy,z+dx,.025 + width*.1,19+(i/7+1)%4)
                }
            }
            tess.draw()
        } finally {
            glPopAttrib()
        }
    }

    // Same camera basis and 16 by 16 particle atlas as EntityFX in Minecraft 1.7.10.
    private fun sprite(tess: Tessellator, x: Double, y: Double, z: Double, size: Double, index: Int) {
        val u = (index % 16) / 16.0
        val v = (index / 16) / 16.0
        val rx = ActiveRenderInfo.rotationX * size
        val rz = ActiveRenderInfo.rotationZ * size
        val ux = ActiveRenderInfo.rotationYZ * size
        val uy = ActiveRenderInfo.rotationXZ * size
        val uz = ActiveRenderInfo.rotationXY * size
        tess.addVertexWithUV(x-rx-ux,y-uy,z-rz-uz,u+.0624,v+.0624)
        tess.addVertexWithUV(x-rx+ux,y+uy,z-rz+uz,u+.0624,v)
        tess.addVertexWithUV(x+rx+ux,y+uy,z+rz+uz,u,v)
        tess.addVertexWithUV(x+rx-ux,y-uy,z+rz-uz,u,v+.0624)
    }
}
