package mods.eln.transparentnode

import mods.eln.misc.StaticGeometry
import org.lwjgl.opengl.GL11.*
import kotlin.math.hypot

// Bake local coordinates directly into one batch per machine, including the end caps.
internal fun machineGeometry(build: MachineMesh.() -> Unit) = StaticGeometry {
    glBegin(GL_QUADS)
    try {
        MachineMesh.build()
    } finally {
        glEnd()
    }
}

internal object MachineMesh {
    private val squareRing = doubleArrayOf(-1.0,-1.0, 1.0,-1.0, 1.0,1.0, -1.0,1.0)
    private const val C = 0.41421356237
    private val octagon = doubleArrayOf(-C,-1.0, C,-1.0, 1.0,-C, 1.0,C, C,1.0, -C,1.0, -1.0,C, -1.0,-C)

    fun box(x: Double, y: Double, z: Double, w: Double, h: Double, d: Double, color: Int) =
        prism(x, y, z - d / 2, w / 2, h / 2, d, color, 'z', squareRing)

    fun part(x: Double, y: Double, z: Double, radius: Float, length: Float, color: Int,
             axis: Char = 'y', square: Boolean = false, round: Boolean = false) {
        // Original square parts specify the corner radius. Pipes use the outside half-width.
        val r = if (square) radius * 0.70710678 else radius.toDouble()
        prism(x, y, z, r, r, length.toDouble(), color, axis,
            if (square || (!round && radius < .2f)) squareRing else octagon)
    }

    private fun prism(x: Double, y: Double, z: Double, u: Double, v: Double, length: Double,
                      color: Int, axis: Char, ring: DoubleArray) {
        fun vertex(i: Int, depth: Double) {
            val a = ring[i * 2] * u
            val b = ring[i * 2 + 1] * v
            when (axis) {
                'x' -> glVertex3d(x + depth, y + b, z - a)
                'y' -> glVertex3d(x + a, y + depth, z - b)
                else -> glVertex3d(x + a, y + b, z + depth)
            }
        }
        fun normal(a: Double, b: Double, depth: Double) {
            when (axis) {
                'x' -> glNormal3d(depth, b, -a)
                'y' -> glNormal3d(a, depth, -b)
                else -> glNormal3d(a, b, depth)
            }
        }
        glColor3ub((color shr 16).toByte(), (color shr 8).toByte(), color.toByte())
        val n = ring.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            val dx = (ring[2*j] - ring[2*i]) * u
            val dy = (ring[2*j+1] - ring[2*i+1]) * v
            val size = hypot(dx, dy)
            normal(dy / size, -dx / size, 0.0)
            vertex(i, 0.0); vertex(j, 0.0); vertex(j, length); vertex(i, length)
        }
        // A fan of one quad for a square or three for an octagon.
        for (i in 1 until n - 2 step 2) {
            normal(0.0, 0.0, -1.0)
            vertex(0, 0.0); vertex(i+2, 0.0); vertex(i+1, 0.0); vertex(i, 0.0)
            normal(0.0, 0.0, 1.0)
            vertex(0, length); vertex(i, length); vertex(i+1, length); vertex(i+2, length)
        }
    }
}
