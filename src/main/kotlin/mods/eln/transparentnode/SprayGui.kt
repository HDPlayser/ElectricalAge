package mods.eln.transparentnode

import mods.eln.i18n.I18N.tr
import mods.eln.gui.*
import net.minecraft.entity.player.EntityPlayer
import org.lwjgl.input.Keyboard
import org.lwjgl.opengl.GL11.*
import kotlin.math.*

class SprayGui(private val render: SprinklerRender, player: EntityPlayer) :
    GuiContainerEln(SprayContainer(player, render.inventory, null)) {
    private val facing = player.rotationYaw.toDouble() + 180
    private val kind = render.kind
    private val circle = kind == Sprayer.POPUP || kind == Sprayer.IMPACT
    private val rectangle = kind == Sprayer.OSCILLATING
    private var draft = render.settings
    private lateinit var channel: GuiTextFieldEln
    private var drag = -1
    private val cx get() = guiLeft + 75
    private val cy get() = guiTop + 75
    private val diagram = circle || rectangle
    private val column = if (diagram) 150 else 8
    private val controlsWidth = if (diagram) 116 else 162
    private lateinit var applyButton: GuiButtonEln
    private var less: GuiButtonEln? = null
    private var more: GuiButtonEln? = null
    private val blue = 0xFF2987CB.toInt()
    private val gold = 0xFFFFBC61.toInt()

    override fun newHelper() = if (diagram) GuiHelperContainer(this, 274, 234, 56, 152)
        else GuiHelperContainer(this, 178, 170, 8, 88)

    override fun initGui() {
        super.initGui()
        val previous = if (::channel.isInitialized) channel.text else draft.channel
        channel = newGuiTextField(column + 44, 23, controlsWidth - 44, 32)
        channel.setText(previous)
        if (circle) {
            less = newGuiButton(column, 76, 56, "-")
            more = newGuiButton(column + 60, 76, 56, "+")
        }
        applyButton = newGuiButton(column, if (diagram) 122 else 59, controlsWidth, tr("Apply"))
    }

    override fun guiObjectEvent(sender: IGuiObject?) {
        when {
            sender === applyButton -> applyChanges()
            sender != null && (sender === less || sender === more) -> {
                val limit = if (kind == Sprayer.IMPACT) 24 else 12
                draft = draft.copy(radius = (draft.radius + if (sender === less) -1 else 1).coerceIn(1, limit))
            }
        }
    }

    private fun point(angle: Int, radius: Int): Pair<Int,Int> {
        val a = Math.toRadians(angle-facing)
        return Pair(cx+(sin(a)*radius).roundToInt(),cy-(cos(a)*radius).roundToInt())
    }

    private fun handles() = if (rectangle) listOf(
        Pair(cx-4*draft.west,cy), Pair(cx+4*draft.east,cy),
        Pair(cx,cy-4*draft.north), Pair(cx,cy+4*draft.south)
    ) else listOf(point(draft.start,51),point(draft.start+draft.arc,61))

    override fun postDraw(f: Float, x: Int, y: Int) {
        super.postDraw(f, x, y)
        drawString(column, 8, render.transparentNodeDescriptor.newItemStack().displayName)
        drawString(column, 25, tr("Channel"))
        drawString(column, if (diagram) 106 else 43, tr("%1$ / %2$ mB/t", "%.2f".format(render.flow), render.demand))
        if (diagram) {
            drawRect(cx-68,cy-68,cx+69,cy+69,-1)
            drawRect(cx-68,cy-68,cx+68,cy+68,0xFF373737.toInt())
            drawRect(cx-67,cy-67,cx+68,cy+68,0xFF737373.toInt())
            if (rectangle) {
                drawRect(cx-draft.west*4,cy-draft.north*4,cx+draft.east*4,cy+draft.south*4,blue)
                drawString(column,43,tr("Left: %1$ m",draft.west))
                drawString(column,58,tr("Right: %1$ m",draft.east))
                drawString(column,73,tr("Top: %1$ m",draft.north))
                drawString(column,88,tr("Bottom: %1$ m",draft.south))
            } else {
                glPushAttrib(GL_ENABLE_BIT or GL_CURRENT_BIT)
                glDisable(GL_TEXTURE_2D)
                glDisable(GL_CULL_FACE)
                glColor3f(.15f,.51f,.8f)
                glBegin(GL_TRIANGLE_FAN)
                glVertex2i(cx,cy)
                for (i in 0..draft.arc) {
                    val p = point(draft.start+i,56)
                    glVertex2i(p.first,p.second)
                }
                glEnd()
                glPopAttrib()
                for (i in 0 until 360 step 15) {
                    val (px,py) = point(i,56)
                    drawRect(px-1,py-1,px+1,py+1,-1)
                }
                val north = point(0,42)
                drawCenteredString(fontRendererObj,tr("N"),north.first,north.second-4,0xFFFFFF)
                drawString(column,45,tr("%1$°",draft.arc))
                drawString(column,61,tr("Range: %1$ m",draft.radius))
            }
            drawRect(cx-2,cy-2,cx+3,cy+3,-1)
            handles().forEachIndexed { index,(px,py) ->
                drawRect(px-4,py-4,px+5,py+5,if (index==drag || index==0) gold else -1)
            }
        }
    }

    private fun applyChanges() {
        render.clientSendString(1,draft.copy(channel=channel.text.trim()).encode())
        mc.thePlayer.closeScreen()
    }

    override fun mouseClicked(x: Int, y: Int, button: Int) {
        super.mouseClicked(x,y,button)
        if (button != 0) return
        if (circle || rectangle) {
            val points = handles()
            fun distance(i: Int) = hypot((x-points[i].first).toDouble(),(y-points[i].second).toDouble())
            drag = points.indices.minByOrNull { distance(it) }?.takeIf { distance(it) <= 8 } ?: -1
        }
    }

    override fun mouseClickMove(x: Int, y: Int, button: Int, elapsed: Long) {
        if (drag < 0) return super.mouseClickMove(x, y, button, elapsed)
        val dx = x-cx
        val dy = y-cy
        if (circle) {
            val angle = Math.floorMod((Math.toDegrees(atan2(dx.toDouble(),-dy.toDouble()))+facing).roundToInt(),360)
            val start = if (drag == 0) angle else draft.start
            val end = if (drag == 1) angle else draft.start+draft.arc
            draft = draft.copy(start=start,arc=Math.floorMod(end-start-1,360)+1)
        } else {
            fun side(pixels: Int, opposite: Int) = (pixels/4).coerceIn(if (opposite==0) 1 else 0,16)
            draft = when (drag) {
                0 -> draft.copy(west=side(-dx,draft.east))
                1 -> draft.copy(east=side(dx,draft.west))
                2 -> draft.copy(north=side(-dy,draft.south))
                else -> draft.copy(south=side(dy,draft.north))
            }
        }
    }

    override fun mouseMovedOrUp(x: Int,y: Int,button: Int) {
        drag = -1
        super.mouseMovedOrUp(x, y, button)
    }
    override fun keyTyped(c: Char,key: Int) {
        if (key == Keyboard.KEY_RETURN) return applyChanges()
        super.keyTyped(c,key)
    }
}
