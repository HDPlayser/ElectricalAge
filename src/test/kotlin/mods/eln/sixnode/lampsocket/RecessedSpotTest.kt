package mods.eln.sixnode.lampsocket

import kotlin.test.Test
import kotlin.test.assertEquals

class RecessedSpotTest {
    @Test
    fun dimsWithSupplyAndCapsAtFourteen() {
        assertEquals(0, recessedLight(0))
        assertEquals(7, recessedLight(8))
        assertEquals(12, recessedLight(13))
        assertEquals(14, recessedLight(15))
        assertEquals(14, recessedLight(16))
    }
}
