package mods.eln.sixnode.plc

import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.sixnode.lampsocket.LampSocketRender
import mods.eln.sixnode.lampsocket.objrender.Fixture
import mods.eln.sixnode.lampsocket.objrender.LampSocketSuspendedObjRender
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin

internal const val MAX_LAMPS = 16

internal class ShaderLamp(
    val x: Double, val y: Double, val z: Double, val level: Int, val technology: String,
    val axis: DoubleArray = DoubleArray(3), val slope: Float = 0f, val reach: Float = 7f, val tint: Int? = null,
    val emission: Float = level.toFloat(),
    val panels: FloatArray = FloatArray(0)
) {
    fun distanceSquared(a: Double, b: Double, c: Double) =
        (a-x)*(a-x) + (b-y)*(b-y) + (c-z)*(c-z)

    fun write(out: FloatBuffer) {
        out.put(x.toFloat()).put(y.toFloat()).put(z.toFloat()).put(reach)
        for (component in axis) out.put(component.toFloat())
        out.put(slope)
        val rgb = tint ?: when (technology) {
            "incandescent", "carbon" -> 0xffb875
            "farming" -> 0xff99ce
            else -> 0xf2f7ff
        }
        val scale = emission.coerceIn(0f, 15f) / (15f * 255f)
        out.put((rgb shr 16) * scale).put((rgb shr 8 and 255) * scale).put((rgb and 255) * scale).put(0f)
    }
}

internal fun LampSocketRender.shaderLamp(): ShaderLamp = socketLight(
    tileEntity.xCoord, tileEntity.yCoord, tileEntity.zCoord, side, front ?: LRDU.Left,
    descriptor.renderType as? Fixture, projectionRotationAngle, lightValue,
    lampDescriptor?.lampData?.technology?.lampType ?: "led",
    (descriptor.renderType as? LampSocketSuspendedObjRender)?.drop ?: .25, white?.rgb,
    white?.let { (baseLight * it.intensity(signalPercent)).toFloat() } ?: lightValue.toFloat()
)

internal fun socketLight(x: Int, y: Int, z: Int, side: Direction, front: LRDU, fixture: Fixture?,
                         angle: Double, level: Int, technology: String, drop: Double, tint: Int? = null,
                         emission: Float = level.toFloat()): ShaderLamp {
    // Local X starts at the support. Match the model pivot and the server's beam rotation.
    val tilt = if (fixture == Fixture.SPOT || fixture == Fixture.FLOOD) Math.toRadians(angle) else 0.0
    val axis = doubleArrayOf(cos(tilt), -sin(tilt), 0.0)
    val offset = when (fixture) {
        Fixture.HIGH_BAY -> doubleArrayOf(10.2/16 - .5, .5, 0.0)
        Fixture.RECESSED -> doubleArrayOf(.24/16 - .5, 0.0, 0.0)
        Fixture.SPOT, Fixture.FLOOD -> doubleArrayOf(6.0/16 - .5, 0.0, 0.0)
        else -> doubleArrayOf(drop - .5, 0.0, 0.0)
    }
    for (v in arrayOf(axis, offset)) {
        front.rotateOnXnLeft(v)
        side.rotateFromXN(v)
    }
    val slope = when (fixture) {
        Fixture.SPOT -> .38f
        Fixture.RECESSED -> .55f
        Fixture.FLOOD -> .95f
        Fixture.HIGH_BAY -> 1.35f
        Fixture.WALL -> {
            axis[0] = 0.0
            axis[1] = 1.0
            axis[2] = 0.0
            -.65f // symmetric up/down beams
        }
        null -> 0f
    }
    val reach = when (fixture) {
        Fixture.FLOOD -> 18f
        Fixture.HIGH_BAY, Fixture.SPOT -> 12f
        Fixture.WALL -> 5f
        else -> 7f
    }
    return ShaderLamp(x + .5 + offset[0], y + .5 + offset[1], z + .5 + offset[2],
        level, technology, axis, slope, reach, tint, emission)
}

// The shaft contains invisible space blocks. Supply the moving opaque surfaces
// in KUDA's lamp-relative plane format before probing the surrounding world.
internal fun mods.eln.lift.LiftTile.cabinLamp(partial: Float): ShaderLamp {
    val offset = renderOffset(partial)
    val x = east - .235
    val y = roof + offset - .10
    val z = (north + south) * .5
    val faces = FloatBuffer.allocate(LAMP_FACES * 8)
    fun plane(axis: Int, distance: Double, u: Double, v: Double, endU: Double, endV: Double) {
        if (faces.remaining() < 8) return
        faces.put(axis.toFloat()).put(distance.toFloat()).put(if (distance < 0) -1f else 1f).put(0f)
        faces.put(u.toFloat()).put(v.toFloat()).put(endU.toFloat()).put(endV.toFloat())
    }
    // A closed landing door also shields a panoramic or open freight cabin.
    for (d in doors) {
        if (d.y >= roof || d.y+d.height <= travel.level || open(d)>0 || decor.doors[d.y]?.glass==true) continue
        val low=d.y-y
        val high=low+d.height
        if (d.side<2) plane(2, (if(d.side==0) north-.41 else south+.41)-z,
            d.start-x, low, d.start+d.width-x, high)
        else plane(0, (if(d.side==2) west-.41 else east+.41)-x,
            low, d.start-z, high, d.start+d.width-z)
    }
    cabin { q ->
        val low = q.minY + offset - y
        val high = q.maxY + offset - y
        if (q.maxY <= travel.level) {
            if (decor.cabin[4]?.glass != true)
                plane(1, high, q.minZ-z, q.minX-x, q.maxZ-z, q.maxX-x)
        } else if (q.minY < roof - .01) {
            val side = if (q.maxX-q.minX > q.maxZ-q.minZ) {
                if (q.minZ == north.toDouble()) 0 else 1
            } else if (q.minX == west.toDouble()) 2 else 3
            val finish = decor.cabin[side]
            if (finish?.glass == true || (finish == null && style != 0)) return@cabin
            if (side < 2) plane(2, (if (side == 0) q.maxZ else q.minZ)-z, q.minX-x, low, q.maxX-x, high)
            else plane(0, (if (side == 2) q.maxX else q.minX)-x, low, q.minZ-z, high, q.maxZ-z)
        }
    }
    return ShaderLamp(x, y, z, emission, "led", doubleArrayOf(0.0, -1.0, 0.0), 1.65f,
        (travel.height + 3f).coerceIn(5f, 12f), if (power) 0xfff9d1 else 0xff4420,
        panels = faces.array().copyOf(faces.position()))
}

// Client layout changes arrive as full packets. Motion packets only affect these dynamic inputs.
internal class CabinLightCache {
    private var revision=-1
    private var opening=-1
    private var level=Double.NaN
    private var lamp:ShaderLamp?=null
    fun get(tile:mods.eln.lift.LiftTile,partial:Float):ShaderLamp {
        val old=lamp
        if(old!=null && revision==tile.layoutRevision && opening==tile.travel.opening &&
            level==tile.travel.level && old.level==tile.emission &&
            old.y==tile.roof+tile.renderOffset(partial)-.10) return old
        revision=tile.layoutRevision
        opening=tile.travel.opening
        level=tile.travel.level
        return tile.cabinLamp(partial).also { lamp=it }
    }
}
