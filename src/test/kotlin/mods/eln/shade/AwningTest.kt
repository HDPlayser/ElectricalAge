package mods.eln.shade

import io.netty.buffer.Unpooled
import net.minecraft.nbt.NBTTagCompound
import kotlin.math.*
import kotlin.test.*

class AwningTest {
    @Test fun fabricTravelUsesActualLength() {
        val settings = AwningSettings(6, 30, 14)
        val drop = settings.goal(0.0, 50.0)
        assertEquals(3.0, drop)
        assertEquals(2.598076, drop * cos(Math.toRadians(settings.pitch.toDouble())), 1e-6)
        assertEquals(1.5, drop * sin(Math.toRadians(settings.pitch.toDouble())), 1e-6)
        assertEquals(6.0, settings.goal(drop, 100.0))
        assertEquals(0.0, settings.goal(drop, 0.0))
        assertEquals(drop, settings.copy(color = -1).goal(drop, 100.0))
    }

    @Test fun rigidArmsUnfoldWithoutChangingLength() {
        val folded = AwningArm(0.0, 6, 4)
        val open = AwningArm(4.0, 6, 4)
        assertFalse(open.telescopic)
        assertEquals(folded.span, open.span)
        assertEquals(7.0, Math.toDegrees(open.yaw), 1e-8)
        assertTrue(open.inset < .25)
    }

    @Test fun onlyShortFramesNeedTelescopes() {
        for (width in 1..32) for (length in 1..ROOF_REACH) {
            var previous = AwningArm(0.0, width, length)
            assertEquals(width <= length, previous.telescopic)
            for (step in 1..100) {
                val drop = length * step / 100.0
                val arm = AwningArm(drop, width, length)
                assertTrue(arm.inset < previous.inset)
                assertTrue(arm.inset <= width * .5 - .115)
                if (arm.telescopic) assertTrue(arm.span > previous.span)
                else assertEquals(previous.span, arm.span)
                assertEquals(arm.inset, arm.span * sin(arm.yaw), 1e-8)
                assertEquals(drop, 2 * arm.span * cos(arm.yaw), 1e-8)
                previous = arm
            }
        }
        // Shortening the configured length while extended must still render the return trip.
        assertTrue(AwningArm(6.0, 4, 2).yaw.isFinite())
    }

    @Test fun rowSharesTravelAndFreezesWithoutFabric() {
        val settings = AwningSettings(6, 30, 7)
        val row = List(4) { ShadeTile().apply { kind = AWNING } }
        val head = row.first()
        head.configureAwning(settings)
        head.command(false, 50.0, false)
        fun tick() = head.advanceRow(row, settings.length, true) {}
        repeat(20) { tick() }
        assertTrue(row.all { it.rowWidth == 4 })
        assertEquals(1, row.count { it.first })
        assertEquals(1, row.count { it.last })
        assertTrue(row.first().first && row.last().last)
        assertTrue(row.first().running && row.drop(1).none { it.running })
        assertTrue(row.all { it.awning == settings && it.drop == head.drop })
        val paused = head.drop
        assertEquals(1.0, paused, 1e-8)
        row.forEach { it.configureAwning(settings.copy(color = -1)) }
        head.command(false, 0.0, false)
        repeat(10) { tick() }
        assertTrue(row.all { it.drop == paused && !it.running && !it.awning.hasFabric })
        head.configureAwning(settings.copy(color = 3))
        head.command(true, 45.0, false)
        repeat(50) { tick() }
        assertTrue(row.all { it.drop == 3.0 && !it.running && it.awning == settings.copy(color = 3) })
    }

    @Test fun wetFabricDriesAndStormRequiresContinuousExposure() {
        var state = AwningWeather()
        repeat(20) { state = state.second(true, false, true) }
        assertEquals(DRY_SECONDS, state.wet)
        repeat(DRY_SECONDS) { state = state.second(false, false, true) }
        assertEquals(AwningWeather(), state)
        repeat(STORM_SECONDS - 1) { state = state.second(true, true, true) }
        assertFalse(state.broken)
        assertEquals(0, state.second(false, true, true).storm)
        assertEquals(AwningWeather(), state.second(true, true, false))
        state = state.second(true, true, true)
        assertTrue(state.broken)
        assertTrue(state.second(false, false, false).broken)
    }

    @Test fun fabricWavesKeepBothEdgesFixed() {
        assertEquals(0.0, fabricWave(0.0, 3.0, 8.0))
        assertEquals(0.0, fabricWave(3.0, 3.0, 8.0))
        assertTrue(fabricWave(1.5, 3.0, 8.0) > fabricWave(1.5, 3.0, 1.0))
    }

    @Test fun settingsRoundTripAndBounds() {
        for (color in -1..15) {
            val settings = AwningSettings(16, 45, color)
            val tag = NBTTagCompound()
            settings.save(tag)
            assertEquals(settings, AwningSettings.load(tag))
            assertEquals(color >= 0, settings.hasFabric)
            val buf = Unpooled.buffer()
            try {
                ShadeConfig(5, "radio", "power", 16, 45, color).toBytes(buf)
                val decoded = ShadeConfig().apply { fromBytes(buf) }
                assertEquals(settings, AwningSettings(decoded.length, decoded.pitch, decoded.fabric))
                assertEquals("radio", decoded.channel)
                assertEquals("power", decoded.supply)
            } finally {
                buf.release()
            }
        }
        assertFalse(AwningSettings(0).valid())
        assertFalse(AwningSettings(17).valid())
        assertFalse(AwningSettings(1, 46).valid())
        assertFalse(AwningSettings(1, -1).valid())
        assertFalse(AwningSettings(1, 0, 16).valid())
        assertFalse(AwningSettings.load(NBTTagCompound()).hasFabric)
    }
}
