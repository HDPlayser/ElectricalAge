package mods.eln.sixnode.plc

import mods.eln.sixnode.lampsocket.traceLampRay
import java.nio.FloatBuffer
import kotlin.test.*

class LampShadowsTest {
    @Test fun diagonalChecksCellsBetweenUnitSamples() {
        val cell = IntArray(3)
        val hit = traceLampRay(doubleArrayOf(.5, .5, .5), doubleArrayOf(.8, .6, 0.0), 10.0, cell) { x, y, _ ->
            x == 1 && y == 0
        }
        assertEquals(0, hit)
        assertContentEquals(intArrayOf(0, 0, 0), cell)
    }

    @Test fun negativeCoordinatesAndShortThrow() {
        val cell = IntArray(3)
        val origin = doubleArrayOf(-.5, 67.5, -150.5)
        val down = doubleArrayOf(0.0, -1.0, 0.0)
        assertEquals(-1, traceLampRay(origin, down, 2.0, cell) { _, y, _ -> y == 64 })
        assertContentEquals(intArrayOf(-1, 65, -151), cell)
        assertEquals(1, traceLampRay(origin, down, 7.0, cell) { _, y, _ -> y == 64 })
        assertContentEquals(intArrayOf(-1, 65, -151), cell)
    }

    @Test fun shadowStartsAtWallAndEndsAtItsEdges() {
        val lamp = ShaderLamp(.5, .5, .5, 14, "led")
        val data = FloatBuffer.allocate(LAMP_FACES * 8)
        lamp.writeShadows(data) { x, y, z -> x == -2 && y in -1..1 && z in 0..1 }
        assertEquals(data.capacity(), data.position())
        assertContentEquals(floatArrayOf(0f, -1.5f, -1f, 0f, -1.5f, -.5f, 1.5f, 1.5f),
            data.array().copyOfRange(0, 8))
        data.clear()
        lamp.writeShadows(data) { _, _, _ -> false }
        assertTrue(data.array().all { it == 0f })
    }
}
