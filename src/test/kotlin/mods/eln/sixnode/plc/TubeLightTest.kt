package mods.eln.sixnode.plc

import java.nio.FloatBuffer
import kotlin.test.*

class TubeLightTest {
    @Test fun opticsTravelWithoutChangingTheDirectionBits() {
        for (input in 0..3) for (output in 0..3) for (angle in 15..180) {
            val optics = tubeOptics(LedSettings(watts = 15.0, angle = angle, beam = true))
            val packed = tubeDirections(input, output, optics)
            assertEquals(input, (packed shr 8) and 3)
            assertEquals(output, packed and 3)
            assertEquals(optics, readTubeOptics(packed shr 8, packed and 255))
            assertEquals(angle, optics and 255)
        }
        assertEquals(0, readTubeOptics(1, 2))
    }

    private fun light(x: Int) = tubeLightAt(x, 12, 3, true,
        tubeOptics(LedSettings(15.0, 100, 15, true, true)), true, IntArray(16) { 0xffffff })!!

    @Test fun longRunHasOneContinuousWhiteSource() {
        val lines = mergeTubeLights((0 until 53).map(::light).reversed().toMutableList(), 0.0, 0.0, 0.0)
        val data = FloatBuffer.allocate(12)
        lines.single().writeUniforms(data)
        assertEquals(26.5f, data[0])
        assertEquals(26.5f, data[3])
        for (i in 4..6) assertEquals(1f, data[i], .0001f)
        assertEquals(.13165f, data[7], .0001f)
        assertEquals(64f, data[9])
    }

    @Test fun gapsAndColorsSplitLinesButObstaclesKeepTheirDepth() {
        val parts = mutableListOf(light(0), light(2), light(3).copy(rgb = 0xff0000),
            light(4).copy(rgb = 0xff0000, depth = 4))
        val lines = mergeTubeLights(parts, 0.0, 0.0, 0.0)
        assertEquals(3, lines.size)
        assertEquals(listOf(64, 4), lines.last().profile)
        assertNull(tubeLightAt(1, 2, 3, false, 15, true, IntArray(16)))
        val many = (0..100 step 2).map(::light).toMutableList()
        val nearest = mergeTubeLights(many, 100.0, 0.0, 0.0)
        assertEquals(MAX_TUBE_LIGHTS, nearest.size)
        assertEquals(100, nearest.first().start)
    }

    @Test fun machineHallKeepsAllFourRowsWhenCameraMoves() {
        val parts = listOf(114, 123, 131, 141).flatMap { z ->
            (148..200).map { x -> light(x).copy(across = z, depth = if (x % 5 == 0) 8 else 12) }
        }
        for (x in listOf(151.0, 163.0, 195.0)) {
            val rows = mergeTubeLights(parts.toMutableList(), x, 6.0, 120.0)
            assertEquals(4, rows.size)
            assertTrue(rows.all { it.profile?.size == 53 && it.start == 148 && it.end == 201 })
        }
    }
}
