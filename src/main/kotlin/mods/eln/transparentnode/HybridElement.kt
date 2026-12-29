package mods.eln.transparentnode

import mods.eln.Eln
import mods.eln.misc.*
import mods.eln.mqtt.MqttMeterRegistry
import mods.eln.node.NodeBase
import mods.eln.node.NodeManager
import mods.eln.node.NodePeriodicPublishProcess
import mods.eln.node.transparent.*
import mods.eln.sim.IProcess
import mods.eln.sim.mna.component.VoltageSource
import mods.eln.sim.mna.misc.IRootSystemPreStepProcess
import mods.eln.sim.mna.misc.MnaConst
import mods.eln.sim.mna.state.State
import mods.eln.sim.nbt.NbtElectricalLoad
import mods.eln.sim.nbt.NbtThermalLoad
import mods.eln.sixnode.currentcable.CurrentCableElement
import mods.eln.sixnode.electricalcable.ElectricalCableElement
import mods.eln.sixnode.electricalcable.UtilityCableElement
import mods.eln.sixnode.mqttmeter.PlcMeterData
import mods.eln.transparentnode.battery.BatteryElement
import mods.eln.transparentnode.solarpanel.SolarPanelDescriptor
import mods.eln.transparentnode.solarpanel.SolarPanelElement
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.nbt.NBTTagCompound
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

internal enum class HybridPort { INPUT, BOTTOM, HEAT }

internal fun hybridPort(master: Boolean, front: Direction, side: Direction, lrdu: LRDU): HybridPort? {
    if (side.applyLRDU(lrdu) != front.inverse) return null
    return when {
        side == Direction.YN -> HybridPort.BOTTOM
        side == Direction.YP -> if (master) HybridPort.HEAT else HybridPort.INPUT
        master && side == front.left() -> HybridPort.INPUT
        else -> null
    }
}

internal class HybridTerminal(name: String) {
    val load = NbtElectricalLoad(name).apply { serialResistance = 0.001 }
    val source = VoltageSource(name + "Source")
    var open = 0.0
    var r = 1.0
    var available = false
    val maxPower get() = if (available) open * open / (4 * r) else 0.0

    fun measure(output: Boolean = false, battery: Boolean = false) {
        val th = load.subSystem?.getTh(load, source)
        available = th != null && th.voltage.isFinite() && (th.voltage > 0 || (battery && th.voltage == 0.0)) &&
            th.resistance > 0 && th.resistance < MnaConst.highImpedance * 0.1
        val usable = available || (output && th != null && th.voltage.isFinite() &&
            th.resistance.isFinite() && th.resistance > 0)
        open = if (usable) th!!.voltage.coerceAtLeast(0.0) else 0.0
        r = if (usable) th!!.resistance else Double.POSITIVE_INFINITY
        source.setVoltage(open)
    }

    fun trackedPower(knee: Double, peak: Double): Double =
        if (available && knee > 0) (knee * (open - knee) / r).coerceIn(0.0, peak) else 0.0

    fun drive(watts: Double, low: Boolean = false) {
        if (r.isFinite()) source.setVoltage(hybridVoltage(open, r, watts, low))
    }
}

