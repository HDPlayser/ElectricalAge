package mods.eln.sixnode.plc

internal data class Cell(val x: Int, val y: Int)

internal data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val size get() = ScreenSize(right - left + 1, bottom - top + 1)
    operator fun contains(cell: Cell) = cell.x in left..right && cell.y in top..bottom

    companion object {
        fun bounds(cells: Collection<Cell>) = Area(cells.minOf { it.x }, cells.minOf { it.y },
            cells.maxOf { it.x }, cells.maxOf { it.y })

        // Missing cells inside the committed rectangle are holes, not pending additions.
        fun resolve(cells: Set<Cell>, previous: Area?): Area? {
            val full = bounds(cells)
            if (full.size.width.toLong() * full.size.height == cells.size.toLong()) return full
            val existing = cells.filter { previous != null && it in previous }
            if (existing.isEmpty()) return null
            var area = bounds(existing)
            while (true) {
                val a = area
                fun column(x: Int) = (a.top..a.bottom).all { Cell(x, it) in cells }
                fun row(y: Int) = (a.left..a.right).all { Cell(it, y) in cells }
                area = when {
                    column(a.left - 1) -> a.copy(left = a.left - 1)
                    column(a.right + 1) -> a.copy(right = a.right + 1)
                    row(a.top - 1) -> a.copy(top = a.top - 1)
                    row(a.bottom + 1) -> a.copy(bottom = a.bottom + 1)
                    else -> return a
                }
            }
        }
    }
}

// Expand only the model's glass opening past internal cuts. The logical
// viewport still ends exactly at the block edge, so pixels are never repeated.
internal class PanelEdges(column: Int, row: Int, size: ScreenSize) {
    val left = if (column == 0) 0.07 else 0.0
    val right = if (column == size.width - 1) 0.93 else 1.0
    val top = if (row == 0) 0.08 else 0.0
    val bottom = if (row == size.height - 1) 0.81 else 1.0

    val glassLeft = if (left == 0.0) -0.02 else left
    val glassRight = if (right == 1.0) 1.02 else right
    val glassTop = if (top == 0.0) -0.02 else top
    val glassBottom = if (bottom == 1.0) 1.02 else bottom
    val hasFrame = left > 0 || right < 1 || top > 0 || bottom < 1
}
