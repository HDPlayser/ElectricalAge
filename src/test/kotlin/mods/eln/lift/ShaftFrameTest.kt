package mods.eln.lift

import kotlin.test.*

class ShaftFrameTest {
    private val bounds = ShaftFrame(-8,45,-3,1,73,2)
    private val rails = buildSet {
        for (x in -8..1) for (y in 45..73) for (z in -3..2) {
            if (listOf(x==-8 || x==1, y==45 || y==73, z==-3 || z==2).count { it } >= 2)
                add(Triple(x,y,z))
        }
    }

    @Test fun anyBeamOrPostFindsSameFrame() {
        for ((x,y,z) in rails) {
            assertEquals(bounds,ShaftFrame.find(x,y,z) { i,h,k -> Triple(i,h,k) in rails })
        }
        assertEquals(8,bounds.width)
        assertEquals(4,bounds.depth)
    }

    @Test fun missingPostOrRingSectionRejectsFrame() {
        for (missing in rails) {
            assertNull(ShaftFrame.find(1,60,2) { x,y,z ->
                val key=Triple(x,y,z)
                key in rails && key!=missing
            })
        }
    }
}
