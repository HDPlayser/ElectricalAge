package mods.eln.sixnode.lampsocket

import mods.eln.gui.GuiHorizontalTrackBar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LampSliderTest {
    @Test fun everyStepCanBeReachedByDragging() {
        for (setting in LampSlider.values()) {
            val bar = GuiHorizontalTrackBar(14, 69, LampSlider.WIDTH, 9, null)
            setting.configure(bar)
            assertTrue(bar.mouseClicked(16, 73, 0))
            val values = (16..(12 + LampSlider.WIDTH)).map { x ->
                bar.mouseMove(x, 73)
                bar.value
            }
            assertEquals(setting.steps.map { it.toFloat() }, values.distinct(), setting.name)
        }
    }
}
