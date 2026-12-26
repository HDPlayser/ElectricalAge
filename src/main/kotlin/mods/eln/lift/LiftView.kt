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
import mods.eln.misc.withModelColor
import net.minecraft.client.renderer.OpenGlHelper
import mods.eln.i18n.I18N.tr
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer
import net.minecraft.tileentity.TileEntity
import net.minecraft.util.AxisAlignedBB
import org.lwjgl.opengl.GL11.*
import kotlin.math.*

class LiftScreen(val t:LiftTile,val x:Int,val y:Int,val z:Int):GuiScreen() {
    private var index=0
    private var style=t.style
    private val floors=t.travel.floors.toList()
    private lateinit var code:GuiTextField
    private lateinit var name:GuiTextField
    private val styles=listOf(tr("Industrial cabin"),tr("Panorama cabin"),tr("Freight platform"))
    private fun load() {
        if(floors.isEmpty()) return
        val l=t.label(floors[index])
        code.text=l.code; name.text=l.name
    }
    private fun save() {
        if(floors.isNotEmpty() && code.text.isBlank()) return
        LiftNet.net.sendToServer(LiftEdit(x,y,z,floors.getOrNull(index) ?: -1,style,code.text,name.text))
    }
    override fun initGui() {
        val a=width/2; val b=height/2
        code=GuiTextField(fontRendererObj,a-100,b-18,44,18)
        name=GuiTextField(fontRendererObj,a-48,b-18,148,18)
        code.maxStringLength=6; name.maxStringLength=48
        load()
        fun button(id:Int,xx:Int,yy:Int,w:Int,label:String) {
            (buttonList as MutableList<GuiButton>).add(GuiButton(id,a+xx,b+yy,w,20,label))
        }
        if(floors.isNotEmpty()) {
            button(0,-100,-58,30,"<"); button(1,70,-58,30,">")
        }
        if(t.travel.locked) button(4,-100,66,200,tr("Release safety brake"))
        button(2,-100,12,200,styles[style]); button(3,-100,40,200,tr("Save"))
    }
    override fun actionPerformed(b:GuiButton) {
        when(b.id) {
            4 -> {
                LiftNet.net.sendToServer(LiftEdit(x,y,z,style=-2))
                mc.displayGuiScreen(null)
            }
            2 -> { style=(style+1)%3; b.displayString=styles[style] }
            3 -> { save(); mc.displayGuiScreen(null) }
            else -> { save(); index=(index+floors.size+(if(b.id==0)-1 else 1))%floors.size; load() }
        }
    }
    override fun keyTyped(c:Char,k:Int) {
        if(!code.textboxKeyTyped(c,k) && !name.textboxKeyTyped(c,k)) super.keyTyped(c,k)
    }
    override fun mouseClicked(x:Int,y:Int,b:Int) {
        code.mouseClicked(x,y,b); name.mouseClicked(x,y,b); super.mouseClicked(x,y,b)
    }
    override fun doesGuiPauseGame()=false
    override fun drawScreen(x:Int,y:Int,f:Float) {
        drawDefaultBackground()
        drawCenteredString(fontRendererObj,tr("Lift settings"),width/2,height/2-78,0xffffff)
        drawCenteredString(fontRendererObj,tr("Shaft %1$ × %2$ × %3$",t.width,t.depth,t.top-t.yCoord-1),width/2,height/2-66,0x93d2dc)
        if(floors.isEmpty()) {
            drawCenteredString(fontRendererObj,tr("Add a sliding door to create a floor."),width/2,height/2-25,0xffcb58)
            super.drawScreen(x,y,f)
            return
        }
        drawCenteredString(fontRendererObj,tr("Floor at Y %1$",floors[index]),width/2,height/2-51,0xffcb58)
        drawString(fontRendererObj,tr("Code"),width/2-100,height/2-31,0xffffff)
        drawString(fontRendererObj,tr("Floor name"),width/2-48,height/2-31,0xffffff)
        code.drawTextBox(); name.drawTextBox()
        super.drawScreen(x,y,f)
    }
}

