package mods.eln.sixnode.plc

import com.google.gson.Gson
import mods.eln.Eln
import mods.eln.misc.Coordinate
import mods.eln.node.NodeManager
import mods.eln.node.six.SixNode
import mods.eln.server.console.NetworkProbe
import mods.eln.sim.ElectricalConnection
import java.io.File
import java.nio.file.Files

private fun Coordinate.address() = listOf(dimension, x, y, z)

internal fun PlcElement.inspectPlc(): Map<String, Any?> {
    val ports = listOf(front.right(), front.inverse(), front.left(), front).mapIndexed { port, dir ->
        val endpoint = controller(dir)
        val panel = endpoint?.panel
        val name = ('A' + port).toString()
        val channels = PlcMonitor.names.mapIndexed { color, code ->
            val index = port * 16 + color
            val pin = electricalLoadList[index]
            val peers = pin.connectedComponents.filterIsInstance<ElectricalConnection>().map {
                (if (it.aPin === pin) it.bPin else it.aPin)?.owner
            }
            val value = reading(index)
            mapOf("name" to "$name.$code", "index" to index, "connected" to peers.isNotEmpty(),
                "peers" to peers, "mode" to if (value < 0) "output" else "input",
                "level" to PlcMonitor.level(value), "voltageV" to pin.state.takeIf { it.isFinite() })
        }
        mapOf("name" to name, "direction" to side.applyLRDU(dir).name, "channels" to channels,
            "endpoint" to endpoint?.sixNode?.coordinate?.address(),
            "ledPixels" to sizes[port].takeIf { it >= 0 },
            "monitor" to panel?.let {
                mapOf("size" to it.area?.size, "conflict" to it.conflict,
                    "panels" to it.wall?.panels?.values?.map { tile -> tile.position.address() },
                    "displayedTile" to it.image)
            })
    }
    return probeProgram() + mapOf("side" to side.name, "front" to front.name, "ports" to ports)
}

/** A local, single-request mailbox. Paths and operations are fixed by the server. */
internal object PlcProbe {
    private class Request {
        var id = ""
        var action = ""
        var at = emptyList<Int>()
        var side = ""
        var revision = ""
        var source: String? = null
    }

    private fun execute(req: Request): Map<String, Any?> {
        val nodes = NodeManager.instance?.nodeList ?: return mapOf("error" to "world_unavailable")
        val units = nodes.asSequence().filterIsInstance<SixNode>()
            .flatMap { it.sideElementList.filterIsInstance<PlcElement>() }
        if (req.action == "list") return mapOf("units" to units.map {
            mapOf("at" to it.sixNode!!.coordinate.address(), "side" to it.side.name)
        }.toList())
        val plc = units.singleOrNull {
            it.sixNode!!.coordinate.address() == req.at && it.side.name == req.side
        } ?: return mapOf("error" to "plc_not_found")
        return when (req.action) {
            "read" -> plc.inspectPlc() + mapOf("at" to req.at, "tick" to plc.sixNode!!.coordinate.world().totalWorldTime)
            "check", "apply" -> plc.probeEdit(req.revision,
                req.source ?: return mapOf("error" to "missing_source"), req.action == "apply")
            else -> mapOf("error" to "unknown_action")
        }
    }

    fun poll(dir: File) {
        val file = File(dir, "plc-request.json")
        if (!file.isFile) return
        var id = ""
        try {
            val result = try {
                require(file.length() in 1..32768)
                val request = Gson().fromJson(file.readText(), Request::class.java)
                id = request.id
                execute(request)
            } catch (e: Exception) {
                Eln.logger.warn("Invalid PLC probe request", e)
                mapOf("error" to "invalid_request")
            }
            NetworkProbe.write(result + ("id" to id), "plc-response.json")
            Files.deleteIfExists(file.toPath())
        } catch (e: Exception) {
            Eln.logger.warn("PLC probe mailbox failed", e)
        }
    }
}
