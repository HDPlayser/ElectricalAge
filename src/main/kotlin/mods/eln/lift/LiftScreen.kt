package mods.eln.lift

import mods.eln.gui.*
import mods.eln.i18n.I18N.tr
import net.minecraft.client.renderer.RenderHelper
import net.minecraft.client.renderer.entity.RenderItem
import net.minecraft.item.ItemStack
import org.lwjgl.input.Keyboard
import org.lwjgl.input.Mouse
import org.lwjgl.opengl.GL11.*
import kotlin.math.*

class LiftScreen(private val tile:LiftTile,private val x:Int,private val y:Int,private val z:Int):GuiScreenEln() {
    private val floors=tile.travel.floors.toList()
    private var index=floors.indexOf(tile.doorAt(x,y,z)?.y ?: tile.travel.shown).coerceAtLeast(0)
    private var style=tile.style
    private val styles=listOf(tr("Industrial cabin"),tr("Panorama cabin"),tr("Freight platform"))
    private val titles=listOf(tr("North wall"),tr("South wall"),tr("West wall"),tr("East wall"),tr("Floor"),tr("Ceiling"),tr("Landing surround"),tr("Landing door"),tr("Landing sill"))
    private val symbols=listOf(tr("N"),tr("S"),tr("W"),tr("E"),"↓","↑",tr("F"),tr("D"),tr("Sill"))
    private val renderer=RenderItem()
    private val labels=mutableMapOf<Int,Label>()
    private lateinit var code:GuiTextFieldEln
    private lateinit var name:GuiTextFieldEln
    private lateinit var up:GuiButtonEln
    private lateinit var down:GuiButtonEln
    private lateinit var type:GuiButtonEln
    private lateinit var apply:GuiButtonEln
    private var source=-1
    private var destination=-1
    private val left get()=width/2-140
    private val top get()=height/2-113
    private val floor get()=floors.getOrNull(index) ?: -1
    private val first get()=(index-4).coerceIn(0,max(0,floors.size-9))

