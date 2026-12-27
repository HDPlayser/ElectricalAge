package mods.eln.lift

import cpw.mods.fml.client.registry.ClientRegistry
import cpw.mods.fml.common.FMLCommonHandler
import cpw.mods.fml.common.gameevent.TickEvent
import net.minecraft.world.World
import cpw.mods.fml.common.eventhandler.SubscribeEvent
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.client.event.MouseEvent
import net.minecraftforge.client.event.RenderGameOverlayEvent
import mods.eln.misc.Utils
import mods.eln.misc.StaticGeometry
import net.minecraft.client.renderer.culling.Frustrum
import mods.eln.misc.withModelColor
import mods.eln.misc.lampSurface
import net.minecraft.client.renderer.OpenGlHelper
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer
import net.minecraft.tileentity.TileEntity
import net.minecraft.util.AxisAlignedBB
import org.lwjgl.opengl.GL11.*
import kotlin.math.*

object LiftView:TileEntitySpecialRenderer() {
    fun player():net.minecraft.entity.player.EntityPlayer?=Minecraft.getMinecraft().thePlayer
    fun localPlayer(e:net.minecraft.entity.Entity)=e===Minecraft.getMinecraft().thePlayer
    fun register() {
        ClientRegistry.bindTileEntitySpecialRenderer(LiftTile::class.java,this)
        MinecraftForge.EVENT_BUS.register(this)
        FMLCommonHandler.instance().bus().register(this)
    }
    @SubscribeEvent fun tooltip(event:RenderGameOverlayEvent.Post) {
        if(event.type!=RenderGameOverlayEvent.ElementType.ALL) return
        val mc=Minecraft.getMinecraft()
        val h=mc.objectMouseOver ?: return
        val v=h.hitVec ?: return
        val t=Lifts.find(mc.theWorld,h.blockX,h.blockY,h.blockZ) ?: return
        val floor=t.keyAt(v.xCoord,v.yCoord,v.zCoord) ?: return
        val name=t.label(floor).name
        if(name.isNotEmpty()) mc.fontRenderer.drawStringWithShadow(name,(event.resolution.scaledWidth-mc.fontRenderer.getStringWidth(name))/2,event.resolution.scaledHeight/2+12,0xffffff)
    }
    @SubscribeEvent fun call(event:MouseEvent) {
        val mc=Minecraft.getMinecraft()
        if(event.button!=1 || !event.buttonstate || mc.currentScreen!=null) return
        val p=mc.thePlayer ?: return
        val a=p.getPosition(1f)
        val dir=p.getLook(1f)
        val b=a.addVector(dir.xCoord*5,dir.yCoord*5,dir.zCoord*5)
        for(t in Lifts.nearby(p.worldObj)) for(d in t.doors) {
            val s=d.side
            val u=d.buttonAxis
            val x=when(s){2->t.west-1.08;3->t.east+1.08;else->u}
            val z=when(s){0->t.north-1.08;1->t.south+1.08;else->u}
            val h=box(x-0.16,d.y+d.buttonY-0.35,z-0.16,x+0.16,d.y+d.buttonY+0.35,z+0.16).calculateIntercept(a,b) ?: continue
            if(a.distanceTo(h.hitVec)>(mc.objectMouseOver?.hitVec?.let { a.distanceTo(it) } ?: 5.0)+0.05) continue
            val near=if(s==0 || s==3)d.start+d.width-1 else d.start
            val xx=t.edgeX(s,near); val zz=t.edgeZ(s,near)
            val wrench=p.heldItem?.let { Utils.isWrench(it) }==true
            if(wrench) edit(t,xx,d.y,zz)
            else LiftNet.net.sendToServer(LiftEdit(xx,d.y,zz,d.y,-1))
            event.isCanceled=true
            return
        }
    }
    private class Pending(val world:World,val x:Int,val y:Int,val z:Int,var timeout:Int=80)
    private var pending:Pending?=null
    fun requestPanel(w:World,x:Int,y:Int,z:Int) {
        // On first use the server still has to create and synchronize the corner tile.
        pending=Pending(w,x,y,z)
    }
    @SubscribeEvent fun openWhenReady(e:TickEvent.ClientTickEvent) {
        if(e.phase!=TickEvent.Phase.END) return
        LiftAudio.tick()
        val request=pending ?: return
        val mc=Minecraft.getMinecraft()
        if(mc.theWorld!==request.world || mc.currentScreen!=null || --request.timeout<=0) {
            pending=null
            return
        }
        val tile=Lifts.find(request.world,request.x,request.y,request.z) ?: return
        pending=null
        edit(tile,request.x,request.y,request.z)
    }
    fun edit(t:LiftTile,x:Int,y:Int,z:Int) {
        Minecraft.getMinecraft().displayGuiScreen(LiftScreen(t,x,y,z))
    }
    private const val dark=0x202c38
    private const val metal=0x8497a7
    private const val gold=0xffb52f
    private fun solid(b:AxisAlignedBB,color:Int,alpha:Float=1f) {
        val x=b.minX; val y=b.minY; val z=b.minZ
        val u=b.maxX; val v=b.maxY; val w=b.maxZ
        fun tint(f:Float) = glColor4f((color shr 16)*f/255,(color shr 8 and 255)*f/255,(color and 255)*f/255,alpha)
        glBegin(GL_QUADS)
        tint(1f)
        for(h in listOf(y,v)) {
            glNormal3f(0f,if(h==y) -1f else 1f,0f)
            glVertex3d(x,h,z); glVertex3d(u,h,z); glVertex3d(u,h,w); glVertex3d(x,h,w)
        }
        tint(0.82f)
        for(h in listOf(z,w)) {
            glNormal3f(0f,0f,if(h==z) -1f else 1f)
            glVertex3d(x,y,h); glVertex3d(u,y,h); glVertex3d(u,v,h); glVertex3d(x,v,h)
        }
        tint(0.66f)
        for(h in listOf(x,u)) {
            glNormal3f(if(h==x) -1f else 1f,0f,0f)
            glVertex3d(h,y,z); glVertex3d(h,y,w); glVertex3d(h,v,w); glVertex3d(h,v,z)
        }
        glEnd()
    }
    private fun text(value:String,x:Double,y:Double,z:Double,w:Double,h:Double,c:Int) {
        if(value.isEmpty()) return
        val font=Minecraft.getMinecraft().fontRenderer
        val size=font.getStringWidth(value)
        val scale=min(w/size.coerceAtLeast(1),h/9)
        glPushMatrix()
        try {
            glTranslated(x,y,z)
            glScaled(scale,-scale,scale)
            glNormal3f(0f,0f,1f)
            font.drawString(value,-size/2,-4,c)
        } finally { glPopMatrix() }
    }
    // Local +Z points into the hall. The wall is at 0.39, just behind the steel skin.
    private fun surround(t:LiftTile,d:Landing,h:Double) {
        val half=d.width/2.0
        val finish=t.decor.landings[d.y]
        fun skin(q:AxisAlignedBB,tint:Int) {
            if(finish==null || !LiftSkinRenderer.draw(q,finish)) solid(q,tint)
        }
        val steel=0xb2bdc7
        val edge=0xdce3e8
        val inset=0x657481
        for(side in listOf(-1,1)) {
            glPushMatrix()
            glScaled(side.toDouble(),1.0,1.0)
            // Leave room for an offset door immediately above this jamb.
            val flipped=d.side==0 || d.side==3
            val axis=if((side>0) != flipped) d.start+d.width else d.start-1
            val cap=if(t.doorAt(t.edgeX(d.side,axis),d.y+d.height,t.edgeZ(d.side,axis))==null) h+1.0 else h
            // Cover the complete post and return the metal into the door recess.
            skin(box(half+0.045,0.0,0.355,half+1.0,cap,0.412),steel)
            if(cap>h) skin(box(half,h,0.355,half+0.045,cap,0.412),steel)
            skin(box(half,0.0,-0.60,half+0.045,h,0.424),inset)
            skin(box(half+0.045,0.0,0.412,half+0.075,h,0.426),edge)
            skin(box(half+0.075,0.0,0.412,half+0.092,h,0.419),dark)
            skin(box(half+0.964,0.0,0.412,half+0.995,cap,0.419),inset)
            skin(box(half+0.092,0.0,0.412,half+0.964,0.115,0.422),inset)
            glPopMatrix()
        }
        skin(box(-half,h+0.036,0.355,half,h+1.0,0.412),steel)
        skin(box(-half,h,-0.60,half,h+0.036,0.424),inset)
        skin(box(-half,h+0.036,0.412,half,h+0.056,0.426),edge)
    }

