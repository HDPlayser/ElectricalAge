package mods.eln.transparentnode

import kotlin.math.*
import kotlin.test.*

class SprayPatternTest {
    @Test fun limitedWaterReducesDensityWithoutChangingThrow() {
        val s = SpraySettings(radius = 12)
        val fraction = flowFraction(20, 10)
        assertEquals(.1, fraction)
        assertEquals(1.0, flowFraction(20, 150))
        assertEquals(0.0, flowFraction(0, 100))
        val jets = mutableListOf<Jet>()
        for (tick in 0L..199L) s.jets(Sprayer.IMPACT, tick, fraction) { jets.add(it) }
        assertTrue(jets.size in 95..105)
        assertEquals(12.0, jets.maxOf { hypot(it.dx, it.dz) }, .0001)
        s.jets(Sprayer.CEILING, 100L, 0.0) { fail("Dry line") }
    }

    @Test fun sectorAcrossNorthAndConsumption() {
        val s = SpraySettings(start = 315, arc = 90, radius = 10)
        assertTrue(s.demand(Sprayer.POPUP) < s.copy(arc = 360).demand(Sprayer.POPUP))
        assertTrue(s.demand(Sprayer.POPUP) > s.copy(radius = 5).demand(Sprayer.POPUP))
        for (tick in 0L..100L) s.jets(Sprayer.POPUP, tick, 1.0) {
            assertTrue(abs(it.dx) <= -it.dz + 1e-8)
            assertTrue(hypot(it.dx,it.dz) <= 10.0)
        }
    }

    @Test fun impactReturnsQuicklyExceptAtFullCircle() {
        val s = SpraySettings(arc = 80)
        assertEquals(80.0, s.bearing(60))
        assertEquals(40.0, s.bearing(70))
        assertEquals(0.0, s.bearing(80))
        assertEquals(356.0, SpraySettings().bearing(269))
        assertEquals(0.0, SpraySettings().bearing(270))
    }

    @Test fun asymmetricRectangleAndValidation() {
        val s = SpraySettings(channel = "Garten|West", west = 0, east = 9, north = 2, south = 7)
        assertEquals(s, SpraySettings.decode(s.encode(), Sprayer.OSCILLATING))
        assertNull(SpraySettings.decode(s.copy(east = 0).encode(), Sprayer.OSCILLATING))
        assertNull(SpraySettings.decode(s.copy(arc = 361).encode(), Sprayer.POPUP))
        assertNull(SpraySettings.decode("bad", Sprayer.IMPACT))
        for (tick in 0L..100L) s.jets(Sprayer.OSCILLATING, tick, 1.0) {
            assertTrue(it.x + it.dx in 0.0..9.0)
            assertTrue(it.dz in -2.0..7.0)
        }
    }
}
