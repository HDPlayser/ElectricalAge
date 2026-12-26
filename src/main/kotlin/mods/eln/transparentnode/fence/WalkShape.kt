package mods.eln.transparentnode.fence

import mods.eln.misc.Direction
import mods.eln.node.transparent.TransparentNode
import mods.eln.node.transparent.TransparentNodeEntity
import net.minecraft.util.AxisAlignedBB
import net.minecraft.world.World
import kotlin.math.abs

enum class WalkKind { DECK, STAIRS, SUPPORT }
internal enum class RailMode { AUTO, ON, OFF;
    fun next() = entries[(ordinal + 1) % entries.size]
}

internal class WalkView(val kind: WalkKind, var up: Direction = Direction.XP) {
    var modes = 0

    fun mode(side: Direction) = RailMode.entries.getOrNull((modes ushr (2 * side.int)) and 3) ?: RailMode.AUTO
    fun set(side: Direction, mode: RailMode) {
        val shift = 2 * side.int
        modes = (modes and (3 shl shift).inv()) or (mode.ordinal shl shift)
    }

    fun rise(side: Direction) = if (kind == WalkKind.STAIRS && side == up) 1 else 0
    fun sloped(side: Direction) = kind == WalkKind.STAIRS && side != up && side != up.inverse

    // Both endpoints of an edge must coincide. A sloping edge only mates with a parallel flight.
    fun joins(side: Direction, dy: Int, other: WalkView): Boolean {
        if (kind == WalkKind.SUPPORT || other.kind == WalkKind.SUPPORT) return false
        if (sloped(side) || other.sloped(side.inverse)) return dy == 0 && up == other.up && kind == other.kind
        return rise(side) == dy + other.rise(side.inverse)
    }

    fun rail(side: Direction, other: WalkView?): Boolean {
        val own = mode(side)
        val effective = if (own == RailMode.AUTO && other != null) other.mode(side.inverse) else own
        if (other != null) {
            // The higher block owns a landing rail, otherwise the negative-coordinate block does.
            val dy = rise(side) - other.rise(side.inverse)
            return effective == RailMode.ON && (dy < 0 || dy == 0 && (side == Direction.XP || side == Direction.ZP))
        }
        return effective == RailMode.ON || effective == RailMode.AUTO && (kind == WalkKind.DECK || sloped(side))
    }
}

internal fun TransparentNodeEntity.walkView(): WalkView? =
    if (worldObj.isRemote) (elementRender as? WalkRender)?.view
    else ((node as? TransparentNode)?.element as? WalkElement)?.view

internal fun World.walkTile(x: Int, y: Int, z: Int): TransparentNodeEntity? =
    if (blockExists(x, y, z)) getTileEntity(x, y, z) as? TransparentNodeEntity else null

internal fun TransparentNodeEntity.joined(view: WalkView, side: Direction) =
    worldObj.joinedAt(xCoord, yCoord, zCoord, view, side)

internal fun World.joinedAt(xCoord: Int, yCoord: Int, zCoord: Int, view: WalkView, side: Direction): TransparentNodeEntity? {
    val d = side.toForge()
    val x = xCoord + d.offsetX
    val z = zCoord + d.offsetZ
    val high = view.rise(side)
    for (dy in high downTo if (view.sloped(side)) high else high - 1) {
        val tile = walkTile(x, yCoord + dy, z) ?: continue
        if (view.joins(side, dy, tile.walkView() ?: continue)) return tile
    }
    return null
}

internal fun TransparentNodeEntity.braced(): Boolean {
    val below = worldObj.walkTile(xCoord, yCoord - 1, zCoord)?.walkView()?.kind
    if (below == WalkKind.DECK) return false
    return below != WalkKind.SUPPORT || worldObj.walkTile(xCoord, yCoord - 2, zCoord)?.walkView()?.kind != WalkKind.DECK
}

internal fun selectedEdge(x: Float, z: Float): Direction =
    if (abs(x - .5f) > abs(z - .5f)) {
        if (x < .5f) Direction.XN else Direction.XP
    } else if (z < .5f) Direction.ZN else Direction.ZP

internal data class WalkPlacement(val side: Direction, val dy: Int)

internal fun WalkView.extension(kind: WalkKind, look: Direction, face: Direction, x: Float, z: Float): WalkPlacement {
    if (kind == WalkKind.SUPPORT || this.kind == WalkKind.SUPPORT)
        return WalkPlacement(face, face.toForge().offsetY)
    // The inside face of a railing points back into the walkway. Use its position instead.
    val edge = selectedEdge(x, z)
    val drop = if (kind == WalkKind.STAIRS && look == edge.inverse) 1 else 0
    return WalkPlacement(edge, rise(edge) - drop)
}

// Model units are sixteenths of a block, with the origin at the bottom centre.
internal fun walkBoxes(tile: TransparentNodeEntity, view: WalkView, accept: (AxisAlignedBB) -> Unit) {
    fun box(x: Double, z: Double, w: Double, depth: Double, low: Int, high: Int) {
        val cx = tile.xCoord + .5 + x / 16
        val cz = tile.zCoord + .5 + z / 16
        accept(AxisAlignedBB.getBoundingBox(cx-w/32, tile.yCoord+low/16.0, cz-depth/32,
            cx+w/32, tile.yCoord+high/16.0, cz+depth/32))
    }
    if (view.kind == WalkKind.SUPPORT) {
        for (x in listOf(-7.0, 7.0)) for (z in listOf(-7.0, 7.0)) box(x,z,1.5,1.5,0,16)
        if (tile.braced()) for (z in listOf(-7.0, 7.0)) {
            if (view.up == Direction.XP || view.up == Direction.XN) box(z,0.0,1.0,14.0,0,16)
            else box(0.0,z,14.0,1.0,0,16)
        }
        return
    }
    val u = view.up.toForge()
    if (view.kind == WalkKind.DECK) box(0.0,0.0,16.0,16.0,0,2)
    else for (i in 0..3) {
        val p = -6.0 + i*4
        box(p*u.offsetX,p*u.offsetZ,if (u.offsetX == 0) 16.0 else 4.0,
            if (u.offsetZ == 0) 16.0 else 4.0,i*4,4+i*4)
    }
    for (side in horizontal) {
        if (!view.rail(side, tile.joined(view, side)?.walkView())) continue
        val d = side.toForge()
        val slope = view.sloped(side)
        for (i in 0 until if (slope) 4 else 1) {
            val p = if (slope) -6.0+i*4 else 0.0
            val span = if (slope) 4.0 else 16.0
            val base = if (slope) 4+i*4 else 2+view.rise(side)*16
            box(7.5*d.offsetX+p*u.offsetX,7.5*d.offsetZ+p*u.offsetZ,
                if (d.offsetX == 0) span else 1.0, if (d.offsetZ == 0) span else 1.0,base,base+16)
        }
    }
}
