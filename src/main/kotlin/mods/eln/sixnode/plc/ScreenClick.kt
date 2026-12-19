package mods.eln.sixnode.plc

import mods.eln.misc.Coordinate
import mods.eln.misc.Direction
import net.minecraft.entity.player.EntityPlayer
import kotlin.math.*

internal data class ScreenClick(val targets: List<String>, val x: Int, val y: Int)
internal const val PANEL_DEPTH = 0.076

// Vanilla rounds placement hits to sixteenths. Intersect the actual screen plane instead.
internal fun ScreenPanel.rightClick(player: EntityPlayer, at: Coordinate, side: Direction): Boolean {
    val look = player.lookVec
    val x = player.posX - at.x
    val y = player.posY + player.eyeHeight - at.y
    val z = player.posZ - at.z
    val distance = when (side) {
        Direction.XN -> (x - PANEL_DEPTH) / -look.xCoord
        Direction.XP -> (1 - PANEL_DEPTH - x) / look.xCoord
        Direction.ZN -> (z - PANEL_DEPTH) / -look.zCoord
        Direction.ZP -> (1 - PANEL_DEPTH - z) / look.zCoord
        else -> return false
    }
    if (!distance.isFinite() || distance < 0) return false
    val u = when (side) {
        Direction.XN -> 1 - (z + distance * look.zCoord)
        Direction.XP -> z + distance * look.zCoord
        Direction.ZN -> x + distance * look.xCoord
        else -> 1 - (x + distance * look.xCoord)
    }
    return wall?.click(this, u, 1 - (y + distance * look.yCoord)) == true
}

internal fun MonitorFrame.hit(panel: ScreenPanel, u: Double, v: Double): ScreenClick? {
    val edges = PanelEdges(panel.column, panel.row, panel.size)
    if (u !in edges.left..edges.right || v !in edges.top..edges.bottom) return null
    val x = (panel.column + (u - edges.left) / (edges.right - edges.left)) * scale
    val y = (panel.row + (v - edges.top) / (edges.bottom - edges.top)) * scale
    val targets = ids.indices.reversed().mapNotNull { i ->
        if (drawings[i].contains(x, y)) ids[i] else null
    }
    if (targets.isEmpty()) return null
    return ScreenClick(targets, floor(x).toInt(), floor(y).toInt())
}

internal fun Drawing.contains(px: Double, py: Double): Boolean {
    if (!visible) return false
    val dx = px - x
    val dy = py - y
    val stroke = thickness.toDouble()
    return when (type) {
        Primitive.Text -> {
            // Dedicated servers lack FontRenderer. Approximate default glyph advances.
            var width = 0
            for (ch in text) width += when (ch) {
                '!', '.', ',', ':', ';', 'i', '|' -> 2
                'l' -> 3
                ' ', 'I', '[', ']', 't' -> 4
                'f', 'k', '<', '>' -> 5
                '@', '~' -> 7
                else -> 6
            }
            dx >= 0 && dx < width * stroke / 9 && dy >= 0 && dy < stroke
        }
        Primitive.Line -> {
            val a = endX.toDouble() - x
            val b = endY.toDouble() - y
            val length = hypot(a, b)
            if (length == 0.0) dx in 0.0..1.0 && abs(dy) <= stroke / 2
            else (dx * a + dy * b) / length in 0.0..length &&
                abs(dx * b - dy * a) <= length * stroke / 2
        }
        Primitive.Rect, Primitive.RectFilled -> {
            val horizontal = min(px - min(x, endX), max(x, endX) - px)
            val vertical = min(py - min(y, endY), max(y, endY) - py)
            val inset = min(horizontal, vertical)
            inset >= 0 && (type == Primitive.RectFilled || inset <= stroke)
        }
    }
}
