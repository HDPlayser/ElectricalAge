package mods.eln.sixnode.plc

import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.sixnode.lampsocket.objrender.Fixture
import java.nio.FloatBuffer
import kotlin.test.*

class ShaderLampTest {
    @Test fun recessedSpotEmitsBelowEightAndFacesAwayFromSupport() {
        for (side in listOf(Direction.YP, Direction.YN)) {
            val lamp = socketLight(410, 67, -151, side, LRDU.Down, Fixture.RECESSED, 0.0, 6, "led", .25)
            val data = FloatBuffer.allocate(12)
            lamp.write(data)
            assertEquals(12, data.position())
            assertEquals(if (side == Direction.YP) -1f else 1f, data[5])
            assertTrue(data[7] > 0f)
            assertEquals(.4f, data[10], .0001f)
        }
    }

    @Test fun highBayIsCenteredBetweenBothBlocks() {
        val lamp = socketLight(412, 62, -144, Direction.YP, LRDU.Down, Fixture.HIGH_BAY, 0.0, 13, "led", .25)
        assertEquals(412.5, lamp.x)
        assertEquals(-144.0, lamp.z)
        assertEquals(-1.0, lamp.axis[1])
    }
}
