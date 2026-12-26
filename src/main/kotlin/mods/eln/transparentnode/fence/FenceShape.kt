package mods.eln.transparentnode.fence

import mods.eln.Eln
import mods.eln.ghost.GhostBlock
import mods.eln.misc.Direction
import mods.eln.node.transparent.TransparentNode
import mods.eln.node.transparent.TransparentNodeEntity
import net.minecraft.entity.Entity
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.DamageSource
import net.minecraft.util.MovingObjectPosition
import net.minecraft.util.Vec3
import net.minecraft.world.World

internal fun TransparentNodeEntity.hasFenceTop(): Boolean =
    worldObj.getBlock(xCoord, yCoord + 2, zCoord) === Eln.ghostBlock &&
        worldObj.getBlockMetadata(xCoord, yCoord + 2, zCoord) == GhostBlock.tFenceTop

internal fun TransparentNodeEntity.adjoiningFence(side: Direction): FenceView? {
    val d = side.toForge()
    val x = xCoord + d.offsetX
    val z = zCoord + d.offsetZ
    if (!worldObj.blockExists(x, yCoord, z)) return null
    val tile = worldObj.getTileEntity(x, yCoord, z) as? TransparentNodeEntity ?: return null
    return tile.fenceView()?.takeUnless { it.door }
}

// Old saves have only the middle ghost. Never replace existing blocks above them.
internal fun TransparentNodeEntity.syncFenceTop(element: FenceElement) {
    if (yCoord + 2 >= worldObj.height) return
    val present = hasFenceTop()
    if (present && !element.view.door) return
    val left = element.front.left()
    val right = element.front.right()
    val required = !element.view.door || adjoiningFence(left) != null || adjoiningFence(right) != null
    if (required == present) return
    val base = element.coordinate()
    val top = base.newWithOffset(0, 2, 0)
    if (required) {
        if (worldObj.isAirBlock(top.x, top.y, top.z)) {
            Eln.ghostManager.createGhost(top, base, element.transparentNodeDescriptor.ghostGroupUuid,
                Eln.ghostBlock, GhostBlock.tFenceTop)
        }
    } else {
        // A missing chunk is not evidence that the adjacent fence was removed.
        for (dir in listOf(left, right)) {
            val d = dir.toForge()
            if (!worldObj.blockExists(xCoord + d.offsetX, yCoord, zCoord + d.offsetZ)) return
        }
        if (Eln.ghostManager.getGhost(top)?.observatorCoordonate == base)
            Eln.ghostManager.removeGhostAndBlock(top)
    }
}

internal fun TransparentNodeEntity.fenceView(): FenceView? =
    if (worldObj.isRemote) (elementRender as? FenceRender)?.view
    else ((node as? TransparentNode)?.element as? FenceElement)?.view

internal val horizontal = listOf(Direction.XN, Direction.XP, Direction.ZN, Direction.ZP)

// Eln stores the face looking back at the player. The bracket leans along the placement gaze.
internal val FenceView.lean get() = front.inverse

internal data class WirePoint(val x: Double, val z: Double) {
    fun midpoint(other: WirePoint) = WirePoint((x + other.x) / 2, (z + other.z) / 2)

    fun shifted(side: Direction, distance: Double): WirePoint {
        val d = side.toForge()
        return WirePoint(x + d.offsetX * distance, z + d.offsetZ * distance)
    }

    // Clip a free end to the panel edge, including when the bracket leans along the run.
    fun edge(side: Direction) = if (side.toForge().offsetX == 0)
        WirePoint(x, 0.0).shifted(side, 8.0) else WirePoint(0.0, z).shifted(side, 8.0)
}

internal fun FenceView.anchor(offset: Double) = WirePoint(0.0, 0.0).shifted(lean, offset)

internal fun WirePoint.wireEnd(side: Direction, neighbor: FenceView?, offset: Double): WirePoint =
    if (neighbor?.kind == FenceKind.ELECTRIC)
        midpoint(neighbor.anchor(offset).shifted(side, 16.0))
    else edge(side)

// Each axis runs from its negative to its positive end. Only one post draws a shared sign.
internal fun signOffset(positive: Boolean, neighbor: FenceKind?): Double? = when {
    neighbor == FenceKind.ELECTRIC -> if (positive) 8.0 else null
    positive -> 4.0
    else -> -4.0
}

internal enum class DeckCorner(val dx: Int, val dz: Int, val angle: Float) {
    NW(-1, -1, 135f), NE(1, -1, 45f), SW(-1, 1, -135f), SE(1, 1, -45f)
}

// A diagonal half-panel ends at the corner of the fence block. Never cut across
// an existing arm or add a diagonal to a straight run alongside a platform.
internal inline fun forDeckCorners(tile: TransparentNodeEntity?, view: FenceView, sides: List<Direction>,
                                   accept: (DeckCorner) -> Unit) {
    if (tile == null || view.kind != FenceKind.PLAIN || sides.size >= 3) return
    for (corner in DeckCorner.entries) {
        val xSide = if (corner.dx < 0) Direction.XN else Direction.XP
        val zSide = if (corner.dz < 0) Direction.ZN else Direction.ZP
        if (xSide in sides || zSide in sides) continue
        val deck = tile.worldObj.walkTile(tile.xCoord + corner.dx, tile.yCoord, tile.zCoord + corner.dz)
        if (deck?.walkView()?.kind == WalkKind.DECK) accept(corner)
    }
}

