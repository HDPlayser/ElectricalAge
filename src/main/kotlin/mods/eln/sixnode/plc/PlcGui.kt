package mods.eln.sixnode.plc

import mods.eln.i18n.I18N.tr
import mods.eln.misc.Direction
import mods.eln.node.six.SixNodeDescriptor
import mods.eln.node.six.SixNodeEntity
import mods.eln.sixnode.electricalmath.ElectricalMathRender
import net.minecraft.client.gui.inventory.GuiContainer
import net.minecraft.entity.player.EntityPlayer
import org.lwjgl.input.Keyboard
import java.io.DataInputStream

class PlcRender(tile: SixNodeEntity, side: Direction, descriptor: SixNodeDescriptor) :
    ElectricalMathRender(tile, side, descriptor) {
    var source = ""
    var fault = false

    override fun readProcessorState(stream: DataInputStream) {
        source = stream.readUTF()
        fault = stream.readBoolean()
    }

    override fun newGuiDraw(side: Direction, player: EntityPlayer) = PlcGui(this)
}

class PlcGui(private val render: PlcRender) : GuiContainer(PlcContainer(null)) {
    private var code = render.source
    private var cursor = code.length
    private var selected = false
    private var error = 0
    private var firstLine = 0
    private var offset = 0
    private val row get() = code.take(cursor).count { it == '\n' }
    private val column get() = code.take(cursor).substringAfterLast('\n').length

    override fun initGui() {
        super.initGui()
        Keyboard.enableRepeatEvents(true)
    }

    override fun onGuiClosed() {
        Keyboard.enableRepeatEvents(false)
        super.onGuiClosed()
    }

    override fun drawGuiContainerBackgroundLayer(partial: Float, x: Int, y: Int) {}

    override fun drawScreen(x: Int, y: Int, partial: Float) {
        drawDefaultBackground()
        drawRect(6, 6, width - 6, height - 6, 0xF0111924.toInt())
        val font = fontRendererObj
        font.drawString(tr("PLC editor  |  Ctrl+S to apply  |  Esc to close"), 12, 12, 0x8EE7FF)
        val lines = code.split('\n')
        val rows = ((height - 50) / 11).coerceAtLeast(1)
        firstLine = firstLine.coerceIn((row - rows + 1).coerceAtLeast(0), row)
        offset = offset.coerceAtMost(column)
        while (font.getStringWidth(lines[row].substring(offset, column)) > width - 56 && offset < column) offset++
        for (i in firstLine until minOf(firstLine + rows, lines.size)) {
            val top = 28 + (i - firstLine) * 11
            if (selected || i == row) drawRect(10, top - 1, width - 10, top + 9, if (selected) 0xFF23527A.toInt() else 0xFF203344.toInt())
            font.drawString((i + 1).toString(), 12, top, if (i + 1 == error) 0xFF7777 else 0x7794AA)
            font.drawString(font.trimStringToWidth(lines[i].drop(offset), width - 54), 40, top, 0xE2F0FF)
            if (i == row && !selected) {
                val cx = 40 + font.getStringWidth(lines[i].substring(offset, column))
                drawRect(cx, top - 1, cx + 1, top + 9, -1)
            }
        }
        val status = when {
            error < 0 -> tr("Program too long (4096 characters).")
            error > 0 -> tr("Syntax error on line %1$", error)
            code != render.source -> tr("Unsaved changes")
            render.fault -> tr("PLC stopped (arithmetic error or overload).")
            code.isBlank() -> tr("No program")
            else -> tr("Running")
        }
        font.drawString(status, 12, height - 20, if (error != 0 || render.fault) 0xFF8877 else 0x85DBAC)
    }

    private fun insert(s: String) {
        if (s.length + (if (selected) 0 else code.length) > SOURCE_LIMIT) {
            error = -1
            return
        }
        if (selected) { code = ""; cursor = 0 }
        code = code.replaceRange(cursor, cursor, s)
        cursor += s.length
        selected = false
    }

    override fun mouseClicked(x: Int, y: Int, button: Int) {
        if (button != 0 || y < 28 || y >= height - 21) return
        val lines = code.split('\n')
        val line = minOf(lines.lastIndex, firstLine + (y - 28) / 11)
        val start = minOf(offset, lines[line].length)
        cursor = lines.take(line).sumOf { it.length + 1 } + start +
            fontRendererObj.trimStringToWidth(lines[line].drop(start), (x - 40).coerceAtLeast(0)).length
        selected = false
    }

    override fun keyTyped(c: Char, key: Int) {
        error = 0
        if (key == Keyboard.KEY_ESCAPE) { mc.thePlayer.closeScreen(); return }
        if (isCtrlKeyDown()) {
            when (key) {
                Keyboard.KEY_A -> selected = true
                Keyboard.KEY_C -> setClipboardString(code)
                Keyboard.KEY_V -> insert(getClipboardString().replace("\r", "").replace("\t", "    ").filter { it == '\n' || it in ' '..'~' })
                Keyboard.KEY_S -> try {
                    PlcProgram(code)
                    render.clientSetString(1, code)
                } catch (e: PlcError) { error = e.line }
            }
            return
        }
        when (key) {
            Keyboard.KEY_LEFT -> cursor = (cursor - 1).coerceAtLeast(0)
            Keyboard.KEY_RIGHT -> cursor = (cursor + 1).coerceAtMost(code.length)
            Keyboard.KEY_HOME -> cursor -= column
            Keyboard.KEY_END -> cursor += code.drop(cursor).substringBefore('\n').length
            Keyboard.KEY_UP, Keyboard.KEY_DOWN -> {
                val lines = code.split('\n')
                val target = (row + if (key == Keyboard.KEY_UP) -1 else 1).coerceIn(lines.indices)
                cursor = lines.take(target).sumOf { it.length + 1 } + minOf(column, lines[target].length)
            }
            Keyboard.KEY_BACK -> if (selected) insert("") else if (cursor > 0) { code = code.removeRange(cursor - 1, cursor); cursor-- }
            Keyboard.KEY_DELETE -> if (selected) insert("") else if (cursor < code.length) code = code.removeRange(cursor, cursor + 1)
            Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER -> insert("\n")
            Keyboard.KEY_TAB -> insert("    ")
            else -> if (c in ' '..'~') insert(c.toString()) else return
        }
        selected = false
    }
}