// Follow actual cable pins. Only cross a device from its positive to its negative terminal.
private fun participants(start: NodeBase, pin: State, solar: Boolean): Map<TransparentNodeElement, Int> {
    val found = linkedMapOf<TransparentNodeElement, Int>()
    val pending = ArrayDeque<Triple<NodeBase, State, Int>>()
    val seen = hashSetOf<State>()
    pending.add(Triple(start, pin, 0))
    while (pending.isNotEmpty()) {
        val (node, load, depth) = pending.removeFirst()
        if (!seen.add(load)) continue
        for (link in node.nodeConnectionList) for (wire in link.EC) {
            val forward = wire.aPin === load
            if (!forward && wire.bPin !== load) continue
            val next = (if (forward) wire.bPin else wire.aPin) ?: continue
            // Extra conductors can be registered by either end of the cable.
            val endpoint = link.otherEndpoint(if (link.N1 === link.N2) forward else node === link.N1)
            when (val device = endpoint.element) {
                is ElectricalCableElement, is UtilityCableElement, is CurrentCableElement ->
                    pending.add(Triple(endpoint.node, next, depth))
                is SolarPanelElement -> if (solar && next === device.positiveTerminal && device !in found) {
                    found[device] = depth
                    pending.add(Triple(device.negativeTerminalNode, device.negativeTerminal, depth + 1))
                }
                is BatteryElement -> if (!solar && next === device.positiveLoad && device !in found) {
                    found[device] = depth
                    pending.add(Triple(endpoint.node, device.negativeLoad, depth + 1))
                }
            }
        }
    }
    return found
}

// Cache the wiring, but sample illumination on every MPPT step.
internal class SolarString(start: NodeBase, pin: State) {
    private val stages = participants(start, pin, true).entries.groupBy(
        { it.value }, { it.key as SolarPanelElement }
    ).values
    val peak = stages.sumOf { stage ->
        stage.sumOf { (it.transparentNodeDescriptor as SolarPanelDescriptor).stcPower }
    }

    fun trackingVoltage(): Double = stages.sumOf { stage ->
        // Parallel panels share one voltage. Each additional series stage adds its voltage.
        stage.sumOf { it.trackingVoltage } / stage.size
    }
}

