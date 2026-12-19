package mods.eln.sixnode.plc

import mods.eln.i18n.I18N.tr
import mods.eln.misc.Direction
import mods.eln.node.six.SixNodeDescriptor
import mods.eln.node.six.SixNodeEntity
import mods.eln.sixnode.electricalmath.ElectricalMathRender
import net.minecraft.client.gui.inventory.GuiContainer
import net.minecraft.entity.player.EntityPlayer
import org.lwjgl.input.Keyboard
import org.lwjgl.input.Mouse
import kotlin.math.roundToInt
import java.io.DataInputStream

class PlcRender(tile: SixNodeEntity, side: Direction, descriptor: SixNodeDescriptor) :
    ElectricalMathRender(tile, side, descriptor) {
    var source = ""
    var fault = false
    @Volatile var logLines = emptyList<String>()
        private set

    override fun serverPacketUnserialize(stream: DataInputStream?) {
        if (stream != null) logLines = PlcLog.read(stream)
    }

    override fun readProcessorState(stream: DataInputStream) {
        source = stream.readUTF()
        fault = stream.readBoolean()
    }

    override fun newGuiDraw(side: Direction, player: EntityPlayer) = PlcGui(this)
}

class PlcGui(private val render: PlcRender) : GuiContainer(PlcContainer(null)) {
    private val editorWidth get() = width - PlcMonitor.panelWidth(width)
    private var code = render.source
    private var cursor = code.length
    private var selected = false
    private var error = 0
    private val viewport = PlcViewport()
    private val firstLine get() = viewport.first
    private val rows get() = ((height - 50) / 11).coerceAtLeast(1)
    private var logOffset = 0
    private var coloredSource: String? = null
    private var syntax = emptyList<IntArray>()
    private var offset = 0
    private var completion: PlcCompletion? = null
    private var choice = 0

