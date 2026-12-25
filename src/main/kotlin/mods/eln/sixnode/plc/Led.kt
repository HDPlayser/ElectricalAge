package mods.eln.sixnode.plc

import mods.eln.cable.CableRenderDescriptor
import mods.eln.i18n.I18N.tr
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.misc.LRDUMask
import mods.eln.misc.VoltageLevelColor
import mods.eln.node.NodeBase
import mods.eln.node.six.*
import mods.eln.sim.IProcess
import mods.eln.sim.mna.component.Resistor
import mods.eln.sim.nbt.NbtElectricalLoad
import mods.eln.sixnode.lampsupply.LampSupplyElement
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.player.EntityPlayerMP
import net.minecraft.init.Items
import net.minecraft.nbt.NBTTagCompound
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.abs

internal const val CHANNEL_LIMIT = 64
internal const val SET_COLOR: Byte = 1
internal const val SET_CHANNEL: Byte = 2
internal const val LED_DATA = 1 shl 13
private const val STRIP = 1 shl 14
private const val LIMIT = 64
internal const val PIXELS = 16

enum class LedKind { STRIP, DATA, CONTROLLER, SCREEN }

class LedDescriptor(name: String?, val kind: LedKind, val tube: Boolean = false) :
    SixNodeDescriptor(name, LedElement::class.java, LedRender::class.java) {
    val cable = CableRenderDescriptor("eln", "sprites/cable.png", if (kind == LedKind.STRIP) 2f else 1f, 0.6f)
    val dataCable = CableRenderDescriptor("eln", "sprites/leddata.png", 1f, 0.6f)

    init {
        voltageLevelColor = if (kind == LedKind.CONTROLLER) VoltageLevelColor.fromVoltage(LED_VOLTAGE)
        else VoltageLevelColor.Neutral
        if (kind == LedKind.SCREEN) setPlaceDirection(arrayOf(Direction.XN, Direction.XP, Direction.ZN, Direction.ZP))
        setDefaultIcon(when (kind) {
            LedKind.SCREEN -> "industrialdatalogger"
            LedKind.STRIP -> "ledstrip"
            LedKind.DATA -> "ledcable"
            LedKind.CONTROLLER -> "ledcontroller"
        })
    }
}

internal data class LedWrite(val port: Int, val pixel: Double?, val color: Int) {
    fun applyTo(frame: IntArray): Boolean {
        if (color !in 0..0xffffff || frame.isEmpty()) return false
        if (pixel == null) frame.fill(color)
        else if (pixel % 1 == 0.0 && pixel.toInt() in frame.indices) frame[pixel.toInt()] = color
        else return false
        return true
    }
}

// The controller determines pixel order, but the physical links determine the shape.
internal fun stripArms(links: LRDUMask, input: LRDU, output: LRDU): List<LRDU> {
    val sides = LRDU.values().filter { links[it] }
    return when {
        sides.isEmpty() -> listOf(LRDU.Left, LRDU.Right)
        sides.size == 1 -> listOf(sides.first(), sides.first().inverse())
        sides.size == 2 && links[input] && links[output] -> listOf(input, output)
        else -> sides
    }
}

private data class Segment(val element: LedElement, val input: LRDU, val output: LRDU)

private fun SixNodeElement.connected(dir: LRDU) = sixNode?.lrduElementMask?.get(side, dir) == true

// Read established links instead of probing the world during a simulation step.
// Internal links store face directions directly, external links use node directions.
private fun SixNodeElement.neighbor(dir: LRDU): Pair<LedElement, LRDU>? {
    val node = sixNode ?: return null
    val toward = side.applyLRDU(dir)
    val along = toward.getLRDUGoingTo(side) ?: return null
    for (link in node.nodeConnectionList) {
        if (link.N1 === link.N2) {
            if (link.dir1 == side && link.lrdu1 == dir)
                return (node.getElement(link.dir2) as? LedElement ?: return null) to link.lrdu2
            if (link.dir2 == side && link.lrdu2 == dir)
                return (node.getElement(link.dir1) as? LedElement ?: return null) to link.lrdu1
        } else {
            val first = link.N1 === node
            if (first && (link.dir1 != toward || link.lrdu1 != along)) continue
            if (!first && (link.dir2 != toward || link.lrdu2 != along)) continue
            val remote = link.otherEndpoint(first)
            return (remote.element as? LedElement ?: return null) to (remote.elementLrdu ?: return null)
        }
    }
    return null
}

