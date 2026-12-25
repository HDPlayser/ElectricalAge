package mods.eln.sixnode.plc

import mods.eln.Eln
import mods.eln.sixnode.mqttmeter.PlcMeterData
import mods.eln.i18n.I18N.tr
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.misc.Obj3D
import mods.eln.node.NodeBase
import mods.eln.node.NodeConnection
import mods.eln.node.six.*
import mods.eln.sim.ElectricalConnection
import mods.eln.sim.ElectricalLoad
import mods.eln.sim.IProcess
import mods.eln.sim.nbt.NbtElectricalGateInputOutput
import mods.eln.sim.nbt.NbtElectricalGateOutputProcess
import mods.eln.sixnode.electricalcable.ElectricalSignalBusCableElement
import mods.eln.sixnode.electricalmath.ElectricalMathDescriptor
import mods.eln.wiki.GuiVerticalExtender
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.player.EntityPlayerMP
import net.minecraft.inventory.Container
import net.minecraft.inventory.ICrafting
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import java.io.DataInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.concurrent.atomic.AtomicReference

class PlcDescriptor(name: String?, model: Obj3D?) : ElectricalMathDescriptor(name, model) {
    init {
        ElementClass = PlcElement::class.java
        RenderClass = PlcRender::class.java
        setDefaultIcon("signalprocessor")
    }

    override fun addInformation(stack: ItemStack, player: EntityPlayer?, lines: MutableList<String>, advanced: Boolean) {
        lines.add(tr("Four programmable signal ports with 16 bus channels each."))
    }

    override fun top(y: Int, extender: GuiVerticalExtender, stack: ItemStack) = y
}

class PlcContainer(val plc: PlcElement?) : Container() {
    // Each viewer has a separate container. Only send changed channels to that viewer.
    internal val readings = IntArray(CHANNELS) { Int.MIN_VALUE }
    val sizes = IntArray(4) { -1 }
    private var sentLog: List<String>? = null

    override fun detectAndSendChanges() {
        super.detectAndSendChanges()
        val unit = plc ?: return
        if (crafters.isEmpty()) return
        for (port in sizes.indices) {
            val size = unit.sizes[port]
            if (size == sizes[port]) continue
            sizes[port] = size
            for (viewer in crafters) (viewer as ICrafting).sendProgressBarUpdate(this, CHANNELS + port, size)
        }
        val lines = unit.log
        if (sentLog != lines) {
            for (player in crafters.filterIsInstance<EntityPlayerMP>()) {
                val packet = ByteArrayOutputStream()
                val stream = DataOutputStream(packet)
                unit.preparePacketForClient(stream)
                PlcLog.write(stream, lines)
                unit.sendPacketToClient(packet, player)
            }
            sentLog = lines
        }
        for (i in readings.indices) {
            val reading = unit.reading(i)
            if (readings[i] == reading) continue
            readings[i] = reading
            for (viewer in crafters) (viewer as ICrafting).sendProgressBarUpdate(this, i, reading)
        }
    }

    override fun updateProgressBar(id: Int, value: Int) {
        if (id - CHANNELS in sizes.indices) sizes[id - CHANNELS] = value
        if (id in readings.indices) readings[id] = value
    }

    override fun canInteractWith(player: EntityPlayer): Boolean {
        val unit = plc ?: return true
        val node = unit.sixNode ?: return false
        val at = node.coordinate
        return node.getElement(unit.side) === unit && player.worldObj === at.world() &&
            player.getDistanceSq(at.x + 0.5, at.y + 0.5, at.z + 0.5) <= 64
    }
}

