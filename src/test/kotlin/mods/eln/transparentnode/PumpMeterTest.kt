package mods.eln.transparentnode

import kotlin.test.Test
import kotlin.test.assertEquals

class PumpMeterTest {
    @Test fun limitsBySettingPowerAndSpace() {
        val meter = PumpMeter()
        assertEquals(500, meter.produce(MAX_FLOW, 2000.0, .05, MAX_FLOW))
        assertEquals(20, meter.produce(20, 2000.0, .05, 100))
        assertEquals(25, meter.produce(100, 100.0, .05, 100))
        assertEquals(3, meter.produce(100, 2000.0, .05, 3))
        assertEquals(0, meter.produce(100, 2000.0, .05, 0))
        assertEquals(0, meter.produce(100, 0.0, .05, 100))
        assertEquals(0, meter.produce(0, 2000.0, .05, 100))
    }

    @Test fun accumulatesFractionalMillibuckets() {
        val meter = PumpMeter()
        assertEquals(1, (1..4).sumOf { meter.produce(1, 1.0, .05, 100) })
    }
}