// Follow the local direction at each endpoint, including inside and outside corners.
private fun SixNodeElement.trace(start: LRDU, kind: LedKind): List<Segment>? {
    var node = this
    var dir = start
    val path = mutableListOf<Segment>()
    while (node.connected(dir)) {
        val (next, input) = node.neighbor(dir) ?: return null
        if (kind == LedKind.DATA && next.kind == LedKind.SCREEN && path.isNotEmpty())
            return listOf(Segment(next, input, input))
        if (kind == LedKind.DATA && next.kind == LedKind.CONTROLLER && path.isNotEmpty()) {
            if (next.dataSides().singleOrNull() != input) return null
            return listOf(Segment(next, input, input))
        }
        if (next.kind != kind || path.size >= LIMIT) return null
        val exits = LRDU.values().filter { it != input && next.connected(it) }
        if (exits.size > 1) return null
        dir = exits.firstOrNull() ?: input.inverse()
        path.add(Segment(next, input, dir))
        if (exits.isEmpty()) break
        node = next
    }
    return if (kind == LedKind.DATA) null else path
}

internal fun PlcElement.controller(dir: LRDU): LedElement? =
    trace(dir, LedKind.DATA)?.firstOrNull()?.element

class LedElement(node: SixNode, side: Direction, descriptor: SixNodeDescriptor) :
    SixNodeElement(node, side, descriptor) {
    val kind = (descriptor as LedDescriptor).kind
    internal var tubeMounted = (descriptor as LedDescriptor).tube
        private set

    internal fun mountTubeController() {
        require(kind == LedKind.CONTROLLER && side == Direction.YP)
        tubeMounted = true
    }

    internal val panel = if (kind == LedKind.SCREEN) ScreenPanel { needPublish() } else null
    private val supply = NbtElectricalLoad("ledSupply")
    private val load = Resistor(supply, null)
    private var channelConnected = false
    private var channel = "Default channel"
        set(value) {
            if (field != value) channelConnected = false
            field = value
        }
    private var color = 0xffffff
    private val settings = LedSettings()
    private var strips = 0
    private var equivalent = 0.0
    private var plcActive = false
    private var measuredVoltage = 0.0
    private var limit = 500.0
    private var refresh = 0
    private var owner: Any? = null
    private var frame: IntArray? = null
    private var lease = 0
    private var optics = 0
    private var pixels = IntArray(PIXELS)
    private var input = LRDU.Left
    private var output = LRDU.Right
    override var lightValue = 0
        private set

    init {
        when (kind) {
            LedKind.CONTROLLER -> {
                supply.setSerialResistance(0.01)
                electricalLoadList.add(supply)
                electricalComponentList.add(load)
                slowProcessList.add(IProcess { updateController() })
            }
            LedKind.STRIP -> slowProcessList.add(IProcess {
                if (lease > 0 && --lease == 0) show(null, 0, input, output)
            })
            LedKind.SCREEN -> slowProcessList.add(IProcess {
                coordinate?.let { panel!!.update(it, side.inverse) }
            })
            LedKind.DATA -> Unit
        }
    }

    override fun getConnectionMask(lrdu: LRDU) = when (kind) {
        LedKind.STRIP -> STRIP
        LedKind.SCREEN, LedKind.DATA -> LED_DATA
        LedKind.CONTROLLER -> when (lrdu) {
            front -> STRIP
            front.inverse() -> NodeBase.maskElectricalPower
            else -> LED_DATA
        }
    }

    override fun getElectricalLoad(lrdu: LRDU, mask: Int) =
        supply.takeIf { kind == LedKind.CONTROLLER && lrdu == front.inverse() }

    internal fun dataSides() = listOf(front.left(), front.right()).filter { connected(it) }
    internal fun size() = trace(front, LedKind.STRIP)?.size?.times(PIXELS) ?: -1

    internal fun snapshot(count: Int): IntArray =
        frame?.copyOf(count) ?: IntArray(count) { color }

    internal fun drive(token: Any, writes: List<LedWrite>, count: Int): Boolean {
        if (owner !== token) {
            frame = null
            owner = token
        }
        lease = 3
        if (count < 0) return false
        var valid = true
        for (write in writes) {
            val target = frame?.copyOfIfNeeded(count) ?: IntArray(count) { color }
            if (write.applyTo(target)) frame = target else valid = false
        }
        return valid
    }

    private fun IntArray.copyOfIfNeeded(n: Int) = if (size == n) this else copyOf(n)

    private fun updateController() {
        // Expire stale state even when a chunk unload prevents a disconnect callback.
        if (lease > 0 && --lease == 0) frame = null
        val path = trace(front, LedKind.STRIP).orEmpty()
        val count = path.size * PIXELS
        frame = frame?.copyOfIfNeeded(count)
        val maxWatts = ledLimit()
        settings.validate(maxWatts)
        val equivalentStrips = equivalentStrips(frame, color, path.size)
        val power = settings.power(equivalentStrips)
        val resistance = ledResistance(power)
        val wired = connected(front.inverse())
        if (wired && power > 0) load.setResistance(resistance) else load.highImpedance()
        var usingChannel = false
        val voltage = if (wired) supply.voltage else {
            val here = sixNode!!.coordinate
            val source = LampSupplyElement.channelMap[channel]?.mapNotNull {
                val at = it.element.sixNode?.coordinate ?: return@mapNotNull null
                if (at.dimension != here.dimension) return@mapNotNull null
                val distance = at.trueDistanceTo(here)
                if (distance < it.element.range && it.element.getChannelState(it.id)) distance to it.element else null
            }?.minByOrNull { it.first }?.second
            usingChannel = source != null
            if (power > 0) source?.addToRp(resistance)
            source?.powerLoad?.voltage ?: 0.0
        }
        val reading = abs(voltage).takeIf { it.isFinite() } ?: 0.0
        val refreshBeam = refresh++ % BEAM_PERIOD == 0
        if (channelConnected != usingChannel || plcActive != (frame != null) ||
            strips != path.size || limit != maxWatts || equivalent != equivalentStrips ||
            (refreshBeam && abs(measuredVoltage - reading) >= 0.005)) {
            channelConnected = usingChannel
            plcActive = frame != null
            strips = path.size
            limit = maxWatts
            equivalent = equivalentStrips
            measuredVoltage = reading
            needPublish()
        }
        val colors = if (reading >= LED_MIN_VOLTAGE && power > 0) frame ?: IntArray(count) { color } else null
        path.forEachIndexed { index, segment ->
            segment.element.show(colors, index * PIXELS, segment.input, segment.output, settings)
        }
        if (refreshBeam && colors != null && settings.beam) project(path, colors)
    }

    private fun project(path: List<Segment>, colors: IntArray) {
        val rays = fanOffsets(settings.angle)
        var start = 0
        while (start < path.size) {
            val first = path[start]
            var end = start + 1
            // Share a fan across up to four adjacent straight strips, never around a bend.
            if (first.input.inverse() == first.output) {
                while (end < path.size && end - start < 4 && path[end].element.side == first.element.side &&
                    path[end].input == first.input && path[end].output == first.output) end++
            }
            var sum = 0
            var brightest = 0
            var origin = start
            for (index in start until end) {
                var value = 0
                for (i in 0 until PIXELS) value += intensity(colors[index * PIXELS + i])
                sum += value
                if (value > brightest || value == brightest && index == (start + end) / 2) {
                    brightest = value
                    origin = index
                }
            }
            val watts = settings.power(sum / (255.0 * PIXELS * (end - start)))
            val strip = path[origin].element
            if (watts > 0) strip.coordinate?.let {
                projectLed(it, strip.side.inverse, strip.side.applyLRDU(first.input.left()), rays,
                    beamLevel(watts, settings.angle))
            }
            start = end
        }
    }

    private fun show(colors: IntArray?, offset: Int, from: LRDU, to: LRDU, controller: LedSettings = settings) {
        lease = if (colors == null) 0 else 3
        var changed = from != input || to != output || settings.diffuser != controller.diffuser
        if (tubeMounted) {
            val next = tubeOptics(controller)
            if (next != optics) changed = true
            optics = next
        }
        settings.diffuser = controller.diffuser
        input = from
        output = to
        for (i in pixels.indices) {
            val rgb = dimPixel(colors?.get(offset + i) ?: 0, controller.brightness)
            if (pixels[i] != rgb) changed = true
            pixels[i] = rgb
        }
        if (!changed) return
        lightValue = pixels.sumOf { maxOf(it shr 16, it shr 8 and 255, it and 255) } * 15 / (255 * PIXELS)
        sixNode!!.recalculateLightValue()
        needPublish()
    }

    override fun unload() {
        panel?.detach()
        super.unload()
    }

    override fun destroy(entityPlayer: EntityPlayerMP?) {
        panel?.detach()
        super.destroy(entityPlayer)
    }

    override fun hasGui() = kind == LedKind.CONTROLLER

    override fun onBlockActivated(entityPlayer: EntityPlayer, side: Direction, vx: Float, vy: Float, vz: Float): Boolean {
        if (panel != null && !entityPlayer.worldObj.isRemote) {
            val at = coordinate ?: return false
            if (panel.rightClick(entityPlayer, at, this.side)) return true
        }
        val held = entityPlayer.heldItem
        if (hasGui() && held?.item === Items.name_tag && held.hasDisplayName()) {
            channel = held.displayName.take(CHANNEL_LIMIT)
            needPublish()
            return true
        }
        return super.onBlockActivated(entityPlayer, side, vx, vy, vz)
    }

    override fun networkUnserialize(stream: DataInputStream, player: EntityPlayerMP?) {
        val at = sixNode!!.coordinate
        if (!hasGui() || player == null || player.worldObj !== at.world() ||
            player.getDistanceSq(at.x + 0.5, at.y + 0.5, at.z + 0.5) > 64) return
        when (stream.readByte()) {
            SET_WATTS -> settings.watts = stream.readDouble().takeIf { it.isFinite() } ?: return
            SET_DIMMER -> settings.brightness = stream.readInt()
            SET_ANGLE -> settings.angle = stream.readInt()
            SET_DIFFUSER -> settings.diffuser = stream.readInt() != 0
            SET_BEAM -> settings.beam = stream.readInt() != 0
            SET_COLOR -> color = stream.readInt() and 0xffffff
            SET_CHANNEL -> channel = stream.readUTF().take(CHANNEL_LIMIT)
            else -> return
        }
        settings.validate(ledLimit())
        needPublish()
    }

    override fun networkSerialize(stream: DataOutputStream) {
        super.networkSerialize(stream)
        panel?.write(stream)
        if (hasGui()) {
            stream.writeInt(color)
            stream.writeUTF(channel)
            settings.write(stream)
            stream.writeDouble(ledLimit())
            stream.writeByte(strips)
            stream.writeDouble(equivalent)
            stream.writeDouble(measuredVoltage)
            stream.writeBoolean(frame != null)
            stream.writeBoolean(channelConnected)
            stream.writeBoolean(tubeMounted)
        }
        if (kind == LedKind.STRIP) {
            stream.writeBoolean(settings.diffuser)
            stream.writeShort(tubeDirections(input.dir, output.dir, optics))
            pixels.forEach(stream::writeInt)
        }
    }

    override fun writeToNBT(nbt: NBTTagCompound) {
        super.writeToNBT(nbt)
        panel?.save(nbt)
        if (hasGui()) {
            nbt.setInteger("ledColor", color)
            nbt.setString("ledChannel", channel)
            nbt.setDouble("ledWatts", settings.watts)
            nbt.setInteger("ledBrightness", settings.brightness)
            nbt.setInteger("ledAngle", settings.angle)
            nbt.setBoolean("ledDiffuser", settings.diffuser)
            nbt.setBoolean("ledBeam", settings.beam)
            nbt.setBoolean("ledTubeMount", tubeMounted)
        }
    }

    override fun readFromNBT(nbt: NBTTagCompound) {
        super.readFromNBT(nbt)
        panel?.load(nbt)
        if (nbt.hasKey("ledColor")) color = nbt.getInteger("ledColor") and 0xffffff
        if (nbt.hasKey("ledChannel")) channel = nbt.getString("ledChannel").take(CHANNEL_LIMIT)
        if (hasGui()) {
            if (nbt.hasKey("ledWatts")) settings.watts = nbt.getDouble("ledWatts")
            if (nbt.hasKey("ledBrightness")) settings.brightness = nbt.getInteger("ledBrightness")
            if (nbt.hasKey("ledAngle")) settings.angle = nbt.getInteger("ledAngle")
            settings.diffuser = nbt.getBoolean("ledDiffuser")
            settings.beam = nbt.getBoolean("ledBeam")
            tubeMounted = side == Direction.YP && nbt.getBoolean("ledTubeMount")
            settings.validate(ledLimit())
        }
    }
}
