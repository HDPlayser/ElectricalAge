package mods.eln.sixnode.plc

import mods.eln.sixnode.mqttmeter.PlcMeterData
import mods.eln.shade.ShadeOutput
import java.util.concurrent.*

internal class PlcInputs(val pins: DoubleArray, val radio: Map<String, Double> = emptyMap(),
                         val strips: Map<Int, IntArray> = emptyMap(),
                         val meters: Map<String, PlcMeterData> = emptyMap(),
                         val monitors: Map<Int, ScreenSize> = emptyMap(),
                         val clicks: List<ScreenClick> = emptyList())

/** One producer (server), at most one consumer per PLC. Replacement discards the entire old mailbox. */
internal class PlcRuntime(private val program: PlcProgram, private val executor: Executor = pool) {
    val ledOwner = Any()
    val meterIds = program.meterIds.toSet()
    var meterOutputs = emptyMap<String, Boolean>()
        private set
    var wirelessInputs = program.wirelessInputs.toSet()
        private set
    val ledInputs = program.ledInputs.toSet()
    var shadeOutputs = emptyMap<String, ShadeOutput>()
        private set
    var wirelessOutputs = emptyMap<String, Double>()
        private set
    private val pending = ArrayBlockingQueue<PlcInputs>(32)
    private class Result(val inputs: Set<String>, val outputs: DoubleArray, val log: List<String>, val leds: List<LedWrite>,
                         val shades: Map<String, ShadeOutput>, val radio: Map<String, Double>, val commands: Map<String, Boolean>,
                         val images: Map<Int, MonitorFrame>)
    var images = emptyMap<Int, MonitorFrame>()
        private set
    var leds = emptyList<LedWrite>()
        private set
    private val ready = ArrayBlockingQueue<Result>(32)
    var log = emptyList<String>()
        private set
    private var running = false
    @Volatile var failed = false
        private set
    private var window = DoubleArray(CHANNELS) { Double.NaN }

    fun tick(inputs: DoubleArray) = tick { PlcInputs(inputs.copyOf()) }

    // Apply the last completed window before sampling controller frames and radio values.
    fun tick(sample: () -> PlcInputs): DoubleArray {
        leds = emptyList()
        meterOutputs = emptyMap()
        if (!failed) {
            ready.poll()?.let {
                wirelessInputs = it.inputs
                window = it.outputs
                images = it.images
                log = it.log
                leds = it.leds
                shadeOutputs = it.shades
                wirelessOutputs = it.radio
                meterOutputs = it.commands
            }
            enqueue(sample())
        }
        if (failed) window = DoubleArray(CHANNELS) { Double.NaN }
        return window
    }

    @Synchronized
    private fun enqueue(inputs: PlcInputs) {
        if (!pending.offer(inputs)) failed = true
        else if (!running) {
            running = true
            try {
                executor.execute(::drain)
            } catch (_: RejectedExecutionException) {
                failed = true
            }
        }
    }

    private fun drain() {
        try {
            while (!failed) {
                val frame = synchronized(this) {
                    pending.poll() ?: run { running = false; return }
                }
                val outputs = program.scan(frame.pins, frame.radio, frame.strips, frame.meters, frame.monitors, frame.clicks)
                if (!ready.offer(Result(program.wirelessInputs.toSet(), outputs, program.logSnapshot, program.ledWrites,
                        program.shadeOutputs, program.wirelessOutputs, program.meterOutputs, program.monitorFrames))) failed = true
            }
        } catch (_: RuntimeException) {
            failed = true
        }
    }

    companion object {
        private val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        private val pool = ThreadPoolExecutor(workers, workers, 30, TimeUnit.SECONDS,
            ArrayBlockingQueue(1024), ThreadFactory { r -> Thread(r, "Eln PLC").apply { isDaemon = true } })
            .apply { allowCoreThreadTimeOut(true) }
    }
}
