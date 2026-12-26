package mods.eln.transparentnode.fence

import mods.eln.misc.Direction
import kotlin.test.*

class WalkTest {
    private val deck = WalkView(WalkKind.DECK)

    @Test fun extendFromInsideRailAndTopOfFloatingFlight() {
        for (edge in horizontal) {
            val x = .5f + edge.toForge().offsetX * .44f
            val z = .5f + edge.toForge().offsetZ * .44f
            val forward = WalkPlacement(edge, 0)
            assertEquals(forward, deck.extension(WalkKind.DECK, edge, edge.inverse, x, z))
            assertEquals(forward, deck.extension(WalkKind.STAIRS, edge, Direction.YP, x, z))
            val stairs = WalkView(WalkKind.STAIRS, edge)
            assertEquals(WalkPlacement(edge, 1), stairs.extension(WalkKind.DECK, edge, Direction.YP, x, z))
            assertEquals(WalkPlacement(edge, 1), stairs.extension(WalkKind.STAIRS, edge, Direction.YP, x, z))
            assertEquals(WalkPlacement(edge, -1), deck.extension(WalkKind.STAIRS, edge.inverse, Direction.YP, x, z))
            assertEquals(WalkPlacement(Direction.YN, -1), deck.extension(WalkKind.SUPPORT, edge, Direction.YN, x, z))
        }
    }

    @Test fun matchingLandingsAndParallelFlightsInEveryDirection() {
        for (up in horizontal) {
            val stairs = WalkView(WalkKind.STAIRS, up)
            assertTrue(stairs.joins(up, 1, deck))
            assertTrue(deck.joins(up.inverse, -1, stairs))
            assertTrue(deck.joins(up, 0, stairs))
            assertTrue(stairs.joins(up, 1, stairs))
            assertFalse(stairs.joins(up, 0, deck))
            assertFalse(stairs.joins(up.left(), 0, deck))
            assertTrue(stairs.joins(up.left(), 0, stairs))
            assertFalse(stairs.joins(up.left(), 0, WalkView(WalkKind.STAIRS, up.inverse)))
            assertTrue(stairs.rail(up.left(), null))
            assertFalse(stairs.rail(up.left(), stairs))
            assertFalse(deck.rail(up.inverse, stairs))
        }
    }

    @Test fun connectionsAreReciprocalAndForcedRailsHaveExactlyOneOwner() {
        val variants = horizontal.map { WalkView(WalkKind.STAIRS, it) } + deck + WalkView(WalkKind.SUPPORT)
        for (a in variants) for (b in variants) for (side in horizontal) for (dy in -1..1) {
            assertEquals(a.joins(side, dy, b), b.joins(side.inverse, -dy, a))
            if (!a.joins(side, dy, b)) continue
            assertFalse(a.rail(side, b))
            a.set(side, RailMode.ON)
            b.set(side.inverse, RailMode.ON)
            assertTrue(a.rail(side, b) xor b.rail(side.inverse, a))
            assertTrue(a.rail(side, null))
            a.set(side, RailMode.OFF)
            b.set(side.inverse, RailMode.OFF)
            assertFalse(a.rail(side, null))
            a.modes = 0
            b.modes = 0
        }
    }

    @Test fun wrenchModesRoundTripWithoutChangingOtherEdges() {
        val copy = WalkView(WalkKind.DECK)
        for (side in horizontal) {
            assertTrue(deck.rail(side, null))
            for (expected in listOf(RailMode.ON, RailMode.OFF, RailMode.AUTO)) {
                deck.set(side, deck.mode(side).next())
                copy.modes = deck.modes.toShort().toInt()
                assertEquals(expected, copy.mode(side))
                assertEquals(RailMode.AUTO, copy.mode(side.inverse))
            }
        }
        assertEquals(Direction.XN, selectedEdge(.05f,.4f))
        assertEquals(Direction.ZP, selectedEdge(.3f,.95f))
    }
}
