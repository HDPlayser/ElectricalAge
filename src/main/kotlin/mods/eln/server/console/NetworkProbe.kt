package mods.eln.server.console

import com.google.gson.GsonBuilder
import mods.eln.Eln
import mods.eln.generic.GenericItemUsingDamageDescriptor
import mods.eln.i18n.I18N.tr
import mods.eln.mechanical.*
import mods.eln.node.*
import mods.eln.node.simple.SimpleNode
import mods.eln.node.six.SixNode
import mods.eln.node.six.SixNodeElement
import mods.eln.node.transparent.TransparentNode
import mods.eln.node.transparent.TransparentNodeElement
import mods.eln.sim.mna.component.*
import mods.eln.sim.mna.state.State
import mods.eln.sixnode.plc.PlcElement
import mods.eln.sixnode.plc.PlcProbe
import mods.eln.sixnode.plc.inspectPlc
import net.minecraft.command.ICommandSender
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.ChatComponentText
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

internal object NetworkProbe : IConsoleCommand {
    override val name = "probe"
    var meter: GenericItemUsingDamageDescriptor? = null
    private val dir = File("eln-probes")
    private val request = File(dir, "request.txt")
    private var ticks = 0

    fun useMeter(player: EntityPlayer, node: NodeBase): Boolean {
        if (meter?.checkSameItemStack(player.currentEquippedItem) != true) return false
        val message = if (player.canCommandSenderUseCommand(2, "eln") ||
            net.minecraft.server.MinecraftServer.getServer().isSinglePlayer) {
            capture(node)
        } else tr("Network diagnostics require operator permission.")
        player.addChatMessage(ChatComponentText(message))
        return true
    }

    override fun getManPage(ics: ICommandSender, args: List<String>) {
        ics.addChatMessage(ChatComponentText(tr("Usage: /eln probe <dimension> <x> <y> <z>")))
    }

    override fun runCommand(ics: ICommandSender, args: List<String>) {
        val node = find(args) ?: return getManPage(ics, args)
        ics.addChatMessage(ChatComponentText(capture(node)))
    }

    private fun find(args: List<String>): NodeBase? {
        if (args.size != 4) return null
        val (dim, x, y, z) = args.map { it.toIntOrNull() ?: return null }
        return NodeManager.instance?.nodeList?.firstOrNull {
            with(it.coordinate) { dimension == dim && this.x == x && this.y == y && this.z == z }
        }
    }

    // One fixed local mailbox. Never interpret the request as a path or a command.
    fun poll() {
        if (++ticks < 10) return
        ticks = 0
        PlcProbe.poll(dir)
        if (!request.isFile) return
        runCatching {
            val line = request.inputStream().use { stream ->
                val bytes = ByteArray(128)
                String(bytes, 0, stream.read(bytes).coerceAtLeast(0), Charsets.US_ASCII)
            }
            val node = find(line.trim().split(Regex("\\s+")))
            if (node == null) write(mapOf("error" to "node_not_found")) else capture(node)
            Files.deleteIfExists(request.toPath())
        }.onFailure { Eln.logger.warn("Network probe request failed", it) }
    }

    internal fun write(data: Any, file: String = "latest.json") {
        dir.mkdirs()
        val tmp = File.createTempFile("probe", ".tmp", dir)
        try {
            tmp.bufferedWriter().use { GsonBuilder().serializeNulls().create().toJson(data, it) }
            Files.move(tmp.toPath(), File(dir, file).toPath(), REPLACE_EXISTING, ATOMIC_MOVE)
        } finally {
            tmp.delete()
        }
    }

    private fun capture(node: NodeBase): String = try {
        val graph = NetworkSnapshot()
        graph.visit(node)
        write(graph.data(node))
        tr("Network saved to eln-probes/latest.json (%1$ electrical states, %2$ components, %3$ shafts).",
            graph.states.size, graph.components.size, graph.shafts.size)
    } catch (e: Exception) {
        Eln.logger.warn("Network probe failed", e)
        tr("Network export failed. Check the server log.")
    }
}

private fun NodeBase.position() = with(coordinate) { listOf(dimension, x, y, z) }
private fun NodeBase.devices(): List<Any> = when (this) {
    is SixNode -> sideElementList.filterNotNull()
    is TransparentNode -> listOfNotNull(element)
    else -> listOf(this)
}

private fun loads(device: Any): List<State> = when (device) {
    is SixNodeElement -> device.electricalLoadList
    is TransparentNodeElement -> device.electricalLoadList
    is SimpleNode -> device.electricalLoadList
    else -> emptyList()
}

