package mods.eln.sixnode.plc

import java.util.concurrent.*

/** One producer (server), at most one consumer per PLC. Replacement discards the entire old mailbox. */
internal class PlcRuntime(private val program: PlcProgram, private val executor: Executor = pool) {
    val ledOwner = Any()
    private val pending = ArrayBlockingQueue<DoubleArray>(32)
    private class Result(val outputs: DoubleArray, val log: List<String>, val leds: List<LedWrite>)
    var leds = emptyList<LedWrite>()
        private set
    private val ready = ArrayBlockingQueue<Result>(32)
    var log = emptyList<String>()
        private set
    private var running = false
    @Volatile var failed = false
        private set
    private var window = DoubleArray(CHANNELS) { Double.NaN }

    @Synchronized
    fun tick(inputs: DoubleArray): DoubleArray {
        leds = emptyList()
        if (!failed) {
            ready.poll()?.let { window = it.outputs; log = it.log; leds = it.leds }
            if (!pending.offer(inputs.copyOf())) failed = true
            else if (!running) {
                running = true
                try {
                    executor.execute(::drain)
                } catch (_: RejectedExecutionException) {
                    failed = true
                }
            }
        }
        if (failed) window = DoubleArray(CHANNELS) { Double.NaN }
        return window
    }

    private fun drain() {
        try {
            while (!failed) {
                val frame = synchronized(this) {
                    pending.poll() ?: run { running = false; return }
                }
                val outputs = program.scan(frame)
                if (!ready.offer(Result(outputs, program.logSnapshot, program.ledWrites))) failed = true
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