    private fun display(t:LiftTile,d:Landing,labels:Boolean) {
        val mid=d.start+d.width/2.0
        val side=d.side
        val x=when(side){2->t.west-0.61;3->t.east+0.61;else->mid}
        val z=when(side){0->t.north-0.61;1->t.south+0.61;else->mid}
        val trv=t.travel
        val l=t.label(trv.shown)
        val state=when {
            d.y !in trv.floors -> "X"
            trv.locked -> "!"
            !t.power -> "-"
            else -> l.code
        }
        val color=if(!t.power || trv.locked)0xff5840 else 0x62ffd0
        glPushMatrix()
        glTranslated(x,d.y.toDouble(),z)
        glRotated(doubleArrayOf(180.0,0.0,-90.0,90.0)[side],0.0,1.0,0.0)
        val y=d.height.toDouble()
        val r=d.width*0.47
        val a=-d.buttonOffset
        val cy=d.buttonY
        if(labels) {
            val moving=t.power && !trv.locked && d.y in trv.floors && trv.speed!=0.0
            if(moving) arrow(-r+0.14,y+0.56,0.452,trv.speed)
            text(state,if(moving) 0.12 else 0.0,y+0.56,0.45,r*1.9-(if(moving) 0.24 else 0.0),0.2,color)
            if(t.power) text(l.name,0.0,y+0.35,0.45,r*1.9,0.13,0xe3f5ff)
            text(t.buttonLabel(d),a,cy+0.19,0.46,0.27,0.12,0x62ffd0)
        } else {
            surround(t,d,y)
            solid(box(-r,y+0.24,0.398,r,y+0.72,0.445),dark)
            solid(box(a-0.15,cy-0.35,0.398,a+0.15,cy+0.35,0.455),dark)
            solid(box(a-0.1,cy-0.23,0.455,a+0.1,cy-0.03,0.50),if(d.y in trv.calls)gold else metal)
        }
        glPopMatrix()
    }
    private fun arrow(x:Double,y:Double,z:Double,speed:Double,scale:Double=1.0) = withModelColor {
        glPushMatrix()
        glTranslated(x,y,z)
        glScaled(scale,scale,scale)
        if(speed<0) glRotated(180.0,0.0,0.0,1.0)
        glColor3f(98f/255f,1f,208f/255f)
        glNormal3f(0f,0f,1f)
        glBegin(GL_TRIANGLES)
        glVertex3d(-0.078,0.0,0.0); glVertex3d(0.078,0.0,0.0); glVertex3d(0.0,0.09,0.0)
        glEnd()
        glBegin(GL_QUADS)
        glVertex3d(-0.025,-0.09,0.0); glVertex3d(0.025,-0.09,0.0)
        glVertex3d(0.025,0.0,0.0); glVertex3d(-0.025,0.0,0.0)
        glEnd()
        glPopMatrix()
    }