    private fun suggest(force: Boolean) {
        choice = 0
        completion = PlcCompletion(code, cursor, force).takeIf { it.choices.isNotEmpty() }
    }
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
        val header = if (editorWidth >= 260) tr("PLC editor  |  Ctrl+S to apply  |  Esc to close") else tr("PLC  |  Ctrl+S to apply")
        font.drawString(font.trimStringToWidth(header, editorWidth - 18), 12, 12, 0x8EE7FF)
        val lines = code.split('\n')
        viewport.update(row, lines.size, rows)
        if (coloredSource != code) {
            syntax = PlcSyntax.colors(code)
            coloredSource = code
        }
        offset = offset.coerceAtMost(column)
        while (font.getStringWidth(lines[row].substring(offset, column)) > editorWidth - 56 && offset < column) offset++
        for (i in firstLine until minOf(firstLine + rows, lines.size)) {
            val top = 28 + (i - firstLine) * 11
            if (selected || i == row) drawRect(10, top - 1, editorWidth - 10, top + 9, if (selected) 0xFF23527A.toInt() else 0xFF203344.toInt())
            font.drawString((i + 1).toString(), 12, top, if (i + 1 == error) 0xFF7777 else 0x7794AA)
            val visible = font.trimStringToWidth(lines[i].drop(offset), editorWidth - 54)
            var start = 0
            var left = 40
            while (start < visible.length) {
                val color = syntax[i][offset + start]
                var end = start + 1
                while (end < visible.length && syntax[i][offset + end] == color) end++
                val part = visible.substring(start, end)
                font.drawString(part, left, top, color)
                left += font.getStringWidth(part)
                start = end
            }
            if (i == row && !selected) {
                val cx = 40 + font.getStringWidth(lines[i].substring(offset, column))
                drawRect(cx, top - 1, cx + 1, top + 9, -1)
            }
        }
        completion?.let { menu ->
            val count = minOf(6, menu.choices.size)
            val start = (choice - count + 1).coerceAtLeast(0)
            val popupWidth = minOf(editorWidth - 24, 12 + menu.choices.maxOf { font.getStringWidth(it.label) })
            val left = minOf(editorWidth - popupWidth - 12, 40 + font.getStringWidth(lines[row].substring(offset, column)))
            val caret = 28 + (row - firstLine) * 11
            val top = if (caret + 13 + count * 11 < height - 23) caret + 12 else caret - count * 11 - 3
            drawRect(left, top - 1, left + popupWidth, top + count * 11 + 1, 0xFF425870.toInt())
            for (i in 0 until count) {
                val yPos = top + i * 11
                drawRect(left + 1, yPos, left + popupWidth - 1, yPos + 11,
                    if (start + i == choice) 0xFF255B83.toInt() else 0xFF142434.toInt())
                font.drawString(font.trimStringToWidth(menu.choices[start + i].label, popupWidth - 10),
                    left + 5, yPos + 2, 0xE2F0FF)
            }
        }
        val status = when {
            completion != null -> tr("Tab to insert  |  Esc to dismiss")
            error < 0 -> tr("Program too long (4096 characters).")
            error > 0 -> tr("Syntax error on line %1$", error)
            code != render.source -> tr("Unsaved changes")
            render.fault -> tr("PLC stopped (arithmetic error or overload).")
            code.isBlank() -> tr("Ctrl+Space for suggestions")
            else -> tr("Running")
        }
        font.drawString(font.trimStringToWidth(status, editorWidth - 16), 12, height - 20, if (error != 0 || render.fault) 0xFF8877 else 0x85DBAC)
        drawMonitor(x, y)
    }

    private fun drawMonitor(mouseX: Int, mouseY: Int) {
        val left = editorWidth
        val font = fontRendererObj
        val values = (inventorySlots as PlcContainer).readings
        val cells = width - 122
        val rowHeight = ((height - 136) / 16).coerceIn(9, 14)
        val inputColor = 0x8EE7FF
        val outputColor = 0xFFBD70
        drawRect(left, 8, width - 8, height - 8, 0xFF182634.toInt())
        font.drawString(tr("Inputs"), left + 5, 13, inputColor)
        font.drawString(tr("Outputs"), left + 53, 13, outputColor)
        font.drawString("V", width - 21, 13, 0xE2F0FF)
        for (port in 0..3) {
            font.drawString(('A' + port).toString(), cells + port * 28 + 7, 27, 0xE2F0FF)
        }
        var detail = ""
        for (color in 0..15) {
            val y = 39 + color * rowHeight
            val hover = mouseY in y until y + rowHeight && mouseX in left until width - 8
            if (hover || color % 2 == 0) drawRect(left + 1, y - 1, width - 9, y + rowHeight - 1,
                if (hover) 0xFF31506A.toInt() else 0xFF11202F.toInt())
            drawRect(left + 4, y, left + 12, y + 8, 0xFF78899A.toInt())
            drawRect(left + 5, y + 1, left + 11, y + 7, PlcMonitor.colors[color] or 0xFF000000.toInt())
            val name = PlcMonitor.names[color]
            if (cells - left > 20) font.drawString(name, left + 16, y, 0xC1D0DB)
            if (hover) detail = name
            for (port in 0..3) {
                val x = cells + port * 28
                val size = (inventorySlots as PlcContainer).sizes[port]
                if (size == MONITOR_PORT) {
                    if (color == 0) font.drawString(tr("MON"), x, y, 0x55FFBB)
                    continue
                }
                if (size >= 0) {
                    if (color == 0) font.drawString(tr("LED"), x, y, 0x55FFBB)
                    if (color == 1) font.drawString(size.toString(), x, y, 0x55FFBB)
                    continue
                }
                val reading = values[port * 16 + color]
                val ink = if (reading < 0) outputColor else inputColor
                font.drawString(PlcMonitor.volts(reading), x, y, ink)
                if (hover && mouseX in x until x + 28 && reading != Int.MIN_VALUE) {
                    val percent = (PlcMonitor.level(reading) * 1000).roundToInt()
                    detail = "${'A' + port}.$name  ${percent / 10}.${percent % 10}%"
                }
            }
        }
        val logTop = 42 + 16 * rowHeight
        drawRect(left + 3, logTop, width - 11, height - 10, 0xFF0D1722.toInt())
        font.drawString(tr("Log"), left + 6, logTop + 3, 0x8EE7FF)
        font.drawString(detail, width - 14 - font.getStringWidth(detail), logTop + 3, 0xE2F0FF)
        val lines = render.logLines
        val visible = ((height - logTop - 25) / 10).coerceIn(1, LOG_LINES)
        logOffset = logOffset.coerceIn(0, (lines.size - visible).coerceAtLeast(0))
        for (i in 0 until minOf(visible, lines.size)) {
            val line = lines[lines.lastIndex - logOffset - i]
            val y = height - 21 - i * 10
            val available = width - left - 21
            val cropped = font.getStringWidth(line) > available
            val label = if (cropped) font.trimStringToWidth(line, available - 8) + "..." else line
            font.drawString(label, left + 6, y, if (i == 0) 0xA6E5B8 else 0xB1C2D3)
            if (cropped && mouseX in left until width - 8 && mouseY in y until y + 10) {
                drawHoveringText(font.listFormattedStringToWidth(line, width / 2 - 20), mouseX, mouseY, font)
            }
        }
    }

    override fun handleMouseInput() {
        super.handleMouseInput()
        val wheel = Mouse.getEventDWheel()
        if (wheel == 0) return
        val direction = if (wheel > 0) -1 else 1
        if (Mouse.getEventX() * width / mc.displayWidth >= editorWidth) {
            logOffset -= direction
            return
        }
        completion = null
        viewport.scroll(direction * 3, 1 + code.count { it == '\n' }, rows)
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
        completion = null
        if (x >= editorWidth || button != 0 || y < 28 || y >= height - 21) return
        val lines = code.split('\n')
        val line = minOf(lines.lastIndex, firstLine + (y - 28) / 11)
        val start = minOf(offset, lines[line].length)
        cursor = lines.take(line).sumOf { it.length + 1 } + start +
            fontRendererObj.trimStringToWidth(lines[line].drop(start), (x - 40).coerceAtLeast(0)).length
        selected = false
    }

    override fun keyTyped(c: Char, key: Int) {
        viewport.followCursor()
        if (key == Keyboard.KEY_PRIOR || key == Keyboard.KEY_NEXT) {
            completion = null
            viewport.scroll(if (key == Keyboard.KEY_PRIOR) -rows else rows, code.split('\n').size, rows)
            return
        }
        error = 0
        val menu = completion
        if (menu != null) {
            val size = menu.choices.size
            when (key) {
                Keyboard.KEY_UP -> { choice = (choice + size - 1) % size; return }
                Keyboard.KEY_DOWN -> { choice = (choice + 1) % size; return }
                Keyboard.KEY_ESCAPE -> { completion = null; return }
                Keyboard.KEY_TAB, Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER -> {
                    val result = menu.apply(menu.choices[choice])
                    completion = null
                    if (result == null) error = -1 else {
                        code = result.first
                        cursor = result.second
                    }
                    return
                }
            }
            completion = null
        }
        if (key == Keyboard.KEY_ESCAPE) { mc.thePlayer.closeScreen(); return }
        val altGr = Keyboard.isKeyDown(Keyboard.KEY_RMENU) ||
            (isCtrlKeyDown() && Keyboard.isKeyDown(Keyboard.KEY_LMENU))
        if (altGr || c in "{}[]\\|@~") {
            val input = plcAltGrCharacter(c, key)
            if (input != null) insert(input.toString())
            return
        }
        if (isCtrlKeyDown()) {
            when (key) {
                Keyboard.KEY_SPACE -> if (!selected) suggest(true)
                Keyboard.KEY_A -> selected = true
                Keyboard.KEY_C -> setClipboardString(code)
                Keyboard.KEY_V -> insert(getClipboardString().replace("\r", "").replace("\t", "    ").filter(::plcCharacter))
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
            else -> if (plcCharacter(c)) insert(c.toString()) else return
        }
        selected = false
        if (c.isLetterOrDigit() || c == '_' || c == '.' || key == Keyboard.KEY_BACK) suggest(false)
    }
}

// LWJGL can report Ctrl+Alt and a missing character for German AltGr combinations.
internal fun plcAltGrCharacter(c: Char, key: Int): Char? = when {
    c in ' '..'~' && c !in "7890" -> c
    key == Keyboard.KEY_7 -> '{'
    key == Keyboard.KEY_8 -> '['
    key == Keyboard.KEY_9 -> ']'
    key == Keyboard.KEY_0 -> '}'
    else -> null
}
