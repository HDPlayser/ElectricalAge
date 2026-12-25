package mods.eln.transparentnode.fence

import mods.eln.misc.Direction

import kotlin.test.*

class FenceTest {
    @Test fun gridHasTransparentOpeningsAndOpaqueSolidSample() {
        val pixels = fenceGridPixels()
        assertEquals(16 * 64, pixels.size)
        assertEquals(184, pixels.count { it == -1 })
        assertTrue(pixels.filterIndexed { i, _ -> i % 16 in 7..8 }.all { it == -1 })
        assertEquals(0, pixels[32 * 16] ushr 24)
        assertEquals(-1, pixels[16 * 16])
    }

    @Test fun bracketFollowsPlacementAndWiresMeetAtEveryCorner() {
        for (look in horizontal) {
            val post = FenceView(FenceKind.ELECTRIC).apply { front = look.inverse }
            assertEquals(look, post.lean)
            for (otherLook in horizontal) {
                val other = FenceView(FenceKind.ELECTRIC).apply { front = otherLook.inverse }
                for (side in horizontal) {
                    val a = post.anchor(4.5).wireEnd(side, other, 4.5)
                    val b = other.anchor(4.5).wireEnd(side.inverse, post, 4.5)
                    assertEquals(a, b.shifted(side, 16.0))
                    val edge = post.anchor(4.5).edge(side)
                    assertEquals(edge, post.anchor(4.5).edge(side.inverse).shifted(side, 16.0))
                }
            }
        }
    }

    @Test fun warningSignsBelongToSpansRatherThanPosts() {
        // The same rule is applied independently on both axes at corners.
        assertEquals(8.0, signOffset(true, FenceKind.ELECTRIC))
        assertNull(signOffset(false, FenceKind.ELECTRIC))
        for (neighbor in listOf(null, FenceKind.PLAIN, FenceKind.DOOR)) {
            assertEquals(-4.0, signOffset(false, neighbor))
            assertEquals(4.0, signOffset(true, neighbor))
        }
    }

    @Test fun swingStartsAtSavedPoseAndReversesWithoutJumping() {
        val swing = DoorSwing()
        swing.target(true)
        assertEquals(90f, swing.degrees)
        swing.target(false)
        repeat(30) { swing.advance(.016f) }
        val middle = swing.degrees
        assertTrue(middle > 0f && middle < 90f)
        swing.target(true)
        assertEquals(middle, swing.degrees)
        repeat(150) { swing.advance(.016f) }
        assertEquals(90f, swing.degrees, .01f)
        swing.target(false)
        repeat(150) { swing.advance(.016f) }
        assertEquals(0f, swing.degrees, .01f)
    }

    @Test fun swingSpeedIsIndependentOfFrameRate() {
        fun angle(frames: Int): Float {
            val swing = DoorSwing()
            swing.target(false)
            swing.target(true)
            repeat(frames) { swing.advance(.5f / frames) }
            return swing.degrees
        }
        assertTrue(angle(10) in 5f..80f)
        assertEquals(angle(10), angle(60), 1f)
    }

    @Test fun noBusIsNotAnInactiveBus() {
        assertEquals(800.0, fenceVoltage(800.0, false, false))
        assertEquals(0.0, fenceVoltage(800.0, true, false))
        assertEquals(800.0, fenceVoltage(-800.0, true, true))
        assertEquals(0.0, fenceVoltage(0.0, true, true))
    }

    @Test fun uncappedDamageInHalfHearts() {
        assertEquals(0f, fenceDamage(0.0))
        assertEquals(1f, fenceDamage(50.0))
        assertEquals(16f, fenceDamage(800.0))
        assertEquals(64f, fenceDamage(3200.0))
        assertFalse(canShock(19, 0))
        assertTrue(canShock(20, 0))
        assertFalse(canShock(20, 20))
    }

    @Test fun bothFeedbackModesDropWhenOpened() {
        val door = DoorControl()
        assertEquals(1.0, door.feedback(.41, false))
        assertEquals(.41, door.feedback(.41, true))
        door.toggle()
        assertEquals(0.0, door.feedback(.41, false))
        assertEquals(0.0, door.feedback(.41, true))
    }

    @Test fun delayedReturnIsSymmetricAndCancellable() {
        for (command in listOf(DoorMode.OPEN, DoorMode.CLOSE)) {
            val door = DoorControl().apply { mode = command }
            val target = command == DoorMode.OPEN
            door.step(true, .05)
            assertEquals(target, door.open)
            door.toggle()
            repeat(59) { door.step(true, .05) }
            assertEquals(!target, door.open)
            door.step(true, .05)
            assertEquals(target, door.open)
            door.toggle()
            door.step(false, 4.0)
            assertEquals(!target, door.open)
        }
    }

    @Test fun pulseOnlyTogglesOnRisingEdge() {
        val door = DoorControl().apply { mode = DoorMode.PULSE }
        repeat(30) { door.step(true, .05) }
        assertTrue(door.open)
        door.step(false, .05)
        door.step(true, .05)
        assertFalse(door.open)
    }

    @Test fun lockPreventsManualOpeningUntilReleased() {
        val door = DoorControl().apply { mode = DoorMode.LOCK }
        door.toggle()
        door.step(true, .05)
        door.toggle()
        assertTrue(door.locked)
        assertFalse(door.open)
        door.step(false, .05)
        door.toggle()
        assertTrue(door.open)
    }
}