    private fun keyboard(t:LiftTile,labels:Boolean) {
        val trv=t.travel
        glPushMatrix()
        glTranslated(t.east-0.3,trv.level+0.45,t.south-0.3)
        glRotated(225.0,0.0,1.0,0.0)
        val keys=t.keyHeight
        if(!labels) {
            solid(box(-0.33,0.0,-0.04,0.33,keys+0.32,0.0),dark)
            solid(box(-0.31,keys+0.02,0.0,0.31,keys+0.30,0.012),0x071318)
        } else if(trv.floors.isNotEmpty()) lampSurface(t.power) {
            val label=t.label(trv.shown)
            val moving=t.power && !trv.locked && trv.speed!=0.0
            val color=if(t.power && !trv.locked) 0x62ffd0 else 0xff5840
            if(moving) arrow(-0.23,keys+0.20,0.019,trv.speed,0.64)
            text(label.code,if(moving) 0.06 else 0.0,keys+0.207,0.019,
                if(moving) 0.43 else 0.56,0.13,color)
            text(label.name,0.0,keys+0.085,0.019,0.56,0.074,0xe3f5ff)
        }
        val w=0.64/t.columns
        val h=keys/t.rows
        for((i,y) in trv.floors.withIndex()) {
            val a=0.32-(i%t.columns+0.5)*w
            val b=(i/t.columns+0.5)*h
            val r=min(w*0.44,0.14); val v=min(h*0.42,0.10)
            if(!labels) solid(box(a-r,b-v,0.0,a+r,b+v,0.025),if(y in trv.calls)gold else metal)
            else text(t.label(y).code,a,b,0.029,r*1.8,v*1.6,0x101921)
        }
        glPopMatrix()
    }
    // One local-space column per shaft height. No world or tile references in GL lists.
    private val columns=mutableMapOf<Int,StaticGeometry>()
    private fun column(height:Double) {
        val bays=ceil(height/1.8).toInt()
        val rise=height/bays
        val half=0.36
        val length=hypot(rise,2*half)
        val angle=Math.toDegrees(atan2(rise,2*half))
        for(face in 0..3) {
            solid(box(-0.4,-0.1,0.32,-0.32,height+0.1,0.4),dark)
            for(i in 0 until bays) {
                glPushMatrix()
                glTranslated(0.0,(i+0.5)*rise,half)
                for(sign in listOf(-1,1)) {
                    glPushMatrix()
                    glRotated(sign*angle,0.0,0.0,1.0)
                    solid(box(-length/2,-0.027,-0.02,length/2,0.027,0.02),metal)
                    glPopMatrix()
                }
                glPopMatrix()
            }
            for(i in 0..bays) solid(box(-0.42,i*rise-0.045,0.30,0.42,i*rise+0.045,0.42),dark)
            glRotated(90.0,0.0,1.0,0.0)
        }
    }
    // A truss stays inside each corner block, leaving every door and the full cabin footprint clear.
    private fun truss(t:LiftTile) {
        val low=t.yCoord+0.5
        val high=t.top+0.5
        val height=t.top-t.yCoord
        val model=columns.getOrPut(height) { StaticGeometry { column(height.toDouble()) } }
        for(x in listOf(t.xCoord,t.east)) for(z in listOf(t.zCoord,t.south)) {
            glPushMatrix()
            glTranslated(x+0.5,low,z+0.5)
            model.draw()
            glPopMatrix()
        }
        val cx=(t.west+t.east)/2.0
        val cz=(t.north+t.south)/2.0
        solid(box(t.west-0.5,high-0.12,cz-0.1,t.east+0.5,high+0.12,cz+0.1),dark)
        solid(box(cx-0.1,high-0.12,t.north-0.5,cx+0.1,high+0.12,t.south+0.5),dark)
        for(h in listOf(low,high)) solid(box(t.xCoord-0.01,h-0.2,t.zCoord-0.01,t.xCoord+0.32,h+0.2,t.zCoord+0.32),gold)
    }

