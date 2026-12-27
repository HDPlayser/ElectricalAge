package mods.eln.lift

import kotlin.test.*
import net.minecraft.nbt.NBTTagCompound
import io.netty.buffer.Unpooled

class LiftDecorTest {
    @Test fun doorAndSillAreIndependentPerLanding() {
        val decor=LiftDecor()
        for(slot in 6..8) for(y in listOf(64,72))
            decor.templates(slot)[y]=Finish("minecraft:wool",slot+y-65)
        val restored=LiftDecor()
        restored.read(decor.write())
        restored.templates(7).remove(64)
        assertNull(restored.doors[64])
        assertEquals(7,restored.sills[64]?.damage)
        assertEquals(5,restored.landings[64]?.damage)
        assertEquals(14,restored.doors[72]?.damage)
        assertEquals(15,restored.sills[72]?.damage)
    }
    @Test fun independentSurfacesAndStops() {
        val d=LiftDecor()
        for(i in 0..5) {
            d.faces[i]=Finish("minecraft:planks",i)
            d.cabin[i]=Finish("minecraft:stained_glass",i)
        }
        d.landings[64]=Finish("minecraft:stone",0)
        d.landings[72]=Finish("minecraft:planks",2)
        val restored=LiftDecor()
        restored.read(d.write())
        assertEquals(d.cabin,restored.cabin)
        assertEquals(d.faces,restored.faces)
        assertEquals(d.landings,restored.landings)
        restored.faces.remove(1)
        restored.landings.remove(64)
        d.read(restored.write())
        assertNull(d.faces[1])
        assertEquals(5,d.faces.size)
        assertEquals(2,d.landings[72]?.damage)
        assertNull(d.landings[64])
        d.read(NBTTagCompound())
        assertTrue(d.empty())
    }
    @Test fun destroyedFrameRestoresOnlyAtOriginalCoordinate() {
        val archive=RemovedLiftDecor("test")
        val d=LiftDecor()
        d.faces[3]=Finish("minecraft:brick_block",0)
        archive.remember("1,2,3",d.write())
        val n=NBTTagCompound()
        archive.writeToNBT(n)
        val loaded=RemovedLiftDecor("test")
        loaded.readFromNBT(n)
        assertNull(loaded.take("3,2,1"))
        val restored=LiftDecor()
        restored.read(loaded.take("1,2,3")!!)
        assertEquals(d.faces,restored.faces)
        assertNull(loaded.take("1,2,3"))
    }
    @Test fun templatePacketPreservesInventoryAndDestination() {
        for(slot in 6..8) for(i in listOf(-1,0,35)) {
            val buffer=Unpooled.buffer()
            try {
                LiftEdit(1,2,3,72,-3,slot=slot,source=i).toBytes(buffer)
                val received=LiftEdit()
                received.fromBytes(buffer)
                assertEquals(i,received.source)
                assertEquals(slot,received.slot)
                assertEquals(72,received.floor)
            } finally { buffer.release() }
        }
    }
    @Test fun freightWallTemplateClosesOnlyChosenSide() {
        val t=LiftTile()
        t.east=3; t.south=3; t.top=80
        t.style=2
        t.travel.level=64.0
        t.decor.cabin[0]=Finish("minecraft:glass",0)
        val heights=mutableListOf<Double>()
        t.cabin { if(it.minY==64.0) heights.add(it.maxY-it.minY) }
        assertEquals(listOf(3.0,1.25,1.25,1.25),heights)
    }
}
