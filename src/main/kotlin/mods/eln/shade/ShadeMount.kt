package mods.eln.shade

import kotlin.math.ceil

// Metadata 0..3 belongs to the original ceiling-mounted housings.
// Wall-mounted housings use bit 2 and face away from the supporting wall.
internal const val ROOF_REACH = 16
internal const val GUIDE_HALF_DEPTH = 0.11
internal const val WALL_OFFSET = 0.5 - GUIDE_HALF_DEPTH

// Local +Z points away from the player, towards the wall.
internal fun curtainCenter(orientation: Int) = when (orientation and 3) {
    0, 3 -> 0.5 + WALL_OFFSET
    else -> 0.5 - WALL_OFFSET
}
internal enum class ShadeMount(val dx: Int, val dy: Int, val dz: Int) {
    VERTICAL(0, -1, 0), NORTH(0, 0, -1), EAST(1, 0, 0), SOUTH(0, 0, 1), WEST(-1, 0, 0);

    val horizontal get() = this != VERTICAL

    companion object {
        fun fromMeta(meta: Int) = when (meta) {
            4 -> NORTH
            5 -> EAST
            6 -> SOUTH
            7 -> WEST
            else -> VERTICAL
        }

        fun placement(face: Int) = when (face) {
            2 -> 4
            5 -> 5
            3 -> 6
            4 -> 7
            else -> 0
        }
    }
}

// Horizontal cells store direction in two bits and extension in quarters.
internal fun roofMeta(distance: Double, cell: Int, orientation: Int): Int? {
    val depth = ceil((distance - (cell - 1)) * 4 - 1e-9).toInt()
    if (depth <= 0) return null
    return (depth.coerceAtMost(4) - 1) * 4 + (orientation and 3)
}
