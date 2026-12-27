package mods.eln.lift

import mods.eln.misc.UtilsClient
import net.minecraft.client.renderer.OpenGlHelper
import net.minecraft.client.renderer.texture.TextureMap
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.ResourceLocation
import org.lwjgl.opengl.GL11.*
import kotlin.math.*

/** Faces use vanilla's down, up, north, south, west, east order. Tile instead of stretching the atlas. */
internal object LiftSkinRenderer {
    private val white=ResourceLocation("eln","sprites/white.png")

    fun facade(t:LiftTile) {
        val x=t.xCoord.toDouble()
        val y=t.yCoord.toDouble()
        val z=t.zCoord.toDouble()
        for((side,finish) in t.decor.faces) {
            val q=when(side) {
                0 -> box(x,y-0.017,z,x+1,y+0.014,z+1)
                1 -> box(x,y+0.986,z,x+1,y+1.017,z+1)
                2 -> box(x,y,z-0.017,x+1,y+1,z+0.014)
                3 -> box(x,y,z+0.986,x+1,y+1,z+1.017)
                4 -> box(x-0.017,y,z,x+0.014,y+1,z+1)
                else -> box(x+0.986,y,z,x+1.017,y+1,z+1)
            }
            draw(q,finish,side)
        }
    }

    fun draw(q:AxisAlignedBB,finish:Finish,only:Int=-1):Boolean {
        val block=finish.block ?: return false
        val stack=finish.stack() ?: return false
        val meta=stack.item.getMetadata(stack.itemDamage)
        val sides=if(only<0) 0..5 else only..only
        val icons=try { sides.map { block.getIcon(it,meta) ?: return false } }
                  catch (_:RuntimeException) { return false }
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit)
        UtilsClient.bindTexture(TextureMap.locationBlocksTexture)
        try {
            for((index,side) in sides.withIndex()) {
                val icon=icons[index]
                val width=if(side<4) q.maxX-q.minX else q.maxZ-q.minZ
                val height=if(side<2) q.maxZ-q.minZ else q.maxY-q.minY
                val shade=when(side) { 0 -> .80f; 1 -> 1f; 2,3 -> .96f; else -> .88f }
                glColor4f(shade,shade,shade,1f)
                when(side) {
                    0,1 -> glNormal3f(0f,if(side==1) 1f else -1f,0f)
                    2,3 -> glNormal3f(0f,0f,if(side==3) 1f else -1f)
                    else -> glNormal3f(if(side==5) 1f else -1f,0f,0f)
                }
                fun vertex(a:Double,b:Double,u:Double,v:Double) {
                    glTexCoord2d(icon.minU+u*(icon.maxU-icon.minU),icon.minV+v*(icon.maxV-icon.minV))
                    when(side) {
                        0,1 -> glVertex3d(q.minX+a,if(side==1) q.maxY else q.minY,q.minZ+b)
                        2,3 -> glVertex3d(if(side==2) q.maxX-a else q.minX+a,q.maxY-b,if(side==2) q.minZ else q.maxZ)
                        else -> glVertex3d(if(side==4) q.minX else q.maxX,q.maxY-b,if(side==4) q.minZ+a else q.maxZ-a)
                    }
                }
                glBegin(GL_QUADS)
                for(i in 0 until ceil(width).toInt()) for(j in 0 until ceil(height).toInt()) {
                    val a=i.toDouble(); val b=j.toDouble()
                    val w=min(1.0,width-a); val h=min(1.0,height-b)
                    vertex(a,b,0.0,0.0); vertex(a,b+h,0.0,h)
                    vertex(a+w,b+h,w,h); vertex(a+w,b,w,0.0)
                }
                glEnd()
            }
        } finally {
            UtilsClient.bindTexture(white)
            glTexCoord2f(0.5f,0.5f)
            glColor4f(1f,1f,1f,1f)
        }
        return true
    }
}
