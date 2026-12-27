package mods.eln.lift

import kotlin.test.*

class TravelTest {
    private val doors=(1..6).map { Landing(it*5,0,1,2,if(it==1)4 else 2) }
    private fun lift()=Travel().apply { configure(doors,35); level=10.0; shown=10 }
    @Test fun gongOnlyAtActualStops() {
        val t=lift()
        t.calls.addAll(listOf(10,20,30))
        val stops=mutableListOf<Double>()
        repeat(700) {
            val previous=t.level
            t.step(true,true,false)
            if(t.arrivedFrom(previous)) stops.add(t.level)
        }
        assertEquals(listOf(20.0,30.0),stops)
    }
    @Test fun musicFollowsCabinInteriorEvenWithOpenDoors() {
        val tile=LiftTile()
        tile.east=3; tile.south=3
        tile.travel.level=10.0
        tile.travel.opening=30
        assertTrue(tile.insideCabin(2.0,10.9,2.0))
        assertFalse(tile.insideCabin(2.0,10.9,0.99))
        assertFalse(tile.insideCabin(3.0,10.9,2.0))
        assertFalse(tile.insideCabin(2.0,tile.roof,2.0))
        tile.travel.opening=0
        tile.travel.speed=0.1
        tile.travel.level=15.5
        assertFalse(tile.insideCabin(2.0,10.9,2.0))
        assertTrue(tile.insideCabin(2.0,16.4,2.0))
    }
    @Test fun cabinDisplayIsAboveButtonHitArea() {
        val tile=LiftTile()
        tile.east=3; tile.south=3
        tile.travel.configure(doors,35)
        tile.travel.level=10.0
        for(height in 2..3) {
            tile.travel.height=height
            val top=10.45+tile.keyHeight
            assertTrue(top+0.32<tile.roof-0.08)
            assertNotNull(tile.keyAt(2.7,top-0.05,2.7))
            assertNull(tile.keyAt(2.7,top+0.1,2.7))
        }
    }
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

    @Test fun upperRingAboveThreeBlockDoorPreservesFullHeightOnLoad() {
        val n=net.minecraft.nbt.NBTTagCompound()
        n.setInteger("top",75)
        n.setInteger("east",3)
        n.setInteger("south",3)
        n.setIntArray("doors",intArrayOf(64,0,1,2,3,72,0,1,2,3))
        n.setDouble("level",72.0)
        n.setInteger("opening",30)
        val t=LiftTile()
        t.readFromNBT(n)
        assertEquals(3,t.travel.height)
        assertEquals(75.0,t.roof)
        val panels=mutableListOf<net.minecraft.util.AxisAlignedBB>()
        t.panelsAt(t.doors.last()) { panels.add(it) }
        assertTrue(panels.all { it.maxY<=72.01 })
    }

    @Test fun callButtonsKeepLocalFloorWhenCabinMoves() {
        val t=LiftTile()
        val ground=Landing(64,0,1,2,3)
        val upper=Landing(72,0,1,2,3)
        t.labels[64]=Label("EG","Lobby")
        t.labels[72]=Label("OG","Bureau")
        for (shown in listOf(64,72)) {
            t.travel.shown=shown
            assertEquals("EG",t.buttonLabel(ground))
            assertEquals("OG",t.buttonLabel(upper))
        }
    }

    @Test fun passengersStayFlushAtEveryTickAndLanding() {
        for((from,to) in listOf(64 to 76,76 to 64)) {
            val t=Travel()
            t.configure(listOf(Landing(64,0,1,2,3),Landing(76,0,1,2,3)),80)
            t.level=from.toDouble()
            t.calls.add(to)
            var feet=t.level-0.12
            repeat(140) {
                val old=t.level
                t.step(true,true,false)
                feet=Ride.feet(feet,old,t.level,true,-0.0784)
                assertEquals(t.level,feet)
            }
            assertEquals(to.toDouble(),feet)
        }
    }

    @Test fun jumpAndDelayedPositions() {
        assertEquals(65.25,Ride.feet(65.07,64.0,64.18,false,0.21),1e-8)
        assertEquals(64.18,Ride.feet(63.82,64.0,64.18,true,-0.08))
        assertEquals(63.82,Ride.feet(64.18,64.0,63.82,true,-0.08))
        assertEquals(64.0,Ride.feet(63.92,64.0,64.0,false,-0.08))
    }

    @Test fun cabinAndSillHaveIdenticalTopSurface() {
        val t=LiftTile()
        t.east=3; t.south=3; t.top=80
        t.travel.level=64.0
        val faces=mutableListOf<Double>()
        t.cabin { faces.add(it.maxY) }
        assertEquals(64.0,faces.first())
        faces.clear()
        t.panelsAt(Landing(64,0,1,2,3)) { faces.add(it.maxY) }
        assertEquals(64.0,faces.first())
    }
}
