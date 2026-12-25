package mods.eln.mechanical

import mods.eln.misc.Coordinate
import mods.eln.misc.Direction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class ShaftNetworkTest {
    private class Part(override val shaftMass: Double, override val fixesShaftSpeed: Boolean = false) : ShaftElement {
        override val shaftConnectivity = arrayOf(Direction.XN, Direction.XP)
        lateinit var net: ShaftNetwork
        val links = mutableListOf<ShaftPart>()
        override fun coordonate() = Coordinate()
        override fun getShaft(dir: Direction) = net
        override fun setShaft(dir: Direction, net: ShaftNetwork?) { this.net = requireNotNull(net) }
        override fun isShaftElementDestructing() = false
        override fun needPublish() {}
        override fun linkedShaftParts(fromSide: Direction) = links
    }

    @Test
    fun removingFlywheelCannotReconnectThroughStaleLinks() {
        checkSplit(false)
    }

    @Test
    fun onlySideWithFixedShaftStaysLocked() {
        checkSplit(true)
    }

    private fun checkSplit(locked: Boolean) {
        val old = if (locked) StaticShaftNetwork() else ShaftNetwork()
        val line = listOf(Part(5.0), Part(5.0), Part(0.5), Part(50.0), Part(50.0, locked))
        for (part in line) {
            part.net = old
            part.shaftConnectivity.forEach { old.parts.add(ShaftPart(part, it)) }
        }
        line.zipWithNext().forEach { (a, b) ->
            a.links.add(ShaftPart(b, Direction.XN))
            b.links.add(ShaftPart(a, Direction.XP))
        }
        old.updateCache()
        val initialSpeed = if (locked) 0.0 else 120.0
        old.rads = initialSpeed
        old.disconnectShaft(line[3])
        val drive = line.first().net
        assertSame(drive, line[1].net)
        assertSame(drive, line[2].net)
        assertNotSame(drive, line[4].net)
        assertEquals(10.5, drive.mass)
        assertEquals(locked, line[4].net is StaticShaftNetwork)
        assertEquals(initialSpeed, drive.rads)
        drive.rads = 200.0
        assertEquals(200.0, line[2].net.rads)
        if (locked) line[4].net.rads = 200.0
        assertEquals(initialSpeed, line[4].net.rads)
    }
}
