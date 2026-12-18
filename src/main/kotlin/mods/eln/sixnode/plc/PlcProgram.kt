package mods.eln.sixnode.plc

import mods.eln.api.v1.electrical.ElectricalIntegration.SignalBusChannel
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.ceil

internal const val SOURCE_LIMIT = 4096
internal const val CHANNELS = 64
internal class PlcError(val line: Int) : IllegalArgumentException()

private typealias Expr = PlcState.() -> Double
private typealias Action = PlcState.() -> Unit
private fun Boolean.number() = if (this) 1.0 else 0.0

/** Owned exclusively by the serial worker for one installed program. NaN means high impedance. */
private class PlcState {
    val leds = mutableListOf<LedWrite>()
    private class Timer(val id: Double, var due: Long, val period: Long, val callback: Action)
    private val deadlines = PriorityQueue(compareBy<Timer> { it.due }.thenBy { it.id })
    private val nowMs get() = tick * 50L
    private val scheduled = linkedMapOf<Double, Timer>()
    private var nextId = 1.0
    var locals = emptyMap<String, Double>()
    var budget = 0

    fun schedule(delay: Double, repeat: Boolean, callback: Action): Double {
        if (scheduled.size >= 128 || delay > Int.MAX_VALUE) throw ArithmeticException()
        val ms = ceil(delay).toLong().coerceAtLeast(1)
        val id = nextId++
        val captured = locals
        val timer = Timer(id, nowMs + ms, if (repeat) ms else 0L) {
            locals = captured
            callback()
            locals = emptyMap()
        }
        scheduled[id] = timer
        deadlines.add(timer)
        return id
    }

    fun cancel(id: Double) {
        scheduled.remove(id)?.let { deadlines.remove(it) }
    }

    fun fireTimers() {
        // Keep interval phase across scans. New timers start at the scan boundary,
        // so nested timeouts cannot recursively run within the same scan.
        while (true) {
            val timer = deadlines.peek() ?: return
            if (timer.due > nowMs) return
            deadlines.remove()
            if (timer.period == 0L) {
                scheduled.remove(timer.id)
            } else {
                timer.due += timer.period
                deadlines.add(timer)
            }
            timer.callback(this)
        }
    }

    var tick = 0L
    var inputs = DoubleArray(CHANNELS)
    val outputs = DoubleArray(CHANNELS) { Double.NaN }
    val variables = mutableMapOf<String, Double>()
    val reads = linkedSetOf<Int>()
    val logLines = ArrayDeque<String>()
    var value = 0.0
    var previous = 0.0
}

internal class PlcProgram(source: String) {
    private val state = PlcState()
    val ledWrites get() = state.leds.toList()
    private val functions = mutableMapOf<String, Action>()
    private val constants = mutableSetOf<String>()
    private val references = mutableMapOf<String, Int>()
    private var parameters = emptySet<String>()
    private val handlers = mutableListOf<Action>()
    private val startup = mutableListOf<Action>()
    private val timers = mutableListOf<Action>()
    private val onRead = Array(CHANNELS) { mutableListOf<Action>() }
    internal var logSnapshot = emptyList<String>()
        private set
    private val tokens = Regex("""//[^\n]*|"(?:[^"\\\n]|\\.)*+"|'(?:[^'\\\n]|\\.)*+'|\w+|=>|==|!=|>=|<=|&&|\|\||\S""")
        .findAll(source.also { if (it.length > SOURCE_LIMIT) throw PlcError(1) })
        .filterNot { it.value.startsWith("//") }.toList()
    private var pos = 0
    private fun peek() = tokens.getOrNull(pos)?.value
    private fun fail(): Nothing = throw PlcError(1 + sourceText.take(tokens.getOrNull(pos)?.range?.first ?: sourceText.length).count { it == '\n' })
    private val sourceText = source
    private fun next() = peek()?.also { pos++ } ?: fail()
    private fun take(s: String) = (peek() == s).also { if (it) pos++ }
    private fun expect(s: String) { if (!take(s)) fail() }
    private fun port(): Int {
        val p = next()
        if (p.length != 1 || p[0] !in 'A'..'D') fail()
        val color = if (take(".")) {
            val name = next()
            // BrushDescriptor uses dye damage, the reverse of the public wool color IDs.
            15 - (SignalBusChannel.values().firstOrNull { it.name.equals(name, true) }?.id ?: fail())
        } else 0
        return (p[0] - 'A') * 16 + color
    }

    private fun callback(depth: Int, declaration: Boolean = false): Action {
        val classic = declaration || take("function")
        val args = mutableListOf<String>()
        if (take("(")) {
            if (!take(")")) {
                do { args.add(next()) } while (take(","))
                expect(")")
            }
        } else {
            if (classic) fail()
            val name = next()
            if (peek() != "=>") {
                references[name] = pos - 1
                return { functions.getValue(name).invoke(this) }
            }
            args.add(name)
        }
        if (args.size > 2 || args.distinct().size != args.size ||
            args.any { !it.matches(Regex("[a-zA-Z_][a-zA-Z_0-9]*")) }) fail()
        if (!classic) expect("=>")
        val outer = parameters
        parameters = outer + args
        val body = if (classic || peek() == "{") block(depth + 1)
            else block(depth + 1, single = true, concise = true)
        parameters = outer
        return {
            val saved = locals
            locals = saved + args.zip(listOf(value, previous))
            body()
            locals = saved
        }
    }

