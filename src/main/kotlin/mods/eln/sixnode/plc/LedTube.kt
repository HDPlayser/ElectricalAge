package mods.eln.sixnode.plc

import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.misc.LRDUMask
import mods.eln.node.six.SixNode
import mods.eln.node.six.SixNodeEntity
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MovingObjectPosition
import net.minecraft.util.Vec3

internal const val TUBE_RADIUS = 2.0 / 16.0

// Aligned windows never span chunk sections, even at negative coordinates.
// A zero length means the preceding renderer already covers this position.
internal const val TUBE_WINDOW = 8

internal inline fun tubeRunLength(position: Int, matches: (Int) -> Boolean): Int {
    val index = position and (TUBE_WINDOW - 1)
    if (index > 0 && matches(-1)) return 0
    var length = 1
    while (index + length < TUBE_WINDOW && matches(length)) length++
    return length
}

internal fun straightTubeAxis(arms: List<LRDU>, links: LRDUMask, diffuse: Boolean, pixels: IntArray): LRDU? {
    if (!diffuse || arms.size != 2 || arms[0].inverse() != arms[1] ||
        !links[arms[0]] || !links[arms[1]] || pixels.any { it != pixels[0] }) return null
    // Suspended tubes mount on YP. Up and Right point toward positive X and Z.
    return if (LRDU.Up in arms) LRDU.Up else LRDU.Right
}

internal fun tubeArms(links: LRDUMask, front: LRDU): List<LRDU> =
    if (links.mask == 0) listOf(front, front.inverse()) else stripArms(links, front, front.inverse())

internal class TubeShape(val controller: Boolean, val arms: List<LRDU>) {
    fun boxes(x: Int, y: Int, z: Int) = arms.map { arm ->
        val dir = Direction.YP.applyLRDU(arm)
        AxisAlignedBB.getBoundingBox(
            x + if (dir == Direction.XN) 0.0 else 0.375, y + 1.0 - 2 * TUBE_RADIUS,
            z + if (dir == Direction.ZN) 0.0 else 0.375,
            x + if (dir == Direction.XP) 1.0 else 0.625, y + 1.0,
            z + if (dir == Direction.ZP) 1.0 else 0.625
        )
    }

    fun hit(x: Int, y: Int, z: Int, start: Vec3, end: Vec3): MovingObjectPosition? {
        val closest = boxes(x, y, z).mapNotNull { it.calculateIntercept(start, end) }
            .minByOrNull { it.hitVec.squareDistanceTo(start) } ?: return null
        // Route controller interactions to its node slot. Tubes expose the real end for placement.
        val face = if (controller) Direction.YP.toSideValue() else closest.sideHit
        return MovingObjectPosition(x, y, z, face, closest.hitVec)
    }
}

internal fun SixNodeEntity.tubeShape(): TubeShape? {
    val slot = Direction.YP
    val controller: Boolean
    val front: LRDU
    val links: LRDUMask
    if (worldObj.isRemote) {
        val render = elementRenderList[slot.int] as? LedRender ?: return null
        if (!render.tubeMounted) return null
        controller = (render.sixNodeDescriptor as LedDescriptor).kind == LedKind.CONTROLLER
        front = render.front ?: LRDU.Left
        links = render.connectedSide
    } else {
        val six = node as? SixNode ?: return null
        val element = six.getElement(slot) as? LedElement ?: return null
        if (!element.tubeMounted) return null
        controller = element.kind == LedKind.CONTROLLER
        front = element.front
        links = six.lrduElementMask[slot] ?: return null
    }
    return TubeShape(controller, if (controller) listOf(front, front.inverse()) else tubeArms(links, front))
}