class HybridElement(parent: TransparentNode, desc: TransparentNodeDescriptor) :
    TransparentNodeElement(parent, desc), IRootSystemPreStepProcess {
    companion object {
        private val validId = Regex("[A-Za-z0-9_-]{4,24}")
    }

    private val master = (desc as HybridDescriptor).master
    private var id = "PV-" + UUID.randomUUID().toString().take(12)
    private val input = HybridTerminal("input")
    private val bottom = HybridTerminal("bottom")
    private val heat = NbtThermalLoad("heat")
    private var loss = 0.0
    private var target = 50.0
    private var cutoff = 5.0
    private var exportEnabled = false
    private var reading = PlcMeterData(if (master) id else "")
    private var panels: SolarString? = null
    private val tracker = StringTracker()
    private var cells = emptyList<BatteryElement>()
    private var chargeCurrent = 0.0
    private var capacity = 0.0
    private var stored = 0.0
    private var peak = 0.0
    private var solar = 0.0
    private var lowBranch = false
    private var charge = 0.0
    private var discharge = 0.0
    override val inventory = TransparentNodeElementInventory(0, 1, this)

    init {
        for (port in listOf(input, bottom)) {
            electricalLoadList.add(port.load)
            electricalComponentList.add(port.source)
        }
        if (master) {
            heat.set(0.005, 1.0, 500.0)
            thermalLoadList.add(heat)
            thermalFastProcessList.add(IProcess { heat.movePowerTo(loss) })
        }
        slowProcessList.add(NodePeriodicPublishProcess(parent, 0.5, 0.1))
        if (!master) slowProcessList.add(IProcess { scan() })
    }

    private fun scan() {
        val string = SolarString(node!!, input.load)
        panels = string
        val batteries = participants(node!!, bottom.load, false)
        cells = batteries.keys.filterIsInstance<BatteryElement>()
        chargeCurrent = batteries.entries.groupBy { it.value }.values.minOfOrNull { stage ->
            stage.sumOf { (it.key as BatteryElement).descriptor.electricalStdI }
        } ?: 0.0
        peak = string.peak
    }

    override fun initialize() {
        input.source.connectTo(input.load, null)
        bottom.source.connectTo(bottom.load, null)
        connect()
    }

    override fun connectJob() {
        if (node?.isDestructing == true) return
        super.connectJob()
        if (master) {
            id = MqttMeterRegistry.connectInverter(coordinate(), id) { reading }
            reading = reading.copy(meterId = id)
        }
        Eln.simulator.mna.addProcess(this)
    }

    override fun onBreakElement() {
        if (master) MqttMeterRegistry.release(coordinate())
        super.onBreakElement()
    }

    override fun disconnectJob() {
        if (master) MqttMeterRegistry.disconnectInverter(coordinate(), id)
        Eln.simulator.mna.removeProcess(this)
        super.disconnectJob()
    }

    override fun getElectricalLoad(side: Direction, lrdu: LRDU) = when (hybridPort(master, front, side, lrdu)) {
        HybridPort.INPUT -> input.load
        HybridPort.BOTTOM -> bottom.load
        else -> null
    }

    override fun getThermalLoad(side: Direction, lrdu: LRDU) =
        if (hybridPort(master, front, side, lrdu) == HybridPort.HEAT) heat else null

    override fun getConnectionMask(side: Direction, lrdu: LRDU) = when {
        getElectricalLoad(side, lrdu) != null -> NodeBase.maskElectricalPower
        getThermalLoad(side, lrdu) != null -> NodeBase.maskThermal
        else -> 0
    }

    private fun neighbor(direction: Direction): HybridElement? {
        val at = coordinate().moved(direction)
        val other = (NodeManager.instance?.getNodeFromCoordonate(at) as? TransparentNode)?.element as? HybridElement
        return other?.takeIf { it.front == front && it.input.load.subSystem != null }
    }

    private fun prepare(minSoc: Double) {
        input.measure()
        bottom.measure(battery = true)
        // The panel model is piecewise linear. Track its light-dependent knee on each series stage.
        val knee = tracker.voltage(panels?.trackingVoltage() ?: 0.0, input.open, input.load.state)
        lowBranch = knee < input.open / 2
        solar = input.trackedPower(knee, peak)
        capacity = cells.sumOf { it.descriptor.electricalStdEnergy * it.batteryProcess.life }
        stored = cells.sumOf { it.descriptor.electricalStdEnergy * it.batteryProcess.life * it.batteryProcess.charge.coerceIn(0.0, 1.0) }
        val rated = cells.sumOf { it.descriptor.electricalStdP }
        discharge = if (bottom.available && cells.all { it.batteryProcess.charge * 100 > minSoc }) {
            val current = minOf(1.15 * chargeCurrent, bottom.open / (2 * bottom.r))
            minOf(rated, current * (bottom.open - current * bottom.r))
        } else 0.0
        charge = if (bottom.available && cells.all { it.batteryProcess.isRechargeable && it.batteryProcess.charge < 1 }) {
            // At low SOC limit the charging current, including a completely empty string.
            minOf(rated, chargeCurrent * (bottom.open + chargeCurrent * bottom.r))
        } else 0.0
    }

    override fun rootSystemPreStepProcess() {
        if (!master) {
            var left = neighbor(front.left())
            while (left != null && !left.master) left = left.neighbor(front.left())
            if (left == null) {
                input.measure()
                bottom.measure()
                reading = PlcMeterData("")
                capacity = 0.0
                stored = 0.0
            }
            return
        }
        val modules = generateSequence(neighbor(front.right())) { it.neighbor(front.right()) }
            .takeWhile { !it.master }.toList()
        input.measure()
        bottom.measure(output = true)
        modules.forEach { it.prepare(cutoff) }
        val demand = (target - bottom.open).coerceAtLeast(0.0) * target / bottom.r
        val sun = modules.sumOf { it.solar }
        val out = modules.sumOf { it.discharge }
        val into = modules.sumOf { it.charge }
        // Keep the grid port within 5% of its unloaded voltage, even on a weak grid.
        val exportLimit = if (exportEnabled && input.available) 1.05 * input.open * 0.05 * input.open / input.r else 0.0
        val flow = dispatchHybrid(demand, sun, out, into, input.maxPower, temperature(), exportLimit)
        loss = flow.heat.coerceAtLeast(0.0)
        input.drive(flow.grid)
        bottom.drive(-flow.output)
        capacity = modules.sumOf { it.capacity }
        stored = modules.sumOf { it.stored }
        peak = modules.sumOf { it.peak }
        for (module in modules) {
            val watts = if (sun > 0) flow.pv * module.solar / sun else 0.0
            module.input.drive(watts, module.lowBranch)
            val batteryWatts = when {
                flow.battery > 0 -> flow.battery * module.discharge / out
                flow.battery < 0 -> flow.battery * module.charge / into
                else -> 0.0
            }
            module.bottom.drive(batteryWatts)
            module.reading = PlcMeterData(id, true, pvWatts = watts, batterySoc = module.soc(), batteryWatts = batteryWatts)
        }
        reading = PlcMeterData(id, true, target > 0, power = flow.output, gridWatts = flow.grid,
            pvWatts = flow.pv, batterySoc = soc(), emergency = !input.available,
            batteryWatts = flow.battery, exportEnabled = exportEnabled)
    }

    private fun soc() = if (capacity > 0) 100 * stored / capacity else 0.0
    private fun temperature() = heat.temperatureCelsius + getAmbientTemperatureCelsius()
    override fun hasGui() = true
    override fun newContainer(side: Direction, player: EntityPlayer) = BasicContainer(player, inventory, emptyArray())
    override fun multiMeterString(side: Direction) = Utils.plotPower("", if (master) reading.power else reading.pvWatts)
    override fun thermoMeterString(side: Direction) = if (master) Utils.plotCelsius("", temperature()) else ""

    override fun writeToNBT(nbt: NBTTagCompound) {
        super.writeToNBT(nbt)
        nbt.setString("hybridId", id)
        nbt.setDouble("target", target)
        nbt.setDouble("cutoff", cutoff)
        nbt.setBoolean("exportEnabled", exportEnabled)
    }

    override fun readFromNBT(nbt: NBTTagCompound) {
        super.readFromNBT(nbt)
        if (nbt.hasKey("hybridId")) id = nbt.getString("hybridId")
        if (nbt.hasKey("target")) target = nbt.getDouble("target").coerceIn(0.0, 3200.0)
        exportEnabled = nbt.getBoolean("exportEnabled")
        if (nbt.hasKey("cutoff")) cutoff = nbt.getDouble("cutoff").coerceIn(0.0, 100.0)
    }

    override fun networkUnserialize(stream: DataInputStream): Byte {
        val field = super.networkUnserialize(stream)
        if (master && field.toInt() == 3) {
            val newId = stream.readUTF().trim()
            if (validId.matches(newId) && MqttMeterRegistry.rename(coordinate(), id, newId)) {
                id = newId
                reading = reading.copy(meterId = id)
            }
            needPublish()
            return unserializeNulldId
        }
        if (master && field.toInt() == 2) {
            exportEnabled = !exportEnabled
            needPublish()
            return unserializeNulldId
        }
        if (!master || field.toInt() !in 0..1) return field
        val value = stream.readDouble()
        if (field.toInt() == 0 && value in 0.0..3200.0) target = value
        if (field.toInt() == 1 && value in 0.0..100.0) cutoff = value
        needPublish()
        return unserializeNulldId
    }

    override fun networkSerialize(stream: DataOutputStream) {
        super.networkSerialize(stream)
        stream.writeUTF(if (master) id else reading.meterId)
        stream.writeBoolean(reading.emergency)
        stream.writeBoolean(exportEnabled)
        stream.writeDouble(reading.batteryWatts)
        for (v in doubleArrayOf(target, cutoff, peak / 1000, capacity / 3600000, reading.pvWatts,
            reading.batterySoc, reading.gridWatts, reading.power, if (master) temperature() else 0.0)) stream.writeDouble(v)
    }
}