    private val motor=StaticGeometry {
        solid(box(-0.48,0.0,-0.42,0.48,0.65,0.42),dark)
        for(i in -3..3) {
            val pos=i*0.11
            solid(box(pos-0.03,0.04,-0.45,pos+0.03,0.69,0.45),if(abs(i)==3)gold else metal)
        }
    }

    // Frustrum references the shared clipping planes Minecraft updates each pass.
    private val view by lazy { Frustrum() }
    private fun visibleDoors(t:LiftTile):List<Landing> = t.doors.filter { d ->
        val x=t.edgeX(d.side,d.start).toDouble()
        val z=t.edgeZ(d.side,d.start).toDouble()
        view.isBoxInFrustum(x-1.2,d.y-0.2,z-1.2,
            x+(if(d.side<2) d.width else 1)+1.2,d.y+d.height+1.2,z+(if(d.side<2) 1 else d.width)+1.2)
    }

    override fun renderTileEntityAt(entity:TileEntity,x:Double,y:Double,z:Double,partial:Float) {
        val t=entity as LiftTile
        if(!t.built && t.decor.faces.isEmpty()) return
        if(t.built) view.setPosition(t.xCoord-x,t.yCoord-y,t.zCoord-z)
        val visible=if(t.built) visibleDoors(t) else emptyList()
        val previousBlock=OpenGlHelper.lastBrightnessX
        val previousSky=OpenGlHelper.lastBrightnessY
        glPushAttrib(GL_ALL_ATTRIB_BITS)
        glPushMatrix()
        try {
            glTranslated(x-t.xCoord,y-t.yCoord,z-t.zCoord)
            glDisable(GL_CULL_FACE); glDisable(GL_LIGHTING)
            glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA)
            // Shader packs can sample the last font glyph even with GL_TEXTURE_2D disabled.
            // Keep the entire structure on the opaque white texture before binding any font.
            val offset=t.renderOffset(partial)
            withModelColor {
                LiftSkinRenderer.facade(t)
                if(t.built) geometry(t,offset,visible)
            }
            if(!t.built) return
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit)
            glEnable(GL_TEXTURE_2D)
            // withModelColor restored GL_CURRENT_BIT, so force a matching lightmap here.
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,if(t.power) 192f else 96f,0f)
            glPushMatrix()
            glTranslated(0.0,offset,0.0)
            keyboard(t,labels=true)
            glPopMatrix()
            if(t.power && visible.isNotEmpty()) lampSurface(true) {
                for(d in visible) display(t,d,labels=true)
            } else for(d in visible) {
                landingLight(t,d)
                display(t,d,labels=true)
            }
        } finally {
            glPopMatrix()
            glPopAttrib()
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,previousBlock,previousSky)
        }
    }

    // Sample the hall outside the door, away from the moving light source.
    private fun landingLight(t:LiftTile,d:Landing) {
        val mid=d.start+d.width/2
        val x=when(d.side){2->t.west-2;3->t.east+1;else->mid}
        val z=when(d.side){0->t.north-2;1->t.south+1;else->mid}
        val light=t.worldObj.getLightBrightnessForSkyBlocks(x,d.y+d.height/2,z,0)
        lightmap(light and 0xffff,light ushr 16)
    }

    private fun lightmap(block:Int,sky:Int) {
        if(OpenGlHelper.lastBrightnessX==block.toFloat() && OpenGlHelper.lastBrightnessY==sky.toFloat()) return
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,block.toFloat(),sky.toFloat())
    }

    // The ceiling shields the interior. Only the diffuser gets the ELN emissive flag.
    private fun cabinLight(t:LiftTile) {
        lightmap(if(t.power) 192 else 96,0)
    }

    // One two-sided surface per window. A translucent cuboid blends front and back
    // twice and its edge faces coincide with the metal corner posts.
    private fun pane(q:AxisAlignedBB) {
        if(q.maxY-q.minY<=0.11) {
            val y=(q.minY+q.maxY)*0.5
            glColor4f(0.52f,0.84f,0.99f,0.23f)
            glNormal3f(0f,1f,0f)
            glBegin(GL_QUADS)
            glVertex3d(q.minX,y,q.minZ); glVertex3d(q.minX,y,q.maxZ)
            glVertex3d(q.maxX,y,q.maxZ); glVertex3d(q.maxX,y,q.minZ)
            glEnd()
            return
        }
        val acrossX=q.maxX-q.minX > q.maxZ-q.minZ
        val x=(q.minX+q.maxX)*0.5
        val z=(q.minZ+q.maxZ)*0.5
        val x0=if(acrossX) q.minX else x
        val z0=if(acrossX) z else q.minZ
        val x1=if(acrossX) q.maxX else x
        val z1=if(acrossX) z else q.maxZ
        glColor4f(0.52f,0.84f,0.99f,0.23f)
        if(acrossX) glNormal3f(0f,0f,1f) else glNormal3f(1f,0f,0f)
        glBegin(GL_QUADS)
        glVertex3d(x0,q.minY,z0)
        glVertex3d(x1,q.minY,z1)
        glVertex3d(x1,q.maxY,z1)
        glVertex3d(x0,q.maxY,z0)
        glEnd()
    }

    private fun geometry(t:LiftTile,offset:Double,visible:List<Landing>) {
        val a=t.west.toDouble(); val b=t.north.toDouble()
        val u=t.east.toDouble(); val v=t.south.toDouble()
        val y0=t.travel.level; val roof=t.roof
        val cx=(a+u)/2; val cz=(b+v)/2
        truss(t)
        val top=t.top.toDouble()+0.5
        glPushMatrix()
        glTranslated(cx,top,cz)
        motor.draw()
        glPopMatrix()
        for(dx in listOf(-0.23,0.23)) solid(box(cx+dx-0.02,roof+offset,cz-0.02,cx+dx+0.02,top,cz+0.02),dark)
        for(d in visible) {
            landingLight(t,d)
            t.panelsAt(d) { panel ->
                // Keep the sill above a solid landing block without moving collision.
                val sill=panel.maxY==d.y.toDouble()
                val visible=if(sill) panel.getOffsetBoundingBox(0.0,0.008,0.0) else panel
                val finish=if(sill) t.decor.sills[d.y] else t.decor.doors[d.y]
                if(finish==null || !LiftSkinRenderer.draw(visible,finish)) solid(visible,metal)
            }
            display(t,d,labels=false)
        }
        // Clip against the interpolated slabs, including their thickness.
        for(i in t.yCoord+1 until t.top) {
            if(!view.isBoxInFrustum(a,i.toDouble(),b,a+1,i+1.0,b+1)) continue
            if(i+1.0<=y0+offset-0.10 || i>=roof+offset+0.09 || t.travel.hatch) {
                val light=t.worldObj.getLightBrightnessForSkyBlocks(t.west,i,t.north,0)
                lightmap(light and 0xffff,light ushr 16)
                for(dx in listOf(0.13,0.78)) solid(box(a+dx,i.toDouble(),b+0.08,a+dx+0.05,i+1.0,b+0.13),gold)
                for(j in 0..2) solid(box(a+0.18,i+j/3.0,b+0.08,a+0.78,i+j/3.0+0.05,b+0.13),metal)
            }
        }
        cabinLight(t)
        glPushMatrix()
        glTranslated(0.0,offset,0.0)
        val glass=ArrayList<AxisAlignedBB>()
        t.cabin { q ->
            val wall=q.maxY-q.minY>0.11
            if(!wall) {
                val finish=t.decor.cabin[if(q.maxY<=y0+0.001) 4 else 5]
                // Collision extends to the shaft boundary. Keep visible edges inside it.
                val slab=box(max(a+0.006,q.minX),if(q.minY>y0) roof else q.minY,max(b+0.006,q.minZ),
                    min(u-0.006,q.maxX),q.maxY,min(v-0.006,q.maxZ))
                if(finish?.glass==true) glass.add(slab)
                else if(finish==null || !LiftSkinRenderer.draw(slab,finish)) solid(slab,dark)
            } else {
                val alongX=q.maxX-q.minX>q.maxZ-q.minZ
                val x0=if(alongX) max(q.minX,a+0.08) else q.minX+0.009
                val x1=if(alongX) min(q.maxX,u-0.08) else q.maxX-0.009
                val z0=if(alongX) q.minZ+0.009 else max(q.minZ,b+0.08)
                val z1=if(alongX) q.maxZ-0.009 else min(q.maxZ,v-0.08)
                if(x1>x0 && z1>z0) {
                    val panel=box(x0,q.minY,z0,x1,q.maxY,z1)
                    val side=if(alongX) { if(q.minZ==b) 0 else 1 } else { if(q.minX==a) 2 else 3 }
                    val finish=t.decor.cabin[side]
                    if(finish?.glass==true) glass.add(panel)
                    else if(finish!=null) {
                        if(!LiftSkinRenderer.draw(panel,finish)) solid(panel,metal)
                    }
                    else if(t.style==0) solid(panel,metal)
                    else if(t.style==1) glass.add(panel)
                    else for(h in listOf(q.minY,q.minY+0.54,q.maxY-0.07))
                        solid(box(x0,h,z0,x1,h+0.07,z1),gold)
                }
            }
        }
        // Floor and roof are each a single slab. The former perimeter bars shared
        // their faces and caused depth fighting all around the outside.
        for(xx in listOf(a,u-0.08)) for(zz in listOf(b,v-0.08))
            solid(box(max(xx,a+0.006),y0,max(zz,b+0.006),min(xx+0.08,u-0.006),roof,min(zz+0.08,v-0.006)),dark)
        if(t.travel.hatch) solid(box(a+0.08,roof,b,a+0.15,roof+0.90,b+0.96),metal)
        else if(t.decor.cabin[5]==null) solid(box(a+0.12,roof-0.025,b+0.12,a+0.88,roof,b+0.88),metal)
        else {
            // The escape hatch remains accessible through a custom or glazed ceiling.
            for(xx in listOf(a+0.12,a+0.85)) solid(box(xx,roof-0.02,b+0.12,xx+0.03,roof,b+0.88),metal)
            for(zz in listOf(b+0.12,b+0.85)) solid(box(a+0.15,roof-0.02,zz,a+0.85,roof,zz+0.03),metal)
        }
        keyboard(t,labels=false)
        solid(box(u-0.39,roof-0.065,b+0.10,u-0.08,roof,v-0.10),dark)
        lampSurface(true) {
            solid(box(u-0.36,roof-0.08,b+0.14,u-0.11,roof-0.066,v-0.14),if(t.power)0xfff9d1 else 0xff4420)
        }
        if(glass.isNotEmpty()) {
            cabinLight(t)
            val camera=Minecraft.getMinecraft().renderViewEntity
            glass.sortByDescending { q ->
                val dx=(q.minX+q.maxX)*0.5-camera.posX
                val dz=(q.minZ+q.maxZ)*0.5-camera.posZ
                val dy=(q.minY+q.maxY)*0.5+offset-camera.posY
                dx*dx+dy*dy+dz*dz
            }
            glDepthMask(false)
            try { glass.forEach { pane(it) } } finally { glDepthMask(true) }
        }
        glPopMatrix()
    }
}
