package mods.eln.transparentnode.fence

import mods.eln.misc.Direction
import mods.eln.node.transparent.TransparentNode
import mods.eln.node.transparent.TransparentNodeEntity
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.profiler.Profiler
import net.minecraft.util.AxisAlignedBB
import net.minecraft.world.World
import net.minecraft.world.WorldSettings
import net.minecraft.world.WorldType
import net.minecraftforge.common.util.ForgeDirection
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.test.*

// No chunk provider or save files. Exercise the same tile lookups as the client.
private class WalkWorld : World(null, "walk", null,
    WorldSettings(0L, WorldSettings.GameType.CREATIVE, false, false, WorldType.DEFAULT), Profiler()) {
    init { isRemote = true }
    private val tiles = mutableMapOf<Triple<Int, Int, Int>, TransparentNodeEntity>()
    override fun createChunkProvider() = null
    override fun func_152379_p() = 0
    override fun getEntityByID(id: Int) = null
    override fun blockExists(x: Int, y: Int, z: Int) = y in 0..255
    var reads = 0
    override fun getTileEntity(x: Int, y: Int, z: Int): TransparentNodeEntity? {
        reads++
        return tiles[Triple(x,y,z)]
    }
    override fun isSideSolid(x: Int, y: Int, z: Int, side: ForgeDirection) = false
    override fun getBlock(x: Int, y: Int, z: Int) = null
    override fun getBlockMetadata(x: Int, y: Int, z: Int) = 0

    private val descriptors = WalkKind.entries.associateWith { WalkDescriptor("TestWalk$it", it) }
    fun put(x: Int, y: Int, z: Int, kind: WalkKind) = TransparentNodeEntity().also {
        it.setWorldObj(this)
        it.xCoord = x
        it.yCoord = y
        it.zCoord = z
        it.elementRender = WalkRender(it, descriptors.getValue(kind))
        tiles[Triple(x,y,z)] = it
    }
}

private fun TransparentNodeEntity.boxes() = buildList<AxisAlignedBB> {
    walkBoxes(this@boxes, walkView()!!) { add(it) }
}

class WalkWorldTest {
    @Test fun diagonalFenceReachesOnlyExposedDeckCorners() {
        for (corner in DeckCorner.entries) {
            val w = WalkWorld()
            val fence = w.put(0, 5, 0, WalkKind.DECK)
            fence.elementRender = null
            w.put(corner.dx, 5, corner.dz, WalkKind.DECK)
            fun links(kind: FenceKind) = buildList {
                val view = FenceView(kind)
                forDeckCorners(fence, view, arms(fence, view)) { add(it) }
            }
            assertEquals(listOf(corner), links(FenceKind.PLAIN))
            assertTrue(arms(fence, FenceView(FenceKind.PLAIN)).isEmpty())
            assertTrue(links(FenceKind.ELECTRIC).isEmpty())
            w.put(corner.dx, 5, 0, WalkKind.DECK)
            assertTrue(links(FenceKind.PLAIN).isEmpty())
        }
    }

    @Test fun serverSaveAndPublishPreserveDirectionAndAllEdges() {
        val desc = WalkDescriptor("TestSavedFlight", WalkKind.STAIRS)
        val placed = WalkElement(TransparentNode(), desc)
        placed.front = Direction.ZN
        placed.view.set(Direction.XP, RailMode.ON)
        placed.view.set(Direction.ZP, RailMode.OFF)
        val tag = NBTTagCompound()
        placed.writeToNBT(tag)
        val restored = WalkElement(TransparentNode(), desc)
        restored.readFromNBT(tag)
        val packet = ByteArrayOutputStream()
        restored.networkSerialize(DataOutputStream(packet))
        val client = WalkRender(TransparentNodeEntity(), desc)
        client.networkUnserialize(DataInputStream(packet.toByteArray().inputStream()))
        assertEquals(Direction.ZP, client.view.up)
        assertEquals(placed.view.modes, client.view.modes)
    }

    @Test fun platformLookupsMatchFencePlusOneLowerCheckPerExposedEdge() {
        val w = WalkWorld()
        val n = 32
        val tiles = List(n*n) { w.put(it%n, 5, it/n, WalkKind.DECK) }
        val plain = FenceView(FenceKind.PLAIN)
        for (tile in tiles) arms(tile, plain)
        val baseline = w.reads
        assertEquals(4*n*n, baseline)
        w.reads = 0
        assertEquals(n*n + 4*n, tiles.sumOf { it.boxes().size })
        assertEquals(baseline + 4*n, w.reads)
    }

    @Test fun placingDeckUnderExistingHangersClearsExactlyTwoSegments() {
        val w = WalkWorld()
        val supports = (1..3).map { w.put(0,it,0,WalkKind.SUPPORT) }
        assertTrue(supports.all { it.braced() })
        w.put(0,0,0,WalkKind.DECK)
        assertEquals(listOf(false,false,true), supports.map { it.braced() })
        val player = AxisAlignedBB.getBoundingBox(.2,.125,.2,.8,1.925,.8)
        assertFalse(supports.flatMap { it.boxes() }.any { it.intersectsWith(player) })
    }

    @Test fun platformStairsAndFenceUseActualNeighborPositions() {
        val w = WalkWorld()
        val a = w.put(0,0,0,WalkKind.DECK)
        val stairs = w.put(1,0,0,WalkKind.STAIRS)
        val b = w.put(2,1,0,WalkKind.DECK)
        assertEquals(4,a.boxes().size)
        assertEquals(4,b.boxes().size)
        assertSame(stairs,b.joined(b.walkView()!!,Direction.XN))
        val levels = listOf(a.boxes().first().maxY) + stairs.boxes().take(4).map { it.maxY } + b.boxes().first().maxY
        assertTrue(levels.zipWithNext().all { (lo, hi) -> hi-lo in 0.0..0.5 })
        val fence = w.put(0,0,1,WalkKind.DECK)
        fence.elementRender = null
        assertEquals(listOf(Direction.ZN), arms(fence, FenceView(FenceKind.PLAIN)))
        assertFalse(Direction.ZN in arms(fence, FenceView(FenceKind.ELECTRIC)))
    }
}
