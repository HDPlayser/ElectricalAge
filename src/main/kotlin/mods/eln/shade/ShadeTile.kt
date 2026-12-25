package mods.eln.shade

import mods.eln.Eln
import mods.eln.misc.Coordinate
import mods.eln.sim.IProcess
import mods.eln.sixnode.lampsupply.LampSupplyElement
import mods.eln.sixnode.wirelesssignal.IWirelessSignalSpot
import mods.eln.sixnode.wirelesssignal.WirelessUtils
import net.minecraft.inventory.InventoryBasic
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.network.NetworkManager
import net.minecraft.network.play.server.S35PacketUpdateTileEntity
import net.minecraft.tileentity.TileEntity
import net.minecraft.util.AxisAlignedBB
import kotlin.math.*

internal data class ShadeOutput(val position: Double? = null, val angle: Double? = null, val combined: Boolean = false)

internal class ShadeSender {
    private var last = emptyMap<String, ShadeOutput>()
    fun update(outputs: Map<String, ShadeOutput>, send: (String, ShadeOutput) -> Unit) {
        for ((name, value) in outputs) {
            val old = last[name]
            if (value == old) continue
            if (value.combined) send(name, value)
            else {
                if (value.position != null && value.position != old?.position) send(name, ShadeOutput(position = value.position))
                if (value.angle != null && value.angle != old?.angle) send(name, ShadeOutput(angle = value.angle))
            }
        }
        last = outputs
    }
    fun transmit(at: Coordinate, outputs: Map<String, ShadeOutput>) {
        if (outputs != last) ShadeRadio.controllers[this] = at to outputs.keys.toSet()
        update(outputs) { channel, output ->
            ShadeRadio.send(at, channel, output.position == null, output.position ?: output.angle,
                finalAngle = output.angle.takeIf { output.combined })
        }
    }
    fun clear() {
        ShadeRadio.controllers.remove(this)
        last = emptyMap()
    }
}

// A blind's connection display searches backwards, keeping each hop's transmitter range.
internal class ShadeReach(
    private val origin: Coordinate,
    private val reverse: Boolean = false,
    private val range: Int = Eln.config.getIntOrElse("wireless.transmitter.maxRangeBlocks", 32),
    private val spots: List<IWirelessSignalSpot> = IWirelessSignalSpot.spots
) {
    private data class Point(val at: Coordinate, val range: Int)

    private fun linked(a: Point, b: Point) = if (reverse)
        WirelessUtils.isInRange(b.at, a.at, b.range.toDouble())
    else WirelessUtils.isInRange(a.at, b.at, a.range.toDouble())

    private val repeaters by lazy {
        val remaining = spots.map { Point(it.coordonate, it.range) }
            .filterTo(mutableListOf()) { it.at.dimension == origin.dimension }
        val reached = mutableListOf<Point>()
        var source = Point(origin, range)
        var next = 0
        while (remaining.isNotEmpty()) {
            val candidates = remaining.iterator()
            while (candidates.hasNext()) {
                val candidate = candidates.next()
                if (linked(source, candidate)) {
                    reached.add(candidate)
                    candidates.remove()
                }
            }
            if (next == reached.size) break
            source = reached[next++]
        }
        reached
    }

    fun contains(at: Coordinate): Boolean {
        if (at.dimension != origin.dimension) return false
        // Preserve the original direct link. Only relayed paths use radio attenuation.
        if (origin.trueDistanceTo(at) <= range) return true
        val target = Point(at, range)
        return repeaters.any { linked(it, target) }
    }
}

internal object ShadeRadio {
    val loaded = mutableSetOf<ShadeTile>()
    val controllers = mutableMapOf<ShadeSender, Pair<Coordinate, Set<String>>>()

    fun connections(tile: ShadeTile, panel: Boolean): Int {
        if (tile.channel.isBlank() || !panel && tile.kind == 0) return 0
        val reach = ShadeReach(Coordinate(tile), reverse = !panel)
        val count = loaded.count {
            it.channel == tile.channel && (if (panel) it.kind != 0 && it.first else it.getBlockType() === Shades.switch) &&
                reach.contains(Coordinate(it))
        }
        return count + if (panel) 0 else controllers.values.count { (at, names) -> tile.channel in names && reach.contains(at) }
    }

    // Null value stops travel. Relative commands tilt the slats without changing travel.
    fun send(at: Coordinate, channel: String, tilt: Boolean, value: Double?, relative: Boolean = false,
             finalAngle: Double? = null) {
        if (channel.isBlank()) return
        val reach = ShadeReach(at)
        for (tile in loaded) {
            if (tile.kind == 0 || !tile.first || tile.channel != channel) continue
            if (!reach.contains(Coordinate(tile))) continue
            if (relative && tile.kind == 1) tile.command(false, if (value!! > 0) 0.0 else 100.0, false)
            else tile.command(tilt, if (relative) value?.unaryMinus() else value, relative, finalAngle)
        }
    }
}

