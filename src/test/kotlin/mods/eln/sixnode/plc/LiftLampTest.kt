package mods.eln.sixnode.plc

import mods.eln.lift.LiftTile
import java.nio.FloatBuffer
import kotlin.test.*

class LiftLampTest {
    @Test fun closedDoorShieldsPanoramaWithoutDimmingLamp() {
        val lift=LiftTile()
        lift.east=3; lift.south=3; lift.top=80
        lift.travel.level=64.0
        lift.style=1
        lift.power=true
        lift.doors.add(mods.eln.lift.Landing(64,0,1,2,3))
        assertEquals(0,lift.spillLight)
        assertEquals(15,lift.cabinLamp(1f).level)
        assertEquals(16,lift.cabinLamp(1f).panels.size)
        lift.travel.opening=30
        assertEquals(15,lift.spillLight)
        assertEquals(8,lift.cabinLamp(1f).panels.size)
    }
    @Test fun cabinMovesAndWindowsPassLight() {
        val lift = LiftTile()
        lift.east = 3
        lift.south = 3
        lift.top = 80
        lift.travel.level = 64.0
        lift.power = true
        val lamp = lift.cabinLamp(1f)
        assertEquals(5 * 8, lamp.panels.size)
        val cache = LampShadowCache()
        val out = FloatBuffer.allocate(LAMP_FACES * 8)
        cache.append(out, lamp, 0L) { _, _, _ -> false }
        assertEquals(out.capacity(), out.position())
        lift.style = 1
        out.clear()
        cache.append(out, lift.cabinLamp(1f), 1L) { _, _, _ -> false }
        assertEquals(0f, out.get(10))
        assertEquals(-1f, out.get(2))
        lift.travel.level += 1.0
        lift.power = false
        val emergency = lift.cabinLamp(1f)
        assertEquals(lamp.y + 1, emergency.y)
        assertEquals(0xff4420, emergency.tint)
        assertTrue(emergency.level < lamp.level)
    }
}
