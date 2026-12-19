package mods.eln.sixnode.plc

import mods.eln.misc.Coordinate
import mods.eln.misc.Direction
import net.minecraft.nbt.NBTTagCompound
import java.io.DataInputStream
import java.io.DataOutputStream

internal const val MONITOR_PORT = -2

internal class ScreenInput(val send: (ScreenClick) -> Unit = {}) {
    private var target: ScreenPanel? = null
    var image: MonitorFrame? = null
        private set

    fun connect(tile: ScreenPanel?, frame: MonitorFrame?) {
        if (target === tile && image == frame) return
        target?.let { it.inputs.remove(this); it.wall?.dirty = true }
        target = tile
        image = frame
        tile?.let { it.inputs.add(this); it.wall?.dirty = true }
    }
}

internal class Wall(val panels: Map<Cell, ScreenPanel>, val bounds: Area) {
    var dirty = true
    private var active: ScreenInput? = null
    private var displayed: MonitorFrame? = null

    fun click(panel: ScreenPanel, u: Double, v: Double): Boolean {
        if (panel.conflict) return false
        val source = active ?: return false
        // An animated source may already have queued the next frame.
        if (dirty && panels.values.asSequence().flatMap { it.inputs }.singleOrNull() !== source) return false
        val event = displayed?.hit(panel, u, v) ?: return false
        source.send(event)
        return true
    }

    fun update() {
        if (!dirty) return
        dirty = false
        val sources = panels.values.flatMap { it.inputs }
        active = sources.singleOrNull()
        displayed = active?.image
        for ((cell, tile) in panels) {
            tile.display(cell.x - bounds.left, cell.y - bounds.top, bounds.size, sources.size > 1, displayed)
        }
    }
}

// Only loaded server tiles participate. Rebuild the plane on structural changes,
// never walk the wall from each individual cable or load chunks during a scan.
internal object Screens {
    private val changed = mutableSetOf<Plane>()
    private val planeTiles = mutableMapOf<Plane, MutableSet<ScreenPanel>>()
    data class Plane(val dimension: Int, val facing: Direction, val depth: Int)

    fun add(tile: ScreenPanel) {
        planeTiles.getOrPut(tile.plane) { mutableSetOf() }.add(tile)
        changed.add(tile.plane)
    }

    fun remove(tile: ScreenPanel) {
        val members = planeTiles.getValue(tile.plane)
        members.remove(tile)
        if (members.isEmpty()) {
            changed.remove(tile.plane)
            planeTiles.remove(tile.plane)
        } else changed.add(tile.plane)
        tile.wall = null
        tile.inputs.toList().forEach { it.connect(null, null) }
    }

    fun rebuild(plane: Plane) {
        if (!changed.remove(plane)) return
        val pending = planeTiles.getValue(plane).associateByTo(linkedMapOf()) { it.cell }
        val former = pending.values.filter { it.area != null }.groupBy { it.area }.toMutableMap()
        while (pending.isNotEmpty()) {
            val queue = ArrayDeque<Cell>()
            queue.add(pending.keys.first())
            val group = mutableMapOf<Cell, ScreenPanel>()
            while (queue.isNotEmpty()) {
                val c = queue.removeFirst()
                val tile = pending.remove(c) ?: continue
                group[c] = tile
                // Keep disconnected fragments together when a hole cuts a narrow screen.
                former.remove(tile.area)?.forEach { queue.add(it.cell) }
                queue.add(Cell(c.x + 1, c.y))
                queue.add(Cell(c.x - 1, c.y))
                queue.add(Cell(c.x, c.y + 1))
                queue.add(Cell(c.x, c.y - 1))
            }
            val old = group.values.mapNotNull { it.area }.maxByOrNull { it.size.width.toLong() * it.size.height }
            val reference = group.values.first()
            val area = if (old != null && !reference.fullyLoaded(old)) old else Area.resolve(group.keys, old)
            val active = group.filterKeys { area != null && it in area }
            val wall = area?.let { Wall(active, it) }
            for ((cell, tile) in group) {
                tile.wall = wall?.takeIf { cell in active }
                val next = tile.wall?.bounds
                if (tile.area != next) {
                    tile.area = next
                    tile.changed()
                }
                if (next == null) tile.display(0, 0, ScreenSize(1, 1), false, null)
            }
        }
    }
}

internal class ScreenPanel(val changed: () -> Unit = {}) {
    internal val inputs = mutableSetOf<ScreenInput>()
    internal var wall: Wall? = null
    internal var area: Area? = null
    internal lateinit var position: Coordinate
    internal lateinit var plane: Screens.Plane
    internal lateinit var cell: Cell
    internal var column = 0
    internal var row = 0
    internal var size = ScreenSize(1, 1)
    internal var conflict = false
    internal var image: MonitorFrame? = null
    private var registered = false

    fun update(at: Coordinate, facing: Direction) {
        if (!registered) {
            position = at
            val xCoord = at.x
            val yCoord = at.y
            val zCoord = at.z
            plane = Screens.Plane(at.dimension, facing, if (facing.int < 2) xCoord else zCoord)
            cell = Cell(when (facing) {
                Direction.XP -> -zCoord
                Direction.XN -> zCoord
                Direction.ZN -> -xCoord
                else -> xCoord
            }, -yCoord)
            registered = true
            Screens.add(this)
            return
        }
        Screens.rebuild(plane)
        wall?.update()
    }

    // A chunk disappearing is not a player removing the outer columns.
    internal fun fullyLoaded(bounds: Area): Boolean {
        val worldObj = position.world()
        val alongX = plane.facing.int >= 4
        val sign = if (plane.facing == Direction.ZN || plane.facing == Direction.XP) -1 else 1
        val first = (bounds.left * sign) shr 4
        val last = (bounds.right * sign) shr 4
        return (minOf(first, last)..maxOf(first, last)).all { chunk ->
            if (alongX) worldObj.blockExists(chunk shl 4, position.y, position.z)
            else worldObj.blockExists(position.x, position.y, chunk shl 4)
        }
    }

    fun detach() {
        if (registered) Screens.remove(this)
        registered = false
    }

    fun save(tag: NBTTagCompound) {
        area?.let { tag.setIntArray("bounds", intArrayOf(it.left, it.top, it.right, it.bottom)) }
    }

    fun load(tag: NBTTagCompound) {
        val a = tag.getIntArray("bounds")
        if (a.size == 4) area = Area(a[0], a[1], a[2], a[3])
    }

    internal fun display(x: Int, y: Int, dimensions: ScreenSize, error: Boolean, frame: MonitorFrame?) {
        val visible = frame?.forPanel(x, y)
        if (column == x && row == y && dimensions == size && error == conflict && visible == image) return
        column = x
        row = y
        size = dimensions
        conflict = error
        image = visible
        changed()
    }

    fun write(out: DataOutputStream) {
        out.writeInt(column)
        out.writeInt(row)
        out.writeInt(size.width)
        out.writeInt(size.height)
        out.writeBoolean(conflict)
        val data = image?.encode() ?: ByteArray(0)
        out.writeInt(data.size)
        out.write(data)
    }

    fun read(input: DataInputStream) {
        column = input.readInt()
        row = input.readInt()
        size = ScreenSize(input.readInt(), input.readInt())
        conflict = input.readBoolean()
        val length = input.readInt()
        require(length in 0..1048576)
        image = if (length == 0) null else decodeFrame(ByteArray(length).also(input::readFully))
    }
}
