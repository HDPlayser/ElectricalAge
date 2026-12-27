package mods.eln.shade

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SlatWindTest {
    @Test fun weatherIncreasesMovementContinuously() {
        val calm = windAmplitude(0f, 0f)
        val rain = windAmplitude(1f, 0f)
        val storm = windAmplitude(1f, 1f)
        assertTrue(calm > 0 && rain > calm && storm > rain * 2)
        assertEquals((rain + storm) / 2, windAmplitude(1f, .5f), 1e-6)
    }

    @Test fun partialTicksAndSlatSpacingAnimateEvenInOldWorlds() {
        fun gust(partial: Float, distance: Float) = slatGust(
            windPhase(1234567890L, partial, 65, 12, .112),
            windPhase(1234567890L, partial, 65, 12, .293), distance)
        val start = gust(0f, 1f)
        assertNotEquals(start, gust(.5f, 1f))
        assertNotEquals(start, gust(0f, 1.16f))
        assertEquals(start, gust(0f, 1f))
    }

    @Test fun closedSlatsStayNearTheirStopsInAStorm() {
        for (gust in listOf(-8.0, 8.0)) {
            assertTrue(windTilt(80.0, gust) in 79.0..80.0)
            assertTrue(windTilt(-80.0, gust) in -80.0..-79.0)
            assertEquals(gust, windTilt(0.0, gust))
        }
    }
}
