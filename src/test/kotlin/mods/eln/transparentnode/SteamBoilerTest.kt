package mods.eln.transparentnode

import kotlin.test.Test
import kotlin.test.assertEquals

class SteamBoilerTest {
    @Test fun steamMultiplierScalesHeatConsumptionAndDisplayedRateTogether() {
        val energy = steamBatchEnergy(2.0)
        assertEquals(2, batches(BOILING_ENERGY, 4, 4000, energy))
        assertEquals(1, batches(BOILING_ENERGY, 4, 1000, energy))
        assertEquals(0, batches(BOILING_ENERGY, 4, 4000, steamBatchEnergy(0.5)))
        assertEquals(2722, maximumSteamRate(3600.0, energy))
        assertEquals(1361, maximumSteamRate(3600.0, steamBatchEnergy(1.0)))
    }

    @Test fun heaterOutputDependsOnlyOnTheInstalledElement() {
        val copper = 240.0 * 240.0 / 600.0
        assertEquals(600.0, elementPower(240.0, copper, 750.0))
        assertEquals(12000.0, elementPower(480.0, 19.2, 15000.0))
        assertEquals(15000.0, elementPower(600.0, 19.2, 15000.0))
        assertEquals(12000.0, heaterDemand(12000.0, -40.0, 100, 16000))
        assertEquals(0.0, heaterDemand(0.0, -40.0, 100, 16000))
        assertEquals(0, maximumSteamRate(0.0))
        assertEquals(4538, maximumSteamRate(12000.0))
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