internal const val HOUSING_BOTTOM = 0.6
internal const val SLAT_LIMIT = 80.0
internal fun blocksRain(kind: Int, angle: Double) = kind == 1 || kind == 2 && abs(angle) >= SLAT_LIMIT
internal fun slatAngle(value: Double) = value.coerceIn(-SLAT_LIMIT, SLAT_LIMIT)

internal fun travelTilt(drop: Double, goal: Double, requested: Double) = when {
    goal - drop > 1e-8 -> SLAT_LIMIT
    drop - goal > 1e-8 -> -SLAT_LIMIT
    else -> slatAngle(requested)
}

internal fun approach(now: Double, goal: Double, step: Double): Double =
    if (abs(goal - now) <= step + 1e-9) goal else now + sign(goal - now) * step

// One metadata bit selects the axis, the other three encode the occupied eighths.
internal fun curtainMeta(drop: Double, cell: Int, orientation: Int): Int? {
    val depth = ceil((drop - (cell - 1)) * 8 - 1e-9).toInt()
    if (depth <= 0) return null
    return (depth.coerceAtMost(8) - 1) * 2 + (orientation and 1)
}

class ShadeTile : TileEntity() {
    private var restoring = false
    val inventory = object : InventoryBasic("eln.shade", false, 1) {
        override fun getInventoryStackLimit() = 1
        override fun markDirty() {
            super.markDirty()
            val world = this@ShadeTile.worldObj ?: return
            if (world.isRemote || restoring) return
            val type = when (getStackInSlot(0)?.item) {
                Shades.roller -> 1
                Shades.slats -> 2
                else -> 0
            }
            if (type == kind) return
            if (kind != 0) empty()
            if (type != 0) insert(type)
        }
    }
    var kind = 0
    var channel = ""
    var supply = ""
    var height = 0
    var drop = 0.0
    var angle = 0.0
    var first = true
    var last = true
    private var target = 0.0
    private var tilt = 0.0
    private var finalTilt: Double? = null
    private var active = false
    private var moving = false
    private var needsCollisionSync = true
    var running = false
        private set
    private var powered = false
    val alongZ get() = getBlockMetadata() and 1 != 0

    fun supplies(): List<LampSupplyElement.PowerSupplyChannelHandle> {
        if (supply.isBlank()) return emptyList()
        val pos = Coordinate(this)
        return LampSupplyElement.channelMap[supply].orEmpty().filter {
            val at = it.element.sixNode!!.coordinate
            at.dimension == pos.dimension && at.trueDistanceTo(pos) < it.element.range && it.element.getChannelState(it.id)
        }
    }

    private val motor = IProcess {
        powered = false
        if (moving) {
            val pos = Coordinate(this)
            val handle = supplies().minByOrNull { it.element.sixNode!!.coordinate.trueDistanceTo(pos) }
            if (handle != null) {
                val source = handle.element
                val nominal = source.descriptor.nominalVoltage
                powered = abs(source.powerLoad.state) >= nominal * 0.8
                if (powered) source.addToRp(nominal * nominal / 40.0)
            }
        }
    }

    private fun detach() {
        ShadeRadio.loaded.remove(this)
        if (active) {
            Eln.simulator.removeSlowProcess(motor)
            active = false
        }
    }

    override fun invalidate() { detach(); super.invalidate() }
    override fun onChunkUnload() { detach(); super.onChunkUnload() }

