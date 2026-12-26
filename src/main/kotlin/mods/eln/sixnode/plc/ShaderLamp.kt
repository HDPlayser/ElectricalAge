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
    val emission: Float = level.toFloat()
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