object LiftView:TileEntitySpecialRenderer() {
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
            solid(box(half,0.0,0.355,half+1.0,cap,0.398),steel)
            solid(box(half,0.0,-0.60,half+0.045,h,0.406),inset)
            solid(box(half+0.045,0.0,0.398,half+0.075,h,0.409),edge)
            solid(box(half+0.075,0.0,0.398,half+0.092,h,0.402),dark)
            solid(box(half+0.964,0.0,0.398,half+0.995,cap,0.402),inset)
            solid(box(half+0.046,0.0,0.398,half+0.964,0.115,0.404),inset)
            glPopMatrix()
        }
        solid(box(-half,h,0.355,half,h+1.0,0.398),steel)
        solid(box(-half,h,-0.60,half,h+0.036,0.406),inset)
        solid(box(-half,h+0.036,0.398,half,h+0.056,0.409),edge)
    }

    private fun display(t:LiftTile,d:Landing,labels:Boolean) {
        val mid=d.start+d.width/2.0
        val side=d.side
        val x=when(side){2->t.west-0.61;3->t.east+0.61;else->mid}
        val z=when(side){0->t.north-0.61;1->t.south+0.61;else->mid}
        val trv=t.travel
        val l=t.label(trv.shown)
        val state=when {
            d.y !in trv.floors -> "×"
            trv.locked -> "!"
            !t.power -> "–"
            else -> (if(trv.speed>0)"↑ " else if(trv.speed<0)"↓ " else "")+l.code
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
            text(state,0.0,y+0.56,0.45,r*1.9,0.2,color)
            if(t.power) text(l.name,0.0,y+0.35,0.45,r*1.9,0.13,0xe3f5ff)
            text(state,a,cy+0.19,0.46,0.27,0.12,color)
        } else {
            surround(t,d,y)
            solid(box(-r,y+0.24,0.398,r,y+0.72,0.445),dark)
            solid(box(a-0.15,cy-0.35,0.398,a+0.15,cy+0.35,0.455),dark)
            solid(box(a-0.1,cy-0.23,0.455,a+0.1,cy-0.03,0.50),if(d.y in trv.calls)gold else metal)
        }
        glPopMatrix()
    }
    private fun keyboard(t:LiftTile,labels:Boolean) {
        val trv=t.travel
        glPushMatrix()
        glTranslated(t.east-0.3,trv.level+0.45,t.south-0.3)
        glRotated(225.0,0.0,1.0,0.0)
        if(!labels) solid(box(-0.33,0.0,-0.04,0.33,1.4,0.0),dark)
        val w=0.64/t.columns
        val h=1.4/t.rows
        for((i,y) in trv.floors.withIndex()) {
            val a=0.32-(i%t.columns+0.5)*w
            val b=(i/t.columns+0.5)*h
            val r=min(w*0.44,0.14); val v=min(h*0.42,0.10)
            if(!labels) solid(box(a-r,b-v,0.0,a+r,b+v,0.025),if(y in trv.calls)gold else metal)
            else text(t.label(y).code,a,b,0.029,r*1.8,v*1.6,0x101921)
        }
        glPopMatrix()
    }
    // A truss stays inside each corner block, leaving every door and the full cabin footprint clear.
    private fun truss(t:LiftTile) {
        val low=t.yCoord+0.5
        val high=t.top+0.5
        val bays=ceil((high-low)/1.8).toInt()
        val rise=(high-low)/bays
        val half=0.36
        val length=hypot(rise,2*half)
        val angle=Math.toDegrees(atan2(rise,2*half))
        for(x in listOf(t.xCoord,t.east)) for(z in listOf(t.zCoord,t.south)) {
            glPushMatrix()
            glTranslated(x+0.5,low,z+0.5)
            for(face in 0..3) {
                solid(box(-0.4,-0.1,0.32,-0.32,high-low+0.1,0.4),dark)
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
            glPopMatrix()
        }
        val cx=(t.west+t.east)/2.0
        val cz=(t.north+t.south)/2.0
        solid(box(t.west-0.5,high-0.12,cz-0.1,t.east+0.5,high+0.12,cz+0.1),dark)
        solid(box(cx-0.1,high-0.12,t.north-0.5,cx+0.1,high+0.12,t.south+0.5),dark)
        for(h in listOf(low,high)) solid(box(t.xCoord-0.01,h-0.2,t.zCoord-0.01,t.xCoord+0.32,h+0.2,t.zCoord+0.32),gold)
    }

    override fun renderTileEntityAt(entity:TileEntity,x:Double,y:Double,z:Double,partial:Float) {
        val t=entity as LiftTile
        if(!t.built) return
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
            withModelColor { geometry(t) }
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit)
            glEnable(GL_TEXTURE_2D)
            brightness(t,t.lightY(),t.emission)
            keyboard(t,labels=true)
            for(d in t.doors) {
                brightness(t,d.y,if(t.power) 15 else 8)
                display(t,d,labels=true)
            }
        } finally {
            glPopMatrix()
            glPopAttrib()
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,previousBlock,previousSky)
        }
    }

    // A single tile renders every floor. The engine only provides light at its bottom corner.
    private fun brightness(t:LiftTile,y:Int,minimum:Int) {
        val light=t.worldObj.getLightBrightnessForSkyBlocks(t.lampX,y,t.lampZ,minimum)
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
            max(minimum*16,light and 0xffff).toFloat(),(light ushr 16).toFloat())
    }

    private fun geometry(t:LiftTile) {
        val a=t.west.toDouble(); val b=t.north.toDouble()
        val u=t.east.toDouble(); val v=t.south.toDouble()
        val y0=t.travel.level; val roof=t.roof
        val cx=(a+u)/2; val cz=(b+v)/2
        truss(t)
        val top=t.top.toDouble()+0.5
        solid(box(cx-0.48,top,cz-0.42,cx+0.48,top+0.65,cz+0.42),dark)
        for(i in -3..3) {
            val pos=cx+i*0.11
            solid(box(pos-0.03,top+0.04,cz-0.45,pos+0.03,top+0.69,cz+0.45),if(abs(i)==3)gold else metal)
        }
        for(dx in listOf(-0.23,0.23)) solid(box(cx+dx-0.02,roof,cz-0.02,cx+dx+0.02,top,cz+0.02),dark)
        for(d in t.doors) {
            brightness(t,d.y+1,if(t.power) 10 else 4)
            t.panelsAt(d) { solid(it,metal) }
            display(t,d,labels=false)
        }
        brightness(t,t.lightY(),0)
        for(i in t.yCoord+1 until t.top) {
            if(i+1.0<=y0 || i>=roof || t.travel.hatch) {
                for(dx in listOf(0.13,0.78)) solid(box(a+dx,i.toDouble(),b+0.08,a+dx+0.05,i+1.0,b+0.13),gold)
                for(j in 0..2) solid(box(a+0.13,i+j/3.0,b+0.08,a+0.8,i+j/3.0+0.05,b+0.13),metal)
            }
        }
        brightness(t,t.lightY(),t.emission)
        t.cabin { q ->
            val wall=q.maxY-q.minY>0.11
            if(!wall || t.style==0) solid(q,if(wall)metal else dark)
            else if(t.style==1) solid(q,0x85d7fc,0.27f)
            else for(h in listOf(q.minY,q.minY+0.54,q.maxY-0.07))
                solid(box(q.minX,h,q.minZ,q.maxX,h+0.07,q.maxZ),gold)
        }
        for(xx in listOf(a,u-0.07)) for(zz in listOf(b,v-0.07))
            solid(box(xx,y0,zz,xx+0.07,roof,zz+0.07),dark)
        // Moving crossheads span the actual car, independently of shaft aspect ratio.
        for(h in listOf(y0-0.09,roof+0.08)) {
            for(zz in listOf(b,v-0.095)) solid(box(a,h,zz,u,h+0.08,zz+0.095),dark)
            for(xx in listOf(a,u-0.095)) solid(box(xx,h,b,xx+0.095,h+0.08,v),dark)
        }
        if(t.travel.hatch) solid(box(a+0.08,roof,b,a+0.15,roof+0.90,b+0.96),metal)
        else solid(box(a+0.12,roof-0.025,b+0.12,a+0.88,roof,b+0.88),metal)
        keyboard(t,labels=false)
        solid(box(u-0.39,roof-0.065,b+0.10,u-0.08,roof,v-0.10),dark)
        brightness(t,t.lightY(),15)
        solid(box(u-0.36,roof-0.075,b+0.14,u-0.11,roof-0.065,v-0.14),if(t.power)0xfff9d1 else 0xff4420)
    }
}