    fun changed() {
        markDirty()
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord)
    }

    private fun neighbor(offset: Int): ShadeTile? {
        val x = xCoord + if (alongZ) 0 else offset
        val z = zCoord + if (alongZ) offset else 0
        if (!worldObj.blockExists(x, yCoord, z)) return null
        val t = worldObj.getTileEntity(x, yCoord, z) as? ShadeTile ?: return null
        return t.takeIf { kind != 0 && it.kind == kind && it.getBlockMetadata() == getBlockMetadata() }
    }

    fun row(): List<ShadeTile> {
        val head = generateSequence(this) { it.neighbor(-1) }.last()
        return generateSequence(head) { it.neighbor(1) }.toList()
    }

    fun flipWallSide() {
        val direction = getBlockMetadata() xor 2
        for (part in row()) {
            worldObj.setBlockMetadataWithNotify(part.xCoord, part.yCoord, part.zCoord, direction, 3)
            part.collision(part.drop, part.drop, direction)
            part.changed()
        }
    }

    fun insert(type: Int) {
        kind = type
        // Extending the row at its leading end must preserve the configured channels.
        val existing = neighbor(-1) ?: neighbor(1)
        if (existing != null) {
            channel = existing.channel
            supply = existing.supply
            target = existing.target
            tilt = existing.tilt
            finalTilt = existing.finalTilt
        }
        changed()
    }

    fun command(rotate: Boolean, value: Double?, relative: Boolean, finalAngle: Double? = null) {
        if (rotate) {
            if (kind != 2 || value == null) return
            finalTilt = null
            tilt = slatAngle(if (relative) tilt + value else value)
        } else {
            finalTilt = if (kind == 2 && value != null) finalAngle?.let(::slatAngle) else null
            target = value ?: drop * 100 / (height + HOUSING_BOTTOM)
            if (value == null) tilt = angle
        }
        markDirty()
    }

    internal fun obstacles(): List<ShadeObstacle> {
        val dir = getBlockMetadata()
        val mount = ShadeMount.fromMeta(dir)
        if (kind == 0 || height >= (if (mount.horizontal) ROOF_REACH else yCoord)) return emptyList()
        return row().mapNotNull { part ->
            val x = part.xCoord + mount.dx * (height + 1)
            val y = part.yCoord + mount.dy * (height + 1)
            val z = part.zCoord + mount.dz * (height + 1)
            if (!worldObj.blockExists(x, y, z)) return@mapNotNull null
            val block = worldObj.getBlock(x, y, z)
            if (worldObj.shadePassage(x, y, z, block, dir)) null
            else ShadeObstacle(x, y, z, net.minecraft.block.Block.getIdFromBlock(block))
        }
    }

    private fun clearance(): Int? {
        val orientation = getBlockMetadata()
        val mount = ShadeMount.fromMeta(orientation)
        val maxDistance = if (mount.horizontal) ROOF_REACH else yCoord
        var count = 0
        while (count < maxDistance) {
            val x = xCoord + mount.dx * (count + 1)
            val y = yCoord + mount.dy * (count + 1)
            val z = zCoord + mount.dz * (count + 1)
            if (mount.horizontal && !worldObj.blockExists(x, y, z)) return null
            val block = worldObj.getBlock(x, y, z)
            if (!worldObj.shadePassage(x, y, z, block, orientation)) break
            // Restore collision when a cable is removed or a temporary light expires.
            if (block === net.minecraft.init.Blocks.air && count + HOUSING_BOTTOM < drop - 1e-8)
                needsCollisionSync = true
            count++
        }
        return count
    }

    private fun collision(old: Double, next: Double, orientation: Int = getBlockMetadata(), rotation: Double = angle) {
        val mount = ShadeMount.fromMeta(orientation)
        val cell = when {
            !mount.horizontal -> if (orientation and 2 == 0) Shades.curtain else Shades.closedCurtain
            blocksRain(kind, rotation) -> Shades.roof
            else -> Shades.openRoof
        }
        for (i in 1..ceil(max(old, next) - HOUSING_BOTTOM).toInt()) {
            val x = xCoord + mount.dx * i
            val y = yCoord + mount.dy * i
            val z = zCoord + mount.dz * i
            val block = worldObj.getBlock(x, y, z)
            val occupied = if (mount.horizontal) Shades.isRoof(block) else Shades.isCurtain(block)
            if (!occupied && block !== net.minecraft.init.Blocks.air) continue
            val previous = worldObj.getBlockMetadata(x, y, z)
            if (mount.horizontal && occupied && (previous and 3) != (orientation and 3)) continue
            val meta = if (mount.horizontal) roofMeta(next - HOUSING_BOTTOM, i, orientation)
                else curtainMeta(next - HOUSING_BOTTOM, i, orientation)
            if (meta == null) {
                if (occupied) worldObj.setBlockToAir(x, y, z)
            } else if (block !== cell || previous != meta) worldObj.setBlock(x, y, z, cell, meta, 2)
        }
    }

    fun empty(orientation: Int = getBlockMetadata()) {
        detach()
        powered = false
        collision(drop, 0.0, orientation)
        kind = 0
        height = 0
        drop = 0.0
        angle = 0.0
        target = 0.0
        tilt = 0.0
        finalTilt = null
        moving = false
        running = false
        changed()
    }

    override fun updateEntity() {
        if (worldObj.isRemote) return
        if (kind == 0) {
            if (getBlockType() === Shades.switch) ShadeRadio.loaded.add(this)
            return
        }
        if (!active) {
            ShadeRadio.loaded.add(this)
            Eln.simulator.addSlowProcess(motor)
            active = true
        }
        if (neighbor(-1) != null) {
            moving = false
            return
        }
        val row = row()
        val limit = row.minOf {
            it.clearance() ?: run {
                moving = false
                if (running) {
                    running = false
                    changed()
                }
                return
            }
        }
        val goal = (limit + HOUSING_BOTTOM) * target / 100.0
        if (kind == 2) {
            tilt = travelTilt(drop, goal, finalTilt ?: tilt)
            if (abs(drop - goal) <= 1e-8) finalTilt = null
        }
        moving = abs(drop - goal) > 1e-8 || angle != tilt
        val drive = moving && powered
        val next = min(limit + HOUSING_BOTTOM, if (drive && angle == tilt) approach(drop, goal, 0.05) else drop)
        val rotation = if (moving && powered) approach(angle, tilt, 4.5) else angle
        for ((i, part) in row.withIndex()) {
            val left = i == 0
            val right = i == row.lastIndex
            if (!part.needsCollisionSync && part.running == (left && drive) && part.height == limit && part.drop == next && part.angle == rotation &&
                part.first == left && part.last == right && part.channel == channel &&
                part.supply == supply && part.target == target && part.tilt == tilt && part.finalTilt == finalTilt) continue
            part.collision(part.drop, next, rotation = rotation)
            part.needsCollisionSync = false
            part.running = left && drive
            part.height = limit
            part.first = left
            part.last = right
            part.drop = next
            part.angle = rotation
            part.target = target
            part.tilt = tilt
            part.finalTilt = finalTilt
            part.channel = channel
            part.supply = supply
            part.changed()
        }
    }

    override fun writeToNBT(n: NBTTagCompound) {
        super.writeToNBT(n)
        n.setInteger("kind", kind)
        inventory.getStackInSlot(0)?.let { n.setTag("insert", it.writeToNBT(NBTTagCompound())) }
        n.setString("channel", channel)
        n.setString("supply", supply)
        n.setInteger("height", height)
        n.setDouble("drop", drop)
        n.setBoolean("topMounted", true)
        n.setDouble("angle", angle)
        n.setDouble("target", target)
        n.setDouble("tilt", tilt)
        finalTilt?.let { n.setDouble("finalTilt", it) } ?: n.removeTag("finalTilt")
        n.setBoolean("first", first)
        n.setBoolean("last", last)
    }

    override fun readFromNBT(n: NBTTagCompound) {
        super.readFromNBT(n)
        kind = n.getInteger("kind")
        restoring = true
        inventory.setInventorySlotContents(0, if (n.hasKey("insert")) ItemStack.loadItemStackFromNBT(n.getCompoundTag("insert"))
            else when (kind) {
                1 -> ItemStack(Shades.roller)
                2 -> ItemStack(Shades.slats)
                else -> null
            })
        restoring = false
        channel = channelName(n.getString("channel"))
        supply = channelName(n.getString("supply"))
        height = n.getInteger("height")
        drop = n.getDouble("drop")
        if (!n.getBoolean("topMounted") && drop > 0) drop += HOUSING_BOTTOM
        angle = slatAngle(n.getDouble("angle"))
        target = n.getDouble("target")
        tilt = slatAngle(n.getDouble("tilt"))
        finalTilt = if (n.hasKey("finalTilt")) slatAngle(n.getDouble("finalTilt")) else null
        first = n.getBoolean("first")
        last = n.getBoolean("last")
    }

    override fun getDescriptionPacket() =
        S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 1, NBTTagCompound().also {
            writeToNBT(it)
            it.setBoolean("running", running)
        })

    override fun onDataPacket(net: NetworkManager, pkt: S35PacketUpdateTileEntity) {
        val n = pkt.func_148857_g()
        readFromNBT(n)
        val wasRunning = running
        running = n.getBoolean("running")
        if (running && !wasRunning) ShadeClient.startMotor(this)
    }

    override fun getRenderBoundingBox(): AxisAlignedBB {
        // FastCraft 1.25 skips its camera-based occlusion test for Forge's infinite box.
        if (kind == 2 && drop > 0.0 && ShadeShadowPass.active()) return INFINITE_EXTENT_AABB
        val mount = ShadeMount.fromMeta(getBlockMetadata())
        val length = height.toDouble()
        return AxisAlignedBB.getBoundingBox(xCoord.toDouble(), yCoord.toDouble(), zCoord.toDouble(),
            xCoord + 1.0, yCoord + 1.0, zCoord + 1.0)
            .addCoord(mount.dx * length, mount.dy * length, mount.dz * length)
    }
}
