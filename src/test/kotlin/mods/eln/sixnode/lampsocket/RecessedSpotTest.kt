package mods.eln.sixnode.lampsocket

import kotlin.test.Test
import kotlin.test.assertEquals

class RecessedSpotTest {
    @Test
    fun dimsWithSupplyAndNeverExceedsSeven() {
        assertEquals(0, recessedLight(0))
        assertEquals(4, recessedLight(8))
        assertEquals(7, recessedLight(15))
        assertEquals(7, recessedLight(16))
    }
}