    private fun scheduleExpression(name: String, depth: Int): Expr {
        expect("(")
        val body = callback(depth)
        expect(",")
        val delay = expression()
        expect(")")
        return { schedule(delay(), name.equals("setInterval", true), body) }
    }

    init {
        while (peek() != null) {
            when (val event = next()) {
                "function" -> {
                    val name = next()
                    if (name in functions || !name.matches(Regex("[a-zA-Z_][a-zA-Z_0-9]*"))) fail()
                    functions[name] = callback(0, declaration = true)
                }
                "start", "tick" -> {
                    val body = block(0)
                    handlers.add { if (event == "tick" || tick == 1L) body() }
                }
                "after", "every" -> {
                    expect("(")
                    val delay = next().toLongOrNull()?.takeIf { it > 0 } ?: fail()
                    expect(")")
                    val body = block(0)
                    handlers.add { if (if (event == "after") tick == delay else tick % delay == 0L) body() }
                }
                "onChange", "onRead", "AttachEventHandler", "AttachReadHandler" -> {
                    expect("(")
                    val channel = port()
                    val body = if (event.startsWith("Attach")) {
                        expect(",")
                        val action = callback(0)
                        expect(")")
                        take(";")
                        action
                    } else {
                        expect(")")
                        block(0)
                    }
                    if (event == "onRead" || event == "AttachReadHandler") onRead[channel].add(body)
                    else {
                        var last = 0.0
                        handlers.add {
                            val current = inputs[channel]
                            if (tick == 1L || abs(current - last) >= 1e-6) {
                                previous = last
                                value = current
                                last = current
                                body()
                                previous = 0.0
                                value = 0.0
                            }
                        }
                    }
                }
                else -> {
                    pos--
                    val statement = block(0, single = true)
                    startup.add(statement)
                }
            }
        }
        for ((name, index) in references) if (name !in functions) {
            pos = index
            fail()
        }
    }

    fun scan(snapshot: DoubleArray): DoubleArray = with(state) {
        leds.clear()
        inputs = snapshot
        tick++
        budget = 8192
        reads.clear()
        if (tick == 1L) startup.forEach { it() }
        fireTimers()
        timers.forEach { it() }
        handlers.forEach { it() }
        // Each read dispatches once per channel/scan, including cyclic read dependencies.
        val dispatched = mutableSetOf<Int>()
        while (true) {
            val channel = reads.firstOrNull { it !in dispatched } ?: break
            dispatched.add(channel)
            value = inputs[channel]
            onRead[channel].forEach { it() }
        }
        value = 0.0
        if (logLines.isNotEmpty()) {
            logSnapshot = (logSnapshot + logLines).takeLast(LOG_LINES)
            logLines.clear()
        }
        outputs.copyOf()
    }

    private fun logAction(): Action {
        expect("(")
        val parts = mutableListOf<PlcState.() -> String>()
        do {
            val token = peek() ?: fail()
            if (token.startsWith('"') || token.startsWith('\'')) {
                if (token.length < 2) fail()
                next()
                val literal = token.substring(1, token.lastIndex)
                    .replace(Regex("""\\(["'\\])""")) { it.groupValues[1] }
                parts.add { literal }
            } else {
                val number = expression()
                parts.add { number().toString() }
            }
            if (take(",")) parts.add { " " } else if (!take("+")) break
        } while (true)
        expect(")")
        return {
            val line = StringBuilder()
            for (part in parts) {
                val piece = part()
                if (line.length < LOG_LENGTH) line.append(piece.take(LOG_LENGTH - line.length))
            }
            if (logLines.size == LOG_LINES) logLines.removeFirst()
            logLines.addLast(line.toString())
        }
    }

