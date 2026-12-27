package mods.eln.lift

import kotlin.test.*
import mods.eln.sixnode.plc.CabinLightCache

class LiftOptimizationTest {
    private fun lift()=LiftTile().apply {
        built=true
        power=true
        east=3; south=3; top=32
        doors.add(Landing(5,0,1,2,3))
        doors.add(Landing(15,0,1,2,3))
        travel.configure(doors,top)
        travel.level=5.0
        travel.shown=5
    }

    @Test fun onlyTravelRequiresShaftClearance() {
        val t=lift().travel
        assertFalse(t.needsClearance(true))
        t.calls.add(5)
        assertFalse(t.needsClearance(true))
        t.calls.clear()
        t.calls.add(15)
        assertTrue(t.needsClearance(true))
        t.step(true,false,false)
        assertEquals(5.0,t.level)
        t.opening=15
        assertFalse(t.needsClearance(true))
        t.opening=0
        assertFalse(t.needsClearance(false))
    }

    @Test fun motionUpdatesPreserveStaticDataAndTrackArrival() {
        val server=lift()
        val client=lift()
        client.labels[15]=Label("OG","Office")
        for(tile in listOf(server,client)) tile.travel.calls.add(15)
        var cruising=false
        repeat(300) {
            val before=MotionState(server)
            server.travel.step(true,true,false)
            if(!before.matches(server)) {
                val n=before.changes(server)
                assertFalse(n.hasKey("doors") || n.hasKey("labels") || n.hasKey("finish"))
                if(n.hasKey("level") && !n.hasKey("speed")) cruising=true
                MotionState.applyChanges(client,n)
            }
            assertTrue(MotionState(server).matches(client))
            assertEquals(server.travel.calls,client.travel.calls)
        }
        assertTrue(cruising)
        assertEquals(15.0,client.travel.level)
        assertEquals("Office",client.label(15).name)
        assertEquals(2,client.doors.size)
    }

    @Test fun landingLookupUsesAllCellsAndLeavesGapsEmpty() {
        val tile=lift()
        assertSame(tile.doors.first(),tile.doorAt(2,7,0))
        assertNull(tile.doorAt(2,8,0))
        assertNull(tile.doorAt(2,15,3))
        assertSame(tile.doors.last(),tile.doorAt(1,15,0))
    }

    @Test fun lampReusesOnlyUnchangedGeometry() {
        val tile=lift()
        val cache=CabinLightCache()
        val initial=cache.get(tile,0f)
        assertSame(initial,cache.get(tile,1f))
        tile.travel.opening=10
        val opened=cache.get(tile,1f)
        assertNotSame(initial,opened)
        tile.power=false
        val emergency=cache.get(tile,1f)
        assertNotSame(opened,emergency)
        tile.layoutRevision++
        assertNotSame(emergency,cache.get(tile,1f))
        tile.travel.level+=0.1
        assertEquals(tile.roof-.1,cache.get(tile,1f).y)
    }
}
