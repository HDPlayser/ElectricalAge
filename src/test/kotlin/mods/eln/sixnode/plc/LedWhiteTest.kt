package mods.eln.sixnode.plc

import mods.eln.item.lampitem.LedWhite
import kotlin.test.*
import java.nio.FloatBuffer

class LedWhiteTest {
    @Test fun settingsRoundTripAndRejectInvalidData() {
        for (k in 2000..8000 step 250) for (percent in 0..100 step 5) {
            val value = LedWhite(k, percent)
            assertEquals(value, LedWhite.unpack(value.pack()))
        }
        assertNull(LedWhite.unpack(0))
        assertNull(LedWhite.unpack(4000 * 128 + 101))
        assertNull(LedWhite.unpack(8001 * 128))
    }

    @Test fun dimmingKeepsLowSpotsVisibleUntilOff() {
        assertEquals(0, LedWhite(percent = 0).dim(14))
        assertEquals(0, LedWhite(percent = 0).surfaceRgb)
        assertEquals(0, LedWhite().dim(0))
        assertEquals(1, LedWhite(percent = 5).dim(6))
        assertEquals(3, LedWhite(percent = 50).dim(6))
        assertEquals(14, LedWhite().dim(14))
    }

    @Test fun shaderUsesWhiteBalanceAndDimmedLevel() {
        fun emission(white: LedWhite): FloatBuffer {
            val out = FloatBuffer.allocate(12)
            ShaderLamp(1.0, 2.0, 3.0, white.dim(14), "led", tint = white.rgb).write(out)
            return out
        }
        val warm = emission(LedWhite(2000))
        val cold = emission(LedWhite(8000))
        val half = emission(LedWhite(2000, 50))
        assertTrue(warm[8] > warm[10])
        assertTrue(cold[8] < cold[10])
        for (i in 8..10) assertEquals(warm[i] * .5f, half[i], .0001f)
    }
}