    override fun newHelper()=GuiHelper(this,280,226)
    override fun initGui() {
        if(::code.isInitialized && floor>=0) labels[floor]=Label(code.text,name.text)
        super.initGui()
        Keyboard.enableRepeatEvents(true)
        up=newGuiButton(9,8,66,"▲")
        down=newGuiButton(9,197,66,"▼")
        code=newGuiTextField(89,22,44).apply { setMaxStringLength(6) }
        name=newGuiTextField(140,22,130).apply { setMaxStringLength(48) }
        type=newGuiButton(88,40,160,styles[style])
        apply=newGuiButton(88,197,183,if(tile.travel.locked) tr("Release safety brake") else tr("Save"))
        load()
    }
    private fun load() {
        val l=labels[floor] ?: tile.label(floor)
        code.text=if(floor>=0) l.code else ""
        name.text=if(floor>=0) l.name else ""
        code.setEnabled(floor>=0); name.setEnabled(floor>=0)
        up.enabled=index<floors.lastIndex
        down.enabled=index>0
    }
    private fun save() {
        if(tile.travel.locked || floor>=0 && code.text.isBlank()) return
        if(floor>=0) labels[floor]=Label(code.text,name.text)
        LiftNet.net.sendToServer(LiftEdit(x,y,z,floor,style,code.text,name.text))
    }
    private fun select(i:Int) {
        if(i !in floors.indices || i==index) return
        save()
        index=i
        load()
    }
    override fun guiObjectEvent(obj:IGuiObject) {
        when(obj) {
            up -> select(index+1)
            down -> select(index-1)
            type -> {
                style=(style+1)%3
                type.displayString=styles[style]
            }
            apply -> {
                if(tile.travel.locked) LiftNet.net.sendToServer(LiftEdit(x,y,z,style=-2))
                else save()
                mc.displayGuiScreen(null)
            }
        }
    }
    private fun slotX(i:Int)=89+i*20+if(i>=6) 4 else 0
    private fun invX(i:Int)=99+(i%9)*18
    private fun invY(i:Int)=if(i<9) 173 else 115+(i/9-1)*18
    private fun over(mx:Int,my:Int,a:Int,b:Int)=mx in a until a+18 && my in b until b+18
    private fun assign(i:Int,from:Int) {
        if(tile.travel.locked || i>=6 && floor<0) return
        LiftNet.net.sendToServer(LiftEdit(x,y,z,floor,-3,slot=i,source=from))
        destination=-1
    }
    override fun mouseClicked(mx:Int,my:Int,button:Int) {
        val px=mx-left; val py=my-top
        if(over(px,py,253,41)) {
            if(button==1) LiftNet.net.sendToServer(LiftEdit(x,y,z,floor,-4,source=-1))
            else destination=if(destination==9) -1 else 9
            source=-1
            return
        }
        if(px in 9..74 && py in 32 until 194) select(first+8-(py-32)/18)
        for(i in titles.indices) if(over(px,py,slotX(i),79)) {
            if(button==1) { assign(i,-1); source=-1 }
            else if(source>=0) assign(i,source)
            else destination=if(destination==i) -1 else i
        }
        for(i in 0..35) if(over(px,py,invX(i),invY(i))) {
            if(button==1 || source==i) source=-1
            else if(mc.thePlayer.inventory.getStackInSlot(i)?.item is net.minecraft.item.ItemRecord) {
                LiftNet.net.sendToServer(LiftEdit(x,y,z,floor,-4,source=i))
                source=-1
                destination=-1
            }
            else if(Finish.from(mc.thePlayer.inventory.getStackInSlot(i))!=null) {
                source=i
                if(destination==9) destination=-1
                if(destination>=0) assign(destination,i)
            }
        }
        super.mouseClicked(mx,my,button)
    }
    override fun handleMouseInput() {
        super.handleMouseInput()
        val delta=Mouse.getEventDWheel()
        if(delta!=0) select(index+delta.sign)
    }
    override fun onGuiClosed() {
        Keyboard.enableRepeatEvents(false)
        super.onGuiClosed()
    }
    override fun preDraw(f:Float,mx:Int,my:Int) {
        drawDefaultBackground()
        apply.enabled=tile.travel.locked || floor<0 || code.text.isNotBlank()
    }
    override fun postDraw(f:Float,mx:Int,my:Int) {
        val px=mx-left; val py=my-top
        fun rect(a:Int,b:Int,c:Int,d:Int,rgb:Int)=helper.drawRect(a,b,c,d,0xff000000.toInt() or rgb)
        fun text(a:Int,b:Int,value:String,color:Int=0x343838) {
            fontRendererObj.drawString(value,left+a,top+b,color)
        }
        rect(8,30,76,196,0x55595b)
        rect(9,31,75,195,0x172329)
        rect(80,7,81,218,0x878787)
        rect(81,7,82,218,0xffffff)
        for(row in 0..8) {
            val i=first+8-row
            val h=floors.getOrNull(i) ?: continue
            val yy=32+row*18
            if(index==i) rect(10,yy,74,yy+17,0x326071)
            else if(px in 10..73 && py in yy..yy+16) rect(10,yy,74,yy+17,0x2a404b)
            rect(15,yy,17,yy+18,0x718992)
            if(h==tile.travel.shown) rect(12,yy+3,20,yy+14,0x62ffd0)
            text(23,yy+5,fontRendererObj.trimStringToWidth((labels[h] ?: tile.label(h)).code,28),0xffffff)
            text(53,yy+5,h.toString(),0xa2c2d0)
        }
        text(89,9,tr("Code"))
        text(140,9,tr("Floor name"))
        var tip:List<String>?=null
        fun slot(a:Int,b:Int,item:ItemStack?,active:Boolean) {
            rect(a,b,a+18,b+18,if(active)0xf8ba39 else 0x484848)
            rect(a+1,b+1,a+18,b+18,if(active)0xffe399 else 0xffffff)
            rect(a+1,b+1,a+17,b+17,if(active)0xa57925 else 0x888888)
            if(item!=null) {
                RenderHelper.enableGUIStandardItemLighting()
                renderer.renderItemAndEffectIntoGUI(fontRendererObj,mc.textureManager,item,left+a+1,top+b+1)
                RenderHelper.disableStandardItemLighting()
                glColor4f(1f,1f,1f,1f)
            }
        }
        slot(253,41,tile.disc,destination==9)
        if(tile.disc==null) text(259,46,"\u266B")
        if(over(px,py,253,41) || destination==9)
            tip=listOf(tr("Ride music"),tile.disc?.displayName ?: tr("Click a record in your inventory."),tr("Right-click to eject."))
        for(i in titles.indices) {
            val xx=slotX(i)
            val item=tile.decor.templates(i)[if(i>=6) floor else i]?.stack()
            text(xx+9-fontRendererObj.getStringWidth(symbols[i])/2,67,symbols[i])
            slot(xx,79,item,destination==i)
            if(over(px,py,xx,79)) tip=listOf(titles[i],item?.displayName ?: if(i>=6) tr("Stainless steel") else tr("Cabin default"),tr("Right-click to clear"))
        }
        val hint=when {
            floors.isEmpty() -> tr("Add a sliding door to create a floor.")
            source>=0 -> tr("Click a surface to copy the block.")
            else -> tr("Select a block from your inventory.")
        }
        text(89,103,fontRendererObj.trimStringToWidth(hint,183))
        for(i in 0..35) {
            val item=mc.thePlayer.inventory.getStackInSlot(i)
            slot(invX(i),invY(i),item,source==i)
            if(item!=null && over(px,py,invX(i),invY(i))) tip=listOf(item.displayName)
        }
        if(tip!=null) drawHoveringText(tip,mx,my,fontRendererObj)
    }
}
