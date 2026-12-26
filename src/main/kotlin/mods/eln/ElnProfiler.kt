package mods.eln

import java.io.File
import java.io.IOException
import java.util.logging.Logger

// Each window belongs to one game thread. Timings are inclusive wall time in nanoseconds.
object ElnProfiler {
    private class DrawStats(val family: String, val id: Int, val name: String, val renderer: String) {
        var calls = 0L
        var total = 0L
        var peak = 0L
    }

    @JvmField val client = Window("client", listOf("render", "refresh", "transparent", "shaftDraw"), listOf("chunkUpdates"))
    @JvmField val server = Window("server", listOf("tick", "simulation", "electrical", "generatorTh", "motorTh", "dcTh"),
        listOf("solve", "shaftWrites", "shaftPublishTargets", "packets", "lightChanges", "lightRemovals"))

    class Window(
        side: String, timers: List<String>, counters: List<String>,
        directory: File = File("logs")
    ) {
        private val advancedMarker = File(directory, "eln-profile-advanced.on")
        private val details = File(directory, "eln-profile-$side-advanced.csv")
        var advanced = false
            private set
        private val metrics = linkedMapOf<String, Metric>()
        private class Metric(var count: Long = 0, var sum: Long = 0, var peak: Long = 0)
        private var cpuStart = -1L
        private var gcStart = -1L
        private fun cpu() = runCatching { java.lang.management.ManagementFactory.getThreadMXBean().currentThreadCpuTime }.getOrDefault(-1L)
        private fun gc() = runCatching {
            java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().map { it.collectionTime }
                .filter { it >= 0 }.takeIf { it.isNotEmpty() }?.sum() ?: -1L
        }.getOrDefault(-1L)

        fun sample(key: String, value: Long) {
            if (!advanced) return
            val stat = metrics.getOrPut(key) { Metric() }
            stat.count++
            stat.sum += value
            stat.peak = maxOf(stat.peak, value)
        }

        private val marker = File(directory, "eln-profile.on")
        private val blockOutput = File(directory, "eln-profile-blocks.csv")
        // Descriptors and shade blocks are shared singletons. Never retain tile entities.
        private val draws = java.util.IdentityHashMap<Any, DrawStats>()
        private val output = File(directory, "eln-profile-$side.csv")
        private val header = (listOf("epochMs", "elapsedNs", "samples", "p50Ns", "p95Ns", "maxNs") +
            timers.flatMap { listOf(it + "Calls", it + "Ns") } + counters).joinToString(",")
        private val data = LongArray(timers.size * 2 + counters.size)
        private val offset = timers.size * 2
        private val intervals = ArrayList<Long>()
        private var windowStart = 0L
        private var previous = 0L
        private var started = 0L
        private var checked = false
        private var warned = false
        var active = false
            private set

        fun begin(now: Long) {
            if (active) intervals.add(now - previous)
            if (!checked || now - windowStart >= 1_000_000_000L) {
                try {
                    if (active && intervals.isNotEmpty()) flush(now)
                    advanced = advancedMarker.isFile
                    active = advanced || marker.isFile
                    if (advanced) {
                        cpuStart = cpu()
                        gcStart = gc()
                    }
                    warned = false
                } catch (e: IOException) {
                    advanced = false
                    active = false
                    if (!warned) Logger.getLogger("ELN").warning(e.toString())
                    warned = true
                }
                checked = true
                metrics.clear()
                draws.clear()
                intervals.clear()
                data.fill(0)
                windowStart = now
            }
            previous = now
            started = now
        }

        fun end() {
            if (active) addTime(0, System.nanoTime() - started)
        }

        fun addTime(index: Int, elapsed: Long) {
            if (!active) return
            data[index * 2]++
            data[index * 2 + 1] += elapsed
        }

        fun count(index: Int, amount: Int = 1) {
            if (active) data[offset + index] += amount.toLong()
        }

        inline fun <T> timed(index: Int, action: () -> T): T {
            if (!active) return action()
            val start = System.nanoTime()
            try {
                return action()
            } finally {
                addTime(index, System.nanoTime() - start)
            }
        }

        fun recordDraw(type: Any, family: String, id: Int, name: String, renderer: Any, ns: Long) {
            if (!active) return
            val stats = draws.getOrPut(type) { DrawStats(family, id, name, renderer.javaClass.name) }
            stats.calls++
            stats.total += ns
            stats.peak = maxOf(stats.peak, ns)
        }

        private fun flushDraws(epoch: Long, elapsed: Long, frames: Int) {
            if (draws.isEmpty()) return
            val rows = StringBuilder()
            if (blockOutput.length() == 0L) {
                rows.append("epochMs,elapsedNs,frames,family,id,name,renderer,calls,totalNs,maxCallNs\n")
            }
            for (s in draws.values.sortedByDescending { it.total }) {
                val name = s.name.replace("\"", "\"\"").replace('\n', ' ').replace('\r', ' ')
                rows.append("$epoch,$elapsed,$frames,${s.family},${s.id},\"$name\",${s.renderer},${s.calls},${s.total},${s.peak}\n")
            }
            blockOutput.appendText(rows.toString())
        }

        private fun flush(now: Long) {
            intervals.sort()
            val n = intervals.size
            val epoch = System.currentTimeMillis()
            val row = listOf(epoch, now - windowStart, n.toLong(),
                intervals[(n - 1) / 2], intervals[(95 * n - 1) / 100], intervals.last())
            output.appendText((if (output.length() == 0L) header + "\n" else "") +
                row.joinToString(",") + "," + data.joinToString(",") + "\n")
            flushDraws(epoch, now - windowStart, n)
            if (advanced) {
                val thread = cpu()
                val collected = gc()
                if (cpuStart >= 0 && thread >= cpuStart) sample("threadCpuNs", thread - cpuStart)
                if (gcStart >= 0 && collected >= gcStart) sample("jvmGcMs", collected - gcStart)
                val runtime = Runtime.getRuntime()
                sample("heapBytes", runtime.totalMemory() - runtime.freeMemory())
                sample("p99Ns", intervals[(99 * n - 1) / 100])
                sample("over33ms", intervals.count { it > 33_333_333 }.toLong())
                sample("over50ms", intervals.count { it > 50_000_000 }.toLong())
                details.appendText(buildString {
                    if (details.length() == 0L) append("epochMs,elapsedNs,samples,metric,count,sum,max\n")
                    for ((key, stat) in metrics) {
                        append("$epoch,${now - windowStart},$n,$key,${stat.count},${stat.sum},${stat.peak}\n")
                    }
                })
            }
        }
    }
}