internal fun arms(tile: TransparentNodeEntity?, view: FenceView): List<Direction> {
    if (tile == null || view.door) return listOf(view.front.left(), view.front.right())
    val adjacent = horizontal.filter { side ->
        val d = side.toForge()
        val w = tile.worldObj
        val x = tile.xCoord + d.offsetX
        val z = tile.zCoord + d.offsetZ
        val y = tile.yCoord
        if (!w.blockExists(x, y, z)) return@filter false
        val neighbor = w.getTileEntity(x, y, z) as? TransparentNodeEntity
        if (view.kind == FenceKind.PLAIN && neighbor?.walkView()?.kind == WalkKind.DECK) return@filter true
        val other = neighbor?.fenceView()
        if (other != null) !other.door || side == other.front.left() || side == other.front.right()
        else w.isSideSolid(x, y, z, d.opposite)
    }
    if (adjacent.isEmpty()) forDeckCorners(tile, view, adjacent) { return adjacent }
    return adjacent.ifEmpty { listOf(view.front.left(), view.front.right()) }
}

internal fun fenceBoxes(tile: TransparentNodeEntity, accept: (AxisAlignedBB) -> Unit) {
    val view = tile.fenceView() ?: return
    val top = tile.hasFenceTop()
    val height = if (top && !view.door) 3 else 2
    fun box(x: Double, z: Double, rx: Double, rz: Double, layers: IntRange = 0 until height) {
        val cx = tile.xCoord + 0.5 + x
        val cz = tile.zCoord + 0.5 + z
        for (layer in layers) {
            val y = tile.yCoord + layer.toDouble()
            accept(AxisAlignedBB.getBoundingBox(cx-rx, y, cz-rz, cx+rx, y+1, cz+rz))
        }
    }
    if (view.door) {
        val d = view.front.left().toForge()
        if (top) box(0.0, 0.0, if (d.offsetX == 0) .06 else .5, if (d.offsetZ == 0) .06 else .5, 2..2)
        if (!view.open) box(0.0, 0.0, if (d.offsetX == 0) .06 else .5, if (d.offsetZ == 0) .06 else .5)
        else {
            val front = view.front.toForge()
            box(d.offsetX*.45, d.offsetZ*.45, .05, .06)
            box(d.offsetX*.4 - front.offsetX*.4, d.offsetZ*.4 - front.offsetZ*.4,
                if (d.offsetX == 0) .4 else .04, if (d.offsetZ == 0) .4 else .04)
            box(-d.offsetX*.45, -d.offsetZ*.45, .05, .05)
        }
        return
    }
    val sides = arms(tile, view)
    forDeckCorners(tile, view, sides) { corner ->
        for (i in 0..3) {
            val distance = (i + .5) / 8
            box(corner.dx * distance, corner.dz * distance, .085, .085)
        }
    }
    for (side in sides) {
        val d = side.toForge()
        box(d.offsetX*.25, d.offsetZ*.25, if (d.offsetX == 0) .0625 else .25, if (d.offsetZ == 0) .0625 else .25)
    }
}

internal fun traceFence(tile: TransparentNodeEntity, y: Int, start: Vec3, end: Vec3): MovingObjectPosition? {
    var closest: MovingObjectPosition? = null
    var distance = Double.POSITIVE_INFINITY
    fenceBoxes(tile) { box ->
        if (box.minY != y.toDouble()) return@fenceBoxes
        val hit = box.calculateIntercept(start, end) ?: return@fenceBoxes
        val d = start.squareDistanceTo(hit.hitVec)
        if (d < distance) {
            distance = d
            closest = MovingObjectPosition(tile.xCoord, y, tile.zCoord, hit.sideHit, hit.hitVec)
        }
    }
    return closest
}

internal fun touchFence(world: World, x: Int, y: Int, z: Int, entity: Entity) {
    if (world.isRemote || entity !is EntityLivingBase) return
    val tile = world.getTileEntity(x, y, z) as? TransparentNodeEntity ?: return
    val element = (tile.node as? TransparentNode)?.element as? FenceElement ?: return
    if (element.view.kind == FenceKind.PLAIN) return
    val data = entity.entityData
    val now = world.totalWorldTime
    val key = "elnFenceHit"
    if (data.hasKey(key) && !canShock(now, data.getLong(key))) return
    val contact = entity.boundingBox.expand(.005, .005, .005)
    var damage = 0f
    fenceBoxes(tile) { box ->
        if (!box.intersectsWith(contact)) return@fenceBoxes
        val header = element.view.door && box.minY == y + 2.0
        if (header && tile.adjoiningFence(element.front.left())?.kind != FenceKind.ELECTRIC &&
            tile.adjoiningFence(element.front.right())?.kind != FenceKind.ELECTRIC) return@fenceBoxes
        damage = maxOf(damage, fenceDamage(if (header) element.railVoltage() else element.voltage()))
    }
    if (damage > 0 && entity.attackEntityFrom(DamageSource("electrical_cable"), damage)) data.setLong(key, now)
}