class PlcElement(node: SixNode, side: Direction, descriptor: SixNodeDescriptor) :
    SixNodeElement(node, side, descriptor) {
    private val pins = Array(CHANNELS) { NbtElectricalGateInputOutput("plcIn$it") }
    private val drivers = Array(CHANNELS) { NbtElectricalGateOutputProcess("plcOut$it", pins[it]) }
    private var source = ""
    private var revision = java.util.UUID.randomUUID().toString()
    private var draft: String? = null
    private var syntaxLine = 0
    private val shadeSender = mods.eln.shade.ShadeSender()
    private var radio: PlcRadio? = null
    private var runtime: PlcRuntime? = null
    private val pendingSource = AtomicReference<String?>()
    private var fault = false
    internal var log = emptyList<String>()
        private set

    internal fun reading(i: Int): Int {
        val driver = drivers[i]
        val input = driver.isHighImpedance
        val level = if (input) pins[i].inputNormalized else driver.outputNormalized
        return PlcMonitor.encode(level, input)
    }

    init {
        electricalLoadList.addAll(pins)
        electricalComponentList.addAll(drivers)
        drivers.forEach { it.setHighImpedance(true) }
        slowProcessList.add(IProcess { scan() })
    }

    internal val sizes = IntArray(4) { -1 }
    private var ledError: String? = null

    private val clicks = mutableListOf<ScreenClick>()
    private val video = Array(4) {
        ScreenInput { if (runtime != null && clicks.size < 32) clicks.add(it) }
    }

    private fun scan() {
        pendingSource.getAndSet(null)?.let {
            saveProgram(it)
            needPublish()
        }
        val controllers = arrayOf(front.right(), front.inverse(), front.left(), front).map { controller(it) }
        val monitors = mutableMapOf<Int, ScreenSize>()
        controllers.forEachIndexed { i, endpoint ->
            val tile = endpoint?.panel
            if (runtime == null) video[i].connect(tile, null)
            tile?.area?.size?.let { monitors[i] = it }
            sizes[i] = if (tile != null) MONITOR_PORT else endpoint?.size() ?: -1
        }
        val engine = runtime ?: return
        val window = engine.tick {
            val frames = mutableMapOf<Int, IntArray>()
            for ((i, controller) in controllers.withIndex()) {
                video[i].connect(controller?.panel, engine.images[i])
                if (sizes[i] == MONITOR_PORT) continue
                val writes = engine.leds.filter { it.port == i }
                val valid = controller?.drive(engine.ledOwner, writes, sizes[i]) ?: writes.isEmpty()
                if (!valid) ledError = tr("LED %1$: Check connection, pixel number and RGB values.", 'A' + i)
                else if (writes.isNotEmpty()) ledError = null
                if (controller != null && sizes[i] > 0 && i in engine.ledInputs)
                    frames[i] = controller.snapshot(sizes[i])
            }
            if (radio == null && (engine.wirelessInputs.isNotEmpty() || engine.wirelessOutputs.isNotEmpty())) {
                radio = PlcRadio(sixNode!!.coordinate, Eln.config.getIntOrElse("wireless.transmitter.maxRangeBlocks", 32))
            }
            shadeSender.transmit(sixNode!!.coordinate, engine.shadeOutputs)
            val received = radio?.update(engine.wirelessOutputs, engine.wirelessInputs).orEmpty()
            val meters = engine.meterIds.associateWith { id ->
                val meter = PlcMeterData.resolve(id)
                engine.meterOutputs[id]?.let { meter?.setEnabledState(it) }
                meter?.readForPlc() ?: PlcMeterData(id)
            }
            PlcInputs(DoubleArray(CHANNELS) { pins[it].inputNormalized }, received, frames, meters, monitors, clicks.toList()).also { clicks.clear() }
        }
        log = (engine.log + listOfNotNull(ledError)).takeLast(LOG_LINES)
        for ((i, driver) in drivers.withIndex()) {
            val released = window[i].isNaN()
            if (driver.isHighImpedance != released) driver.setHighImpedance(released)
            if (!released) driver.setOutputNormalizedSafe(window[i])
        }
        if (engine.failed) {
            closeRadio()
            drivers.forEach { it.setHighImpedance(true) }
            runtime = null
            fault = true
            needPublish()
        }
    }

    private fun base(dir: LRDU) = when (dir) {
        front.right() -> 0
        front.inverse() -> 16
        front.left() -> 32
        else -> 48
    }

    override fun getConnectionMask(lrdu: LRDU) = NodeBase.maskElectricalAll or LED_DATA
    override fun getElectricalLoad(lrdu: LRDU, mask: Int): ElectricalLoad = pins[base(lrdu)]

    override fun newConnectionAt(connection: NodeConnection?, isA: Boolean) {
        if (connection == null) return
        connectBus(connection, isA) { pin, load ->
            val wire = ElectricalConnection(pin, load)
            Eln.simulator.addElectricalComponent(wire)
            connection.addConnection(wire)
        }
    }

    internal fun connectBus(link: NodeConnection, isA: Boolean, connect: (ElectricalLoad, ElectricalLoad) -> Unit) {
        // Internal SixNode links store element faces directly and reverse callback order.
        val internal = link.N1 === link.N2
        val dir: LRDU
        val bus: ElectricalSignalBusCableElement
        if (internal) {
            dir = if (isA) link.lrdu2 else link.lrdu1
            bus = sixNode!!.getElement(if (isA) link.dir1 else link.dir2) as? ElectricalSignalBusCableElement ?: return
        } else {
            dir = link.endpoint(isA).elementLrdu ?: return
            bus = link.otherEndpoint(isA).element as? ElectricalSignalBusCableElement ?: return
        }
        // The standard connection already carries black (or the single signal).
        for (color in 1..15) {
            connect(pins[base(dir) + color], bus.coloredElectricalLoads[color])
        }
    }

    override fun hasGui() = true
    override fun newContainer(side: Direction, player: EntityPlayer) = PlcContainer(this)

    private fun closeRadio() {
        shadeSender.clear()
        radio?.close()
        radio = null
    }

    override fun unload() {
        video.forEach { it.connect(null, null) }
        closeRadio()
        super.unload()
    }

    override fun destroy(entityPlayer: EntityPlayerMP?) {
        video.forEach { it.connect(null, null) }
        closeRadio()
        super.destroy(entityPlayer)
    }

    internal fun saveProgram(text: String) {
        revision = java.util.UUID.randomUUID().toString()
        try {
            install(text)
            draft = null
            syntaxLine = 0
        } catch (e: PlcError) {
            draft = text
            syntaxLine = e.line
        }
    }

    internal fun probeProgram() = mapOf(
        "revision" to revision, "source" to source, "draft" to draft, "syntaxLine" to syntaxLine,
        "pending" to (pendingSource.get() != null), "fault" to fault, "running" to (runtime != null),
        "log" to log, "frames" to runtime?.images?.mapKeys { ('A' + it.key).toString() }
    )

    internal fun probeEdit(expected: String, text: String, apply: Boolean): Map<String, Any> {
        if (expected != revision || pendingSource.get() != null) return mapOf("error" to "conflict")
        if (text.length > SOURCE_LIMIT || !text.all(::plcCharacter)) return mapOf("error" to "invalid_source")
        return try {
            if (apply) {
                install(text)
                revision = java.util.UUID.randomUUID().toString()
                draft = null
                syntaxLine = 0
                needPublish()
            } else if (text.isNotBlank()) PlcProgram(text)
            mapOf("revision" to revision, "applied" to apply)
        } catch (e: PlcError) {
            mapOf("error" to "syntax", "line" to e.line)
        }
    }

    private fun install(text: String) {
        val compiled = if (text.isBlank()) null else PlcRuntime(PlcProgram(text))
        drivers.forEach { it.setHighImpedance(true) }
        source = text
        ledError = null
        closeRadio()
        clicks.clear()
        runtime = compiled
        log = emptyList()
        fault = false
    }

    override fun networkUnserialize(stream: DataInputStream, player: EntityPlayerMP?) {
        val menu = player?.openContainer as? PlcContainer ?: return
        if (menu.plc !== this || !menu.canInteractWith(player) || stream.readByte().toInt() != 1) return
        val text = stream.readUTF()
        if (text.length <= SOURCE_LIMIT && text.all(::plcCharacter)) pendingSource.set(text)
    }

    override fun networkSerialize(stream: DataOutputStream) {
        super.networkSerialize(stream)
        stream.writeUTF(draft ?: source)
        stream.writeBoolean(fault)
        stream.writeInt(syntaxLine)
    }

    override fun writeToNBT(nbt: NBTTagCompound) {
        super.writeToNBT(nbt)
        nbt.setString("plcSource", source)
        val edit = pendingSource.get() ?: draft
        if (edit != null) nbt.setString("plcDraft", edit) else nbt.removeTag("plcDraft")
    }

    override fun readFromNBT(nbt: NBTTagCompound) {
        super.readFromNBT(nbt)
        val saved = nbt.getString("plcSource").take(SOURCE_LIMIT)
        install("")
        saveProgram(saved)
        if (nbt.hasKey("plcDraft")) saveProgram(nbt.getString("plcDraft").take(SOURCE_LIMIT))
    }
}
