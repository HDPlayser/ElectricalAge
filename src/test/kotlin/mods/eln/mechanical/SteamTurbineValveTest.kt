package mods.eln.mechanical

import mods.eln.misc.RcInterpolator
import kotlin.test.Test
import kotlin.test.assertEquals

class SteamTurbineValveTest {
    @Test
    fun closingValvePreservesBufferAndClearsPreviousFlow() {
        for (rate in listOf(7200f, 7200f * 27)) {
            val flow = RcInterpolator(20f)
            flow.setValue(rate)
            flow.target = rate
            var buffer = rate.toDouble()
            repeat(10) {
                assertEquals(0f, flow.turbineFlow(0f, 0.05, true) { error("Valve closed") })
            }
            assertEquals(0f, flow.target)
            assertEquals(rate.toDouble(), buffer)
            val restarted = flow.turbineFlow(rate, 0.05, false) { amount ->
                buffer -= amount
                amount
            }
            assertEquals(rate * 0.95, buffer)
            assertEquals(rate * 0.05f / 20f, restarted, 0.001f)
        }
    }
}
