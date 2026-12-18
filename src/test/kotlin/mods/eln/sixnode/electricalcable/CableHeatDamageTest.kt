package mods.eln.sixnode.electricalcable

import mods.eln.config.JsonConfig
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CableHeatDamageTest {
    @Test
    fun conductorAndInsulationCanBeProtectedIndependentlyWhileHot() {
        val config = JsonConfig(Files.createTempDirectory("eln-cable").resolve("Eln.cfg").toFile())
        config.load()
        val conductor = "gameplay.hazards.conductorMelting"
        val insulation = "gameplay.hazards.insulationBurnout"
        fun damage(temperature: Double, insulated: Boolean = true) =
            cableHeatDamage(config, temperature, 1085.0, if (insulated) 180.0 else null)

        assertEquals(true, config.defaultFor(conductor))
        assertEquals(true, config.defaultFor(insulation))
        assertNull(damage(179.0))
        assertNull(damage(180.0, insulated = false))
        assertEquals(CableHeatDamage.INSULATION, damage(180.0))
        assertEquals(CableHeatDamage.CONDUCTOR, damage(1085.0))

        config.setBoolean(conductor, false)
        assertEquals(CableHeatDamage.INSULATION, damage(1200.0))
        assertNull(damage(1200.0, insulated = false))
        config.setBoolean(insulation, false)
        assertNull(damage(1200.0))
        config.setBoolean(conductor, true)
        assertNull(damage(200.0))
        assertEquals(CableHeatDamage.CONDUCTOR, damage(1200.0))
    }
}
