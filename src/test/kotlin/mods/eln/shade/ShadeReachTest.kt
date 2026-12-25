package mods.eln.shade

import mods.eln.misc.Coordinate
import mods.eln.sixnode.wirelesssignal.WirelessUtils.WirelessSignalSpot
import kotlin.test.*

class ShadeReachTest {
    private fun at(x: Int, dimension: Int = 0) = Coordinate(x, 0, 0, dimension)
    private fun relay(x: Int, dimension: Int = 0) =
        WirelessSignalSpot(hashMapOf(), arrayListOf(), at(x, dimension), 2)

    @Test fun directAndRelayedPaths() {
        val direct = ShadeReach(at(0), range = 2, spots = emptyList())
        assertTrue(direct.contains(at(2)))
        assertFalse(direct.contains(at(3)))
        val spots = listOf(relay(5), relay(3), relay(1), relay(2))
        val reach = ShadeReach(at(0), range = 1, spots = spots)
        assertTrue(reach.contains(at(7)))
        assertFalse(reach.contains(at(8)))
        assertTrue(ShadeReach(at(7), reverse = true, range = 1, spots = spots).contains(at(0)))
        assertFalse(ShadeReach(at(7), range = 1, spots = spots).contains(at(0)))
    }

    @Test fun otherDimensionsCannotBridgeGaps() {
        val reach = ShadeReach(at(0), range = 2, spots = listOf(relay(2, 1), relay(4)))
        assertFalse(reach.contains(at(6)))
        assertFalse(reach.contains(at(1, 1)))
    }
}