    private fun block(depth: Int, single: Boolean = false, concise: Boolean = false): Action {
        if (depth > 16) fail()
        if (!single) expect("{")
        val statements = mutableListOf<Action>()
        while (if (single) statements.isEmpty() else !take("}")) {
            when (val name = next()) {
                "log" -> statements.add(logAction())
                "after" -> {
                    expect("(")
                    val delay = next().toIntOrNull()?.takeIf { it > 0 } ?: fail()
                    expect(")")
                    val body = block(depth + 1)
                    var due = 0L
                    statements.add { due = tick + delay }
                    timers.add { if (tick == due) body() }
                    continue
                }
                "if" -> {
                    expect("(")
                    val condition = expression()
                    expect(")")
                    val yes = block(depth + 1)
                    val no: Action = if (take("else")) block(depth + 1) else ({})
                    statements.add { if (condition() != 0.0) yes() else no() }
                    continue
                }
                "setInterval", "setTimeout", "setinterval", "settimeout" -> {
                    val schedule = scheduleExpression(name, depth)
                    statements.add { schedule() }
                }
                "clearInterval", "clearTimeout", "clearinterval", "cleartimeout" -> {
                    expect("(")
                    val id = expression()
                    expect(")")
                    statements.add { cancel(id()) }
                }
                "setLedPixelOf", "setLedOf", "clearLedOf" -> {
                    expect("(")
                    val target = next()
                    if (target.length != 1 || target[0] !in 'A'..'D') fail()
                    val index = if (name == "setLedPixelOf") { expect(","); expression() } else null
                    val rgb = if (name == "clearLedOf") emptyList() else List(3) { expect(","); expression() }
                    expect(")")
                    statements.add {
                        val pixel = index?.invoke(this)
                        var color = 0
                        for (component in rgb) {
                            val v = component()
                            color = if (color < 0 || v !in 0.0..255.0 || v % 1 != 0.0) -1
                                else (color shl 8) or v.toInt()
                        }
                        leds.add(LedWrite(target[0] - 'A', pixel, color))
                    }
                }
                "analog", "digital", "release", "read" -> {
                    expect("(")
                    val channel = port()
                    when (name) {
                        "release" -> statements.add { outputs[channel] = Double.NaN }
                        "read" -> statements.add { reads.add(channel) }
                        else -> {
                            expect(",")
                            val expr = expression()
                            statements.add {
                                val x = expr()
                                outputs[channel] = if (name == "analog") x.coerceIn(0.0, 1.0) else (x >= 0.5).number()
                            }
                        }
                    }
                    expect(")")
                }
                else -> {
                    val declaration = name in listOf("let", "var", "const")
                    val variable = if (declaration) next() else name
                    if (!variable.matches(Regex("[a-zA-Z_][a-zA-Z_0-9]*")) ||
                        variable in listOf("true","false","value","previous","ticks","read","let","if","digital","analog","release")) fail()
                    if (variable in constants || variable in parameters) fail()
                    if (name == "const") {
                        if (variable in state.variables || peek() != "=") fail()
                        constants.add(variable)
                    }
                    if (declaration) state.variables[variable] = 0.0
                    if (variable !in state.variables) fail()
                    val expr: Expr = if (declaration && peek() == ";") ({ 0.0 }) else {
                        expect("=")
                        if (peek() in listOf("setInterval", "setTimeout", "setinterval", "settimeout"))
                            scheduleExpression(next(), depth)
                        else expression()
                    }
                    statements.add { variables[variable] = expr() }
                }
            }
            if (!concise) expect(";")
        }
        return {
            budget -= statements.size
            if (budget < 0) throw ArithmeticException()
            statements.forEach { it() }
        }
    }

    private fun expression(min: Int = 1, depth: Int = 0, begin: Int = pos): Expr {
        if (depth > 32 || pos - begin > 128) fail()
        val token = next()
        var left: Expr = when (token) {
            "(" -> expression(1, depth + 1, begin).also { expect(")") }
            "!", "-" -> {
                val arg = expression(7, depth + 1, begin)
                val unary: Expr = { if (token == "!") (arg() == 0.0).number() else -arg() }
                unary
            }
            "read" -> {
                expect("(")
                val channel = port()
                expect(")")
                val input: Expr = { reads.add(channel); inputs[channel] }
                input
            }
            "true" -> { -> 1.0 }
            "false" -> { -> 0.0 }
            in parameters -> { -> locals.getValue(token) }
            "value" -> { -> value }
            "previous" -> { -> previous }
            "ticks" -> { -> tick.toDouble() }
            in state.variables -> { -> variables.getValue(token) }
            else -> {
                val literal = if (take(".")) token + "." + next() else token
                val number = literal.toDoubleOrNull()?.takeIf { it.isFinite() } ?: fail()
                val constant: Expr = { number }
                constant
            }
        }
        while (true) {
            val op = peek() ?: break
            val rank = operators[op] ?: break
            if (rank < min) break
            pos++
            val lhs = left
            val rhs = expression(rank + 1, depth + 1, begin)
            left = {
                val a = lhs()
                val result = when (op) {
                    "&&" -> (a != 0.0 && rhs() != 0.0).number()
                    "||" -> (a != 0.0 || rhs() != 0.0).number()
                    "+" -> a + rhs()
                    "-" -> a - rhs()
                    "*" -> a * rhs()
                    "/" -> a / rhs()
                    "%" -> a % rhs()
                    ">" -> (a > rhs()).number()
                    "<" -> (a < rhs()).number()
                    ">=" -> (a >= rhs()).number()
                    "<=" -> (a <= rhs()).number()
                    "==" -> (a == rhs()).number()
                    else -> (a != rhs()).number()
                }
                if (!result.isFinite()) throw ArithmeticException()
                result
            }
        }
        return left
    }

    companion object {
        private val operators = listOf(listOf("||"), listOf("&&"), listOf("==","!="),
            listOf("<",">","<=",">="), listOf("+","-"), listOf("*","/","%"))
            .flatMapIndexed { index, group -> group.map { it to index + 1 } }.toMap()
    }
}
