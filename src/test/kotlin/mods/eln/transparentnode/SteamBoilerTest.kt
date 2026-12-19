package mods.eln.transparentnode

import kotlin.test.Test
import kotlin.test.assertEquals

class SteamBoilerTest {
    @Test fun heaterOutputFollowsResistanceAndBothPowerLimits() {
        val copper = 240.0 * 240.0 / 600.0
        assertEquals(416.6667, elementPower(200.0, 2000.0, copper, 750.0), 0.001)
        assertEquals(750.0, elementPower(800.0, 5000.0, copper, 750.0))
        assertEquals(5000.0, elementPower(800.0, 5000.0, 19.2, 15000.0))
        assertEquals(0.0, heaterDemand(0.0, -40.0, 100, 16000))
        assertEquals(0, maximumSteamRate(0.0))
        assertEquals(1890, maximumSteamRate(5000.0))
    }

    @Test fun flowSeparatesTankChangesFromProductionAndDelivery() {
        val flow = BoilerFlow()
        flow.sample(200, 500, 0)
        repeat(100) { flow.sample(205, 2000, 3) }
        assertEquals(16, flow.waterIn)
        assertEquals(6, flow.waterUsed)
        assertEquals(600, flow.steamProduced)
        assertEquals(300, flow.steamOut)
        flow.sample(205, 2000, 3)
        assertEquals(0, flow.waterIn)
        assertEquals(0, flow.steamProduced)
        assertEquals(0, flow.steamOut)
    }

    @Test fun thermalInputOffsetsElectricityAndInterlocksStopHeating() {
        assertEquals(2000.0, heaterDemand(2000.0, -40.0, 1, 1000))
        assertEquals(1000.0, heaterDemand(2000.0, 980.0, 1, 1000))
        assertEquals(0.0, heaterDemand(5000.0, 5000.0, 1, 1000))
        assertEquals(0.0, heaterDemand(2000.0, 0.0, 0, 1000))
        assertEquals(0.0, heaterDemand(5000.0, 0.0, 1, 999))
    }

    @Test fun requiresSensibleAndLatentHeat() {
        assertEquals(2591.4, BOILING_ENERGY, 0.00001)
        assertEquals(0, batches(-1.0, 1, 1000))
        assertEquals(0, batches(2257.0, 1, 1000))
        assertEquals(1, batches(2591.4, 1, 1000))
    }

    @Test fun respectsBothTanksAndWholeBatches() {
        val heat = 4 * BOILING_ENERGY
        assertEquals(0, batches(heat, 0, 4000))
        assertEquals(0, batches(heat, 4, 999))
        assertEquals(2, batches(heat, 2, 4000))
        assertEquals(3, batches(heat, 4, 3999))
    }
}
