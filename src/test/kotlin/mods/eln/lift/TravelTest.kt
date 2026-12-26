package mods.eln.lift

import kotlin.test.*

class TravelTest {
    private val doors=(1..6).map { Landing(it*5,0,1,2,if(it==1)4 else 2) }
    private fun lift()=Travel().apply { configure(doors,35); level=10.0; shown=10 }
    @Test fun heights() {
        val t=lift()
        assertEquals(4,t.height)
        t.configure(doors,32)
        assertEquals(2,t.height)
        t.configure(doors,31)
        assertEquals(25,t.floors.last())
        t.configure(doors.drop(1),35)
        assertEquals(3,t.height)
    }
    @Test fun collective() {
        val t=lift()
        t.calls.addAll(listOf(30,25,15,5))
        val stops=mutableListOf<Int>()
        repeat(1500) {
            t.step(true,true,false)
            if(t.opening==1 && t.waitTicks>0) stops.add(t.shown)
        }
        assertEquals(listOf(15,25,30,5),stops)
        assertTrue(t.calls.isEmpty())
    }
    @Test fun obstruction() {
        val t=lift()
        t.calls.add(10)
        repeat(140) { t.step(true,true,false) }
        assertEquals(20,t.opening)
        repeat(200) { t.step(true,true,true) }
        assertEquals(30,t.opening)
        assertEquals(100,t.waitTicks)
    }
    @Test fun powerFailure() {
        val t=lift()
        t.calls.add(30)
        repeat(50) { t.step(true,true,false) }
        val stopped=t.level
        t.step(false,true,false)
        t.locked=true
        repeat(30) { t.step(true,true,false) }
        assertEquals(stopped,t.level)
        assertFalse(t.reset(false))
        t.hatch=true
        assertFalse(t.reset(true))
        t.hatch=false
        assertTrue(t.reset(true))
        repeat(200) { t.step(true,true,false) }
        assertEquals(30.0,t.level)
    }
    @Test fun noResetNeededWithClosedHatch() {
        val t=lift()
        t.calls.add(30)
        repeat(50) { t.step(true,true,false) }
        t.step(false,true,false)
        val stopped=t.level
        repeat(10) { t.step(true,false,false) }
        assertEquals(stopped,t.level)
        t.step(true,true,false)
        assertTrue(t.level>stopped)
    }
    @Test fun lateCallSurvivesPassage() {
        val t=lift()
        t.calls.add(30)
        repeat(36) { t.step(true,true,false) }
        assertTrue(t.level in 14.5..14.99)
        t.calls.add(15)
        repeat(10) { t.step(true,true,false) }
        assertTrue(t.level>15 && 15 in t.calls)
        assertEquals(15,t.shown)
        repeat(550) { t.step(true,true,false) }
        assertEquals(15.0,t.level)
    }

    @Test fun buttonStaysOnLeftJambAtAnyWidth() {
        for (width in listOf(1,2,5,8)) for (side in 0..3) {
            val door=Landing(64,side,-10,width,3)
            val expected=if(side==0 || side==3) -10+width+0.5 else -10.5
            assertEquals(expected,door.buttonAxis)
            assertEquals(1.17,door.buttonY)
        }
    }

    @Test fun lightTracksCabinAndPower() {
        val t=LiftTile()
        t.xCoord=-4
        t.zCoord=-8
        t.east=1
        t.south=-3
        t.travel.level=64.0
        t.travel.height=3
        assertEquals(0,t.lampX)
        assertEquals(-5,t.lampZ)
        assertEquals(66,t.lightY())
        assertEquals(8,t.emission)
        t.power=true
        t.travel.level+=1.0
        assertEquals(67,t.lightY())
        assertEquals(15,t.emission)
    }
}