private fun Double.safe(): Any = if (isFinite()) this else toString()

// Follow actual solver pins (including simplified lines), never the shared null ground.
// A device joins its ports for diagnostics. Each port retains its own state ID.
internal class NetworkSnapshot {
    val states = linkedMapOf<State, Int>()
    val components = linkedSetOf<Component>()
    val shafts = linkedSetOf<ShaftNetwork>()
    private val devices = linkedSetOf<Any>()
    private val locations = mutableMapOf<Any, NodeBase>()
    private val owners = mutableMapOf<State, Any>()

    fun visit(node: NodeBase) {
        NodeManager.instance?.nodeList?.forEach { n ->
            n.devices().forEach { d ->
                locations[d] = n
                loads(d).forEach { owners[it] = d }
            }
        }
        traverse(node.devices())
    }

    fun traverse(start: List<Any>) {
        val queue = java.util.ArrayDeque(start)
        while (queue.isNotEmpty()) {
            when (val item = queue.removeFirst()) {
                is State -> {
                    if (states.putIfAbsent(item, states.size) != null) continue
                    owners[item]?.let(queue::add)
                    queue.addAll(item.connectedComponents)
                }
                is Component -> if (components.add(item)) {
                    queue.addAll(item.connectedStates.orEmpty().filterNotNull())
                }
                is ShaftNetwork -> if (shafts.add(item)) {
                    queue.addAll(item.elements)
                    item.parts.forEach { queue.add(it.element) }
                }
                else -> if (devices.add(item)) {
                    queue.addAll(loads(item))
                    if (item is ShaftElement) item.shaftConnectivity.forEach {
                        item.getShaft(it)?.let(queue::add)
                    }
                }
            }
        }
    }

    fun data(root: NodeBase): Map<String, Any> {
        val ids = devices.withIndex().associate { it.value to it.index }
        return mapOf(
            "rootDimXYZ" to root.position(), "tick" to root.coordinate.world().totalWorldTime,
            "devices" to devices.map { d ->
                val temps = when (d) {
                    is TransparentNodeElement -> d.thermalLoadList
                    is SixNodeElement -> d.thermalLoadList
                    is SimpleNode -> d.thermalLoadList
                    else -> emptyList()
                }
                mapOf("id" to ids[d], "type" to d.javaClass.simpleName,
                    "dimXYZ" to locations[d]?.position(), "ports" to loads(d).map { states[it] },
                    "temperatureC" to temps.map { it.temperature.safe() },
                    "plc" to (d as? PlcElement)?.inspectPlc(),
                    "motor" to (d as? MotorElement)?.probeValues()?.mapValues { it.value.safe() })
            },
            "states" to states.map { (s, id) ->
                mapOf("id" to id, "type" to s.javaClass.simpleName, "owner" to s.owner, "value" to s.state.safe())
            },
            "components" to components.map { c ->
                if (c is Transformer) {
                    val primaryW = c.aPin.state * c.getCurrentAt(c.aPin)
                    val secondaryW = c.bPin.state * c.getCurrentAt(c.bPin)
                    return@map mapOf("type" to "Transformer", "owner" to c.owner,
                        "pins" to listOf(states[c.aPin], states[c.bPin]), "ratio" to c.ratio,
                        "voltageV" to c.aPin.state.safe(), "currentA" to c.getCurrentAt(c.aPin).safe(),
                        "secondaryVoltageV" to c.bPin.state.safe(), "secondaryCurrentA" to c.getCurrentAt(c.bPin).safe(),
                        "primaryPowerW" to primaryW.safe(), "secondaryPowerW" to secondaryW.safe(),
                        "balanceW" to (primaryW + secondaryW).safe())
                }
                val b = c as? Bipole
                mapOf("type" to c.javaClass.simpleName, "owner" to c.owner,
                    "pins" to c.connectedStates.orEmpty().map { states[it] },
                    "voltageV" to b?.voltage?.safe(), "currentA" to b?.current?.safe(),
                    "resistanceOhm" to (c as? Resistor)?.resistance?.safe())
            },
            "shafts" to shafts.map { s ->
                mapOf("radS" to s.rads.safe(), "energyJ" to s.energy.safe(), "mass" to s.mass.safe(),
                    "parts" to s.parts.map { mapOf("device" to ids[it.element], "side" to it.side.toString()) })
            }
        )
    }
}
