package mods.eln.mechanical

import kotlin.test.Test
import kotlin.test.assertEquals

class LargeTurbineSoundTest {
    @Test
    fun rotorFollowsSpeedWithoutLoad() {
        assertEquals(0f, largeTurbineVolume(0.0, 0f))
        assertEquals(0.325f, largeTurbineVolume(0.5, 0f))
        assertEquals(0.65f, largeTurbineVolume(1.0, 0f))
    }

    @Test
    fun loadRaisesVolumeUpToFullScale() {
        assertEquals(0.76f, largeTurbineVolume(1.0, 0.2f), 0.0001f)
        assertEquals(1f, largeTurbineVolume(1.0, 0.644f))
        assertEquals(1f, largeTurbineVolume(1.2, 1f))
    }
}
