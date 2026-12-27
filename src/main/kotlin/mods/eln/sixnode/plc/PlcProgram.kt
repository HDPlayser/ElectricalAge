package mods.eln.sixnode.plc

import mods.eln.shade.ShadeOutput

import mods.eln.sixnode.mqttmeter.PlcMeterData

import mods.eln.api.v1.electrical.ElectricalIntegration.SignalBusChannel
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.ceil

internal const val SOURCE_LIMIT = 4096
internal const val CHANNELS = 64
internal class PlcError(val line: Int) : IllegalArgumentException()

private object JsNull
private class JsObject(val length: Int? = null) {
    val fields = mutableMapOf<String, Any>()
}
private fun Any.truthy() = this !== JsNull && this != 0.0 && this != ""
private fun Any.fields() = (this as? JsObject)?.fields ?: throw ArithmeticException()

private typealias ValueExpr = PlcState.() -> Any
private fun Any.numeric() = this as? Double ?: throw ArithmeticException()
private typealias Expr = PlcState.() -> Double
private typealias Action = PlcState.() -> Unit
private typealias MeterRef = PlcState.() -> PlcMeterData
private fun Boolean.number() = if (this) 1.0 else 0.0

/** Owned exclusively by the serial worker for one installed program. NaN means high impedance. */
private class PlcState {
    var fieldCount = 0
    fun putField(obj: Any, key: String, data: Any) {
        val fields = obj.fields()
        if (obj is JsObject && obj.length != null && (key == "length" || key !in fields)) throw ArithmeticException()
        if (key !in fields && ++fieldCount > 4096) throw ArithmeticException()
        fields[key] = data
    }

    var callArguments: List<Any>? = null
    var meters = emptyMap<String, PlcMeterData>()
    val meterWrites = mutableMapOf<String, Boolean>()
    val meterVariables = mutableMapOf<String, PlcMeterData>()
    var meterLocals = emptyMap<String, PlcMeterData>()
    var meterEvent = emptyList<PlcMeterData>()
    var returning = false
    var callDepth = 0

    fun invokeBody(action: Action) {
        action()
        returning = false
    }

    val clicks = mutableMapOf<String, Action>()
    val contexts = mutableMapOf<String, MonitorContext>()
    val screens = mutableMapOf<Int, ScreenSize>()
    var connected = emptySet<Int>()
    val images = mutableMapOf<Int, MonitorFrame>()
    val leds = mutableListOf<LedWrite>()
    var strips = emptyMap<Int, IntArray>()
    var received = emptyMap<String, Double>()
    val shades = mutableMapOf<String, ShadeOutput>()
    val transmitted = mutableMapOf<String, Double>()
    private class Timer(val id: Double, var due: Long, val period: Long, val callback: Action)
    private val deadlines = PriorityQueue(compareBy<Timer> { it.due }.thenBy { it.id })
    private val nowMs get() = tick * 50L
    private val scheduled = linkedMapOf<Double, Timer>()
    private var nextId = 1.0
    var locals = emptyMap<String, Any>()
    var budget = 0

    fun schedule(delay: Double, repeat: Boolean, callback: Action): Double {
        if (scheduled.size >= 128 || delay > Int.MAX_VALUE) throw ArithmeticException()
        val ms = ceil(delay).toLong().coerceAtLeast(1)
        val id = nextId++
        val captured = locals
        val capturedMeters = meterLocals
        val timer = Timer(id, nowMs + ms, if (repeat) ms else 0L) {
            locals = captured
            meterLocals = capturedMeters
            callback()
            locals = emptyMap()
            meterLocals = emptyMap()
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
    val variables = mutableMapOf<String, Any>()
    val reads = linkedSetOf<Int>()
    val logLines = ArrayDeque<String>()
    var value = 0.0
    var previous = 0.0
}

internal class PlcProgram(source: String) {
    private val maxParameters = 16
    val meterIds = linkedSetOf<String>()
    val meterOutputs get() = state.meterWrites.toMap()
    private val idAliases = mutableMapOf<String, String>()
    private val state = PlcState()
    private val contextPorts = mutableMapOf<String, Int>()
    private val drawings = mutableMapOf<String, Pair<String, Primitive>>()
    val monitorFrames get() = state.images.toMap()
    val ledWrites get() = state.leds.toList()
    val shadeOutputs get() = state.shades.toMap()
    val wirelessOutputs get() = state.transmitted.toMap()
    val wirelessInputs = linkedSetOf<String>()
    val ledInputs = mutableSetOf<Int>()
    private val radioNames = mutableSetOf<String>()
    private val functions = mutableMapOf<String, Action>()
    private val constants = mutableSetOf<String>()
    private val references = mutableMapOf<String, Int>()
    private var inCallback = false
    private var parameters = emptySet<String>()
    private var mutableLocals = emptySet<String>()
    private val handlers = mutableListOf<Action>()
    private val startup = mutableListOf<Action>()
    private val timers = mutableListOf<Action>()
    private val onRead = Array(CHANNELS) { mutableListOf<Action>() }
    internal var logSnapshot = emptyList<String>()
        private set
    private val tokens = Regex("""//[^\n]*|"(?:[^"\\\n]|\\.)*+"|'(?:[^'\\\n]|\\.)*+'|\w+|=>|===|!==|==|!=|>=|<=|&&|\|\||\S""")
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

    private fun meterId(): String {
        expect("(")
        val token = next()
        val id = idAliases[token] ?: when {
            token.length >= 3 && token.first() in "\"'" -> token.substring(1, token.lastIndex)
            token.all { it.isDigit() } -> token.padStart(6, '0')
            else -> fail()
        }
        if (id.isBlank() || id.length > 64) fail()
        meterIds.add(id)
        if (meterIds.size > 64) fail()
        return id
    }

    private fun meterReference(token: String): MeterRef {
        if (token == "getMeterData") {
            val id = meterId()
            expect(")")
            return { meters[id] ?: PlcMeterData(id) }
        }
        if (token !in parameters && token !in state.meterVariables && token !in listOf("value", "previous")) fail()
        return { locals[token] as? PlcMeterData ?: meterLocals[token] ?: meterVariables[token] ?: PlcMeterData("") }
    }

    private fun radioName(input: Boolean): String {
        val token = peek() ?: fail()
        if (token.length < 3 || token.first() !in "\"'") fail()
        val name = token.substring(1, token.lastIndex)
            .replace(Regex("""\\(["'\\])""")) { it.groupValues[1] }
        if (name.isBlank() || name.length > CHANNEL_LIMIT) fail()
        radioNames.add(name)
        if (radioNames.size > 64) fail()
        if (input) wirelessInputs.add(name)
        next()
        return name
    }

    private fun dynamicRadio(input: Boolean, shade: Boolean = false): PlcState.() -> String {
        if (peek()?.first() in listOf('\'', '"')) {
            val name = radioName(input)
            if (shade && mods.eln.shade.channelName(name) != name) fail()
            return { name }
        }
        val channel = valueExpression()
        return {
            val name = channel() as? String ?: throw ArithmeticException()
            if (name.isBlank() || name.length > CHANNEL_LIMIT) throw ArithmeticException()
            if (shade && mods.eln.shade.channelName(name) != name) throw ArithmeticException()
            if (name !in radioNames && radioNames.size >= 64) throw ArithmeticException()
            radioNames.add(name)
            if (input) wirelessInputs.add(name)
            name
        }
    }

    private val subscriptions = mutableListOf<Action>()

    private fun subscribe(depth: Int): Action {
        expect("(")
        expect("wirelessChannel")
        expect("(")
        val channel = dynamicRadio(true)
        expect(")")
        expect(",")
        val body = callback(depth)
        expect(")")
        return {
            if (subscriptions.size >= 128) throw ArithmeticException()
            val name = channel()
            val captured = locals
            var last: Double? = null
            subscriptions.add {
                val current = received[name] ?: 0.0
                val old = last
                if (old == null || abs(current - old) >= 1e-6) {
                    last = current
                    locals = captured
                    value = current
                    previous = old ?: 0.0
                    invokeBody(body)
                    locals = emptyMap()
                    value = 0.0
                    previous = 0.0
                }
            }
        }
    }

    private fun ledPort(): Int {
        val target = next()
        if (target.length != 1 || target[0] !in 'A'..'D') fail()
        return target[0] - 'A'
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
        if (args.size > maxParameters || args.distinct().size != args.size ||
            args.any { !it.matches(Regex("[a-zA-Z_][a-zA-Z_0-9]*")) }) fail()
        if (!classic) expect("=>")
        val enclosingCallback = inCallback
        inCallback = true
        val outer = parameters
        val outerLocals = mutableLocals
        mutableLocals = emptySet()
        parameters = outer + args
        val body = if (classic || peek() == "{") block(depth + 1)
            else block(depth + 1, single = true, concise = true)
        parameters = outer
        mutableLocals = outerLocals
        inCallback = enclosingCallback
        return {
            val saved = locals
            val savedMeters = meterLocals
            val event = meterEvent
            meterEvent = emptyList()
            meterLocals = savedMeters - args.toSet()
            val supplied = callArguments
            callArguments = null
            locals = saved + args.mapIndexed { i, name ->
                name to (supplied?.getOrNull(i) ?: event.getOrNull(i) ?: when (i) {
                    0 -> value
                    1 -> previous
                    else -> 0.0
                })
            }
            invokeBody(body)
            locals = saved
            meterLocals = savedMeters
            meterEvent = event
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
                    handlers.add { if (event == "tick" || tick == 1L) invokeBody(body) }
                }
                "after", "every" -> {
                    expect("(")
                    val delay = next().toLongOrNull()?.takeIf { it > 0 } ?: fail()
                    expect(")")
                    val body = block(0)
                    handlers.add { if (if (event == "after") tick == delay else tick % delay == 0L) invokeBody(body) }
                }
                "onChange", "onRead", "AttachEventHandler", "AttachReadHandler" -> {
                    expect("(")
                    val wireless = if (event == "AttachEventHandler" && take("wirelessChannel")) {
                        expect("(")
                        radioName(true).also { expect(")") }
                    } else null
                    val meter = if (event == "AttachEventHandler" && take("mqttMeter")) {
                        meterId().also { expect(")") }
                    } else null
                    val channel = if (wireless == null && meter == null) port() else -1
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
                    if (meter != null) {
                        var last: PlcMeterData? = null
                        handlers.add {
                            val current = meters[meter] ?: PlcMeterData(meter)
                            if (last != current) {
                                val old = last ?: PlcMeterData(meter)
                                meterEvent = listOf(current, old)
                                meterLocals = mapOf("value" to current, "previous" to old)
                                last = current
                                invokeBody(body)
                                meterLocals = emptyMap()
                                meterEvent = emptyList()
                            }
                        }
                    } else if (event == "onRead" || event == "AttachReadHandler") onRead[channel].add(body)
                    else {
                        var last = 0.0
                        handlers.add {
                            val current = if (wireless == null) inputs[channel] else received[wireless] ?: 0.0
                            if (tick == 1L || abs(current - last) >= 1e-6) {
                                previous = last
                                value = current
                                last = current
                                invokeBody(body)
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

    fun scan(snapshot: DoubleArray, radio: Map<String, Double> = emptyMap(),
             pixels: Map<Int, IntArray> = emptyMap(),
             meterData: Map<String, PlcMeterData> = emptyMap(),
             monitors: Map<Int, ScreenSize> = emptyMap(),
             events: List<ScreenClick> = emptyList()): DoubleArray = with(state) {
        screens.putAll(monitors)
        connected = monitors.keys
        meters = meterData
        meterWrites.clear()
        leds.clear()
        received = radio
        strips = pixels
        inputs = snapshot
        tick++
        budget = 8192
        reads.clear()
        if (tick == 1L) {
            for (statement in startup) {
                statement()
                if (returning) break
            }
            returning = false
        }
        for (event in events) {
            val handler = event.targets.firstNotNullOfOrNull { clicks[it] } ?: continue
            value = event.x.toDouble()
            previous = event.y.toDouble()
            invokeBody(handler)
            value = 0.0
            previous = 0.0
        }
        fireTimers()
        timers.forEach { it() }
        handlers.forEach { it() }
        // Registrations made by a listener start on the next scan.
        for (i in subscriptions.indices) subscriptions[i].invoke(this)
        // Each read dispatches once per channel/scan, including cyclic read dependencies.
        val dispatched = mutableSetOf<Int>()
        while (true) {
            val channel = reads.firstOrNull { it !in dispatched } ?: break
            dispatched.add(channel)
            value = inputs[channel]
            onRead[channel].forEach { invokeBody(it) }
        }
        value = 0.0
        if (logLines.isNotEmpty()) {
            logSnapshot = (logSnapshot + logLines).takeLast(LOG_LINES)
            logLines.clear()
        }
        outputs.copyOf()
    }

    private fun logAction(): Action {
        val message = stringArgument()
        return {
            if (logLines.size == LOG_LINES) logLines.removeFirst()
            logLines.addLast(message())
        }
    }

    private fun stringArgument(): PlcState.() -> String {
        expect("(")
        val parts = mutableListOf<PlcState.() -> String>()
        do {
            val part = valueExpression()
            parts.add { part().toString() }
            if (take(",")) parts.add { " " } else break
        } while (true)
        expect(")")
        return {
            val line = StringBuilder()
            for (part in parts) {
                val piece = part()
                if (line.length < LOG_LENGTH) line.append(piece.take(LOG_LENGTH - line.length))
            }
            line.toString()
        }
    }

    private fun colorArgument(): Expr {
        val token = peek() ?: fail()
        if (token.first() !in "\"'") return expression()
        val hex = next().drop(1).dropLast(1).removePrefix("#")
        val color = hex.takeIf { it.length == 6 }?.toIntOrNull(16) ?: fail()
        return { color.toDouble() }
    }

    private fun arguments(count: Int): List<Expr> = List(count) {
        if (it > 0) expect(",")
        expression()
    }

    private fun monitorDeclaration(id: String): Action {
        expect("=")
        if (take("new")) {
            expect("MonitorContext")
            expect("(")
            val port = ledPort()
            contextPorts[id] = port
            expect(",")
            val scale = expression()
            expect(")")
            return { contexts[id] = MonitorContext(port, scale().toInt().coerceIn(1, 65535)) }
        }
        val context = next()
        expect(".")
        val method = next()
        val type = Primitive.values().firstOrNull { method == "Add" + it.name } ?: fail()
        drawings[id] = context to type
        expect("(")
        val args = arguments(if (type == Primitive.Text) 3 else 4)
        expect(",")
        val color = colorArgument()
        val thickness = if (type in listOf(Primitive.Line, Primitive.Rect) && take(",")) expression() else null
        expect(")")
        return {
            val n = args.map { it().toInt() }
            val width = if (type == Primitive.Text) n[2] else thickness?.invoke(this)?.toInt() ?: 1
            clicks.remove(id)
            contexts.getValue(context).add(id, Drawing(type, n[0], n[1], n[2], n.getOrElse(3) { 0 },
                color().toInt() and 0xffffff, width.coerceAtLeast(1)))
        }
    }

    private fun monitorEdit(id: String, depth: Int): Action {
        val (context, type) = drawings.getValue(id)
        expect(".")
        val method = next()
        if (method == "OnClick") {
            expect("(")
            val action = callback(depth)
            expect(")")
            return {
                val captured = locals
                val capturedMeters = meterLocals
                clicks[id] = {
                    locals = captured
                    meterLocals = capturedMeters
                    action()
                    locals = emptyMap()
                    meterLocals = emptyMap()
                }
            }
        }
        val count = when (method) {
            "Remove", "Text" -> 0
            "Visible", "Color" -> 1
            "Position" -> 2
            "Size" -> if (type == Primitive.Rect || type == Primitive.RectFilled) 2 else fail()
            "Points" -> if (type == Primitive.Line) 4 else fail()
            "FontSize" -> if (type == Primitive.Text) 1 else fail()
            "Thickness" -> if (type == Primitive.Line) 1 else fail()
            "Border" -> if (type == Primitive.Rect) 1 else fail()
            else -> fail()
        }
        if (method == "Text" && type != Primitive.Text) fail()
        val message = if (method == "Text") stringArgument() else null
        val args = if (message != null) emptyList() else {
            expect("(")
            val values = if (method == "Color") listOf(colorArgument()) else arguments(count)
            expect(")")
            values
        }
        return {
            val n = IntArray(4)
            args.forEachIndexed { i, expr -> n[i] = expr().toInt() }
            contexts.getValue(context).edit(id, method, n[0], n[1], n[2], n[3], message?.invoke(this).orEmpty())
        }
    }

    private fun branch(depth: Int) = block(depth, single = peek() != "{")

    private fun directCall(name: String): Action {
        references[name] = pos - 1
        expect("(")
        val arguments = mutableListOf<ValueExpr>()
        if (peek() != ")") {
            do {
                if (arguments.size >= maxParameters) fail()
                arguments.add(valueExpression())
            } while (take(","))
        }
        expect(")")
        return {
            if (callDepth >= 16) throw ArithmeticException()
            val supplied = arguments.map { it.invoke(this) }
            val oldValue = value
            val oldPrevious = previous
            val outer = locals
            callArguments = supplied
            value = supplied.getOrNull(0) as? Double ?: 0.0
            previous = supplied.getOrNull(1) as? Double ?: 0.0
            locals = emptyMap()
            callDepth++
            try {
                functions.getValue(name).invoke(this)
            } finally {
                callDepth--
                callArguments = null
                locals = outer
                value = oldValue
                previous = oldPrevious
            }
        }
    }

    private fun forLoop(depth: Int): Action {
        expect("(")
        if (next() !in listOf("let", "var", "const")) fail()
        val index = next()
        if (!index.matches(Regex("[a-zA-Z_]\\w*"))) fail()
        val each = take("of")
        if (!each) expect("=")
        val initial = valueExpression()
        val outer = parameters
        val writable = mutableLocals
        parameters = outer + index
        mutableLocals = writable - index
        val condition = if (each) null else {
            expect(";")
            val test = expression()
            expect(";")
            expect(index)
            expect("+")
            expect("+")
            test
        }
        expect(")")
        val body = block(depth + 1)
        parameters = outer
        mutableLocals = writable
        return {
            val saved = locals
            val start = initial()
            val array = if (each) start as? JsObject ?: throw ArithmeticException() else null
            val size = if (each) array?.length ?: throw ArithmeticException() else 0
            var i = if (each) 0.0 else start.numeric()
            while (!returning) {
                if (--budget < 0) throw ArithmeticException()
                if (array != null && i >= size) break
                locals = locals + (index to (array?.fields?.get(i.toString()) ?: i))
                if (condition != null && condition() == 0.0) break
                body()
                i++
            }
            locals = if (index in saved) locals + (index to saved.getValue(index)) else locals - index
        }
    }

    private fun block(depth: Int, single: Boolean = false, concise: Boolean = false): Action {
        if (depth > 16) fail()
        if (!single) expect("{")
        val statements = mutableListOf<Action>()
        while (if (single) statements.isEmpty() else !take("}")) {
            when (val name = next()) {
                "for" -> {
                    statements.add(forLoop(depth))
                    continue
                }
                "return" -> statements.add { returning = true }
                "log" -> statements.add(logAction())
                "renderMonitor" -> {
                    expect("(")
                    val target = ledPort()
                    expect(",")
                    val context = next()
                    if (contextPorts[context] != target) fail()
                    expect(")")
                    statements.add { images[target] = contexts.getValue(context).snapshot() }
                }
                in drawings -> statements.add(monitorEdit(name, depth))
                "after" -> {
                    expect("(")
                    val delay = next().toIntOrNull()?.takeIf { it > 0 } ?: fail()
                    expect(")")
                    val body = block(depth + 1)
                    var due = 0L
                    statements.add { due = tick + delay }
                    timers.add { if (tick == due) invokeBody(body) }
                    continue
                }
                "if" -> {
                    expect("(")
                    val condition = expression()
                    expect(")")
                    val yes = branch(depth + 1)
                    val no: Action = if (take("else")) branch(depth + 1) else ({})
                    statements.add { if (condition() != 0.0) yes() else no() }
                    continue
                }
                "setInterval", "setTimeout", "setinterval", "settimeout" -> {
                    val schedule = scheduleExpression(name, depth)
                    statements.add { schedule() }
                }
                "clearInterval", "clearTimeout", "clearinterval", "cleartimeout" -> {
                    expect("(")
                    val id = valueExpression()
                    expect(")")
                    statements.add { cancel(id() as? Double ?: 0.0) }
                }
                "setMeterOutput" -> {
                    val id = meterId()
                    expect(",")
                    val enabled = expression()
                    expect(")")
                    statements.add { meterWrites[id] = enabled() >= 0.5 }
                }
                "setShadePosition", "setShadeAngle", "setShadePositionAndAngle" -> {
                    expect("(")
                    val resolveChannel = dynamicRadio(false, shade = true)
                    expect(",")
                    val value = expression()
                    val finish = if (name == "setShadePositionAndAngle") {
                        expect(",")
                        expression()
                    } else null
                    expect(")")
                    val angle = name == "setShadeAngle"
                    statements.add {
                        val target = value()
                        val degrees = finish?.invoke(this)
                        if (target.isFinite() && degrees?.isFinite() != false) {
                            val channel = resolveChannel()
                            val old = shades[channel] ?: ShadeOutput()
                            shades[channel] = when {
                                degrees != null -> ShadeOutput(target.coerceIn(0.0, 100.0), mods.eln.shade.slatAngle(degrees), combined = true)
                                angle -> old.copy(angle = mods.eln.shade.slatAngle(target), combined = false)
                                else -> old.copy(position = target.coerceIn(0.0, 100.0), combined = false)
                            }
                        }
                    }
                }
                "AttachEventHandler" -> statements.add(subscribe(depth))
                "setWirelessChannel" -> {
                    expect("(")
                    val channel = dynamicRadio(false)
                    expect(",")
                    val level = expression()
                    expect(")")
                    statements.add { transmitted[channel()] = level().coerceIn(0.0, 1.0) }
                }
                "setLedPixelOf", "setLedOf", "clearLedOf" -> {
                    expect("(")
                    val target = ledPort()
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
                        val write = LedWrite(target, pixel, color)
                        leds.add(write)
                        strips[target]?.let { write.applyTo(it) }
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
                    if (peek() == "(") {
                        statements.add(directCall(name))
                        if (!concise) expect(";")
                        continue
                    }
                    if (peek() == "." || peek() == "[") {
                        val base = reference(name)
                        val key = propertyKey(0, pos)
                        expect("=")
                        val rhs = if (peek() in listOf("setInterval", "setTimeout", "setinterval", "settimeout"))
                            scheduleExpression(next(), depth) else valueExpression()
                        statements.add { putField(base(), key(), rhs()) }
                        if (!concise) expect(";")
                        continue
                    }
                    val declaration = name in listOf("let", "var", "const")
                    val variable = if (declaration) next() else name
                    if (!variable.matches(Regex("[a-zA-Z_][a-zA-Z_0-9]*")) ||
                        variable in listOf("true","false","value","previous","ticks","read","let","if","digital","analog","release")) fail()
                    if ((name == "var" && inCallback) || (!declaration && variable in mutableLocals)) {
                        if (!declaration && peek() != "=") fail()
                        val init: ValueExpr = if (take("=")) valueExpression() else ({ JsNull })
                        parameters = parameters + variable
                        mutableLocals = mutableLocals + variable
                        statements.add { locals = locals + (variable to init()) }
                        if (!concise) expect(";")
                        continue
                    }
                    if (variable in constants || variable in parameters) fail()
                    if (name == "const") {
                        if (variable in state.variables || peek() != "=") fail()
                        constants.add(variable)
                    }
                    if (declaration && peek() == "=" && (tokens.getOrNull(pos + 1)?.value == "new" ||
                        tokens.getOrNull(pos + 1)?.value in contextPorts && tokens.getOrNull(pos + 3)?.value?.startsWith("Add") == true)) {
                        constants.add(variable)
                        statements.add(monitorDeclaration(variable))
                        if (!concise) expect(";")
                        continue
                    }
                    if (declaration) state.variables[variable] = 0.0
                    if (variable !in state.variables || variable in idAliases && !declaration) fail()
                    if (peek() == "=" && tokens.getOrNull(pos + 1)?.value == "getMeterData" &&
                        tokens.getOrNull(pos + 5)?.value != ".") {
                        expect("=")
                        val ref = meterReference(next())
                        state.meterVariables[variable] = PlcMeterData("")
                        statements.add { meterVariables[variable] = ref() }
                        if (!concise) expect(";")
                        continue
                    }
                    if (declaration && peek() == "=" && tokens.getOrNull(pos + 2)?.value == ";") {
                        val literal = tokens[pos + 1].value
                        if (literal.length >= 3 && literal.first() in "\"'") {
                            idAliases[variable] = literal.substring(1, literal.lastIndex)
                        }
                        if (name == "const" && literal.all { it.isDigit() }) idAliases[variable] = literal.padStart(6, '0')
                    }
                    val expr: ValueExpr = if (declaration && peek() == ";") ({ 0.0 }) else {
                        expect("=")
                        if (peek() in listOf("setInterval", "setTimeout", "setinterval", "settimeout"))
                            scheduleExpression(next(), depth)
                        else valueExpression()
                    }
                    statements.add { variables[variable] = expr() }
                }
            }
            if (!concise) expect(";")
        }
        return {
            budget -= statements.size
            if (budget < 0) throw ArithmeticException()
            for (statement in statements) {
                statement()
                if (returning) break
            }
        }
    }

    private fun expression(min: Int = 1, depth: Int = 0, begin: Int = pos): Expr {
        val read = valueExpression(min, depth, begin)
        return { read().numeric() }
    }

    private fun reference(name: String): ValueExpr = when (name) {
        in parameters -> { -> locals.getValue(name) }
        in state.variables -> { -> variables.getValue(name) }
        else -> fail()
    }

    private fun propertyKey(depth: Int, begin: Int): PlcState.() -> String {
        if (take(".")) {
            val key = next()
            if (!key.matches(Regex("[a-zA-Z_][a-zA-Z_0-9]*"))) fail()
            return { key }
        }
        expect("[")
        val key = valueExpression(1, depth + 1, begin)
        expect("]")
        return { key().toString() }
    }

    private fun valueExpression(min: Int = 1, depth: Int = 0, begin: Int = pos): ValueExpr {
        if (depth > 32 || pos - begin > 128) fail()
        val token = next()
        var left: ValueExpr = if (token.first() in "\"'") {
            if (token.length < 2) fail()
            val literal = token.substring(1, token.lastIndex)
                    .replace(Regex("""\\(["'\\])""")) { it.groupValues[1] }
            val read: ValueExpr = { literal }
            read
        } else if (token in contextPorts) {
            expect(".")
            val field = next()
            if (field !in listOf("Width", "Height", "WidthBlocks", "HeightBlocks", "Connected")) fail()
            val read: Expr = {
                val ctx = contexts.getValue(token)
                val size = screens[ctx.port]
                if (field == "Connected") (ctx.port in connected).number()
                else {
                    val blocks = if (field.startsWith("Width")) size?.width else size?.height
                    (blocks ?: 0).toDouble() * if (field.endsWith("Blocks")) 1 else ctx.scale
                }
            }
            read
        } else if (token == "Math") {
            expect(".")
            val method = next()
            if (method !in listOf("min", "max")) fail()
            expect("(")
            val a = expression(1, depth + 1, begin)
            expect(",")
            val b = expression(1, depth + 1, begin)
            expect(")")
            val math: Expr = { if (method == "min") minOf(a(), b()) else maxOf(a(), b()) }
            math
        } else if (token == "getMeterData" || (peek() == "." && !token.first().isDigit() &&
            (token in state.meterVariables || token in listOf("value", "previous") && token !in parameters))) {
            val ref = meterReference(token)
            if (!take(".")) ref else {
                val field = next()
                if (field !in PlcMeterData.fields) fail()
                val property: ValueExpr = if (field in PlcMeterData.numbers && field != "meterId")
                    ({ ref().number(field) }) else ({ ref().text(field) })
                property
            }
        } else when (token) {
            "null" -> { -> JsNull }
            "[" -> {
                val items = mutableListOf<ValueExpr>()
                while (!take("]")) {
                    items.add(valueExpression(1, depth + 1, pos))
                    if (!take(",")) { expect("]"); break }
                }
                val create: ValueExpr = {
                    val array = JsObject(items.size)
                    fieldCount += items.size + 1
                    if (fieldCount > 4096) throw ArithmeticException()
                    array.fields["length"] = items.size.toDouble()
                    items.forEachIndexed { i, item -> array.fields[i.toDouble().toString()] = item() }
                    array
                }
                create
            }
            "{" -> {
                val entries = mutableListOf<Pair<String, ValueExpr>>()
                while (!take("}")) {
                    val key = next().trim('"', '\'')
                    expect(":")
                    entries.add(key to valueExpression(1, depth + 1, begin))
                    if (!take(",")) { expect("}"); break }
                }
                val create: ValueExpr = {
                    val obj = JsObject()
                    for ((key, init) in entries) putField(obj, key, init())
                    obj
                }
                create
            }
            "getWirelessChannel" -> {
                expect("(")
                val channel = radioName(true)
                expect(")")
                val read: Expr = { received[channel] ?: 0.0 }
                read
            }
            "getLedBlocks", "getLedPixels", "getLedPixel" -> {
                expect("(")
                val target = ledPort()
                ledInputs.add(target)
                val index = if (token == "getLedPixel") { expect(","); expression(1, depth + 1, begin) } else null
                expect(")")
                val read: Expr = {
                    val frame = strips[target]
                    val n = index?.invoke(this)
                    when {
                        n != null -> if (n % 1.0 == 0.0) frame?.getOrNull(n.toInt())?.toDouble() ?: -1.0 else -1.0
                        token == "getLedBlocks" -> ((frame?.size ?: 0) / PIXELS).toDouble()
                        else -> (frame?.size ?: 0).toDouble()
                    }
                }
                read
            }
            "(" -> valueExpression(1, depth + 1, begin).also { expect(")") }
            "!", "-" -> {
                val arg = valueExpression(7, depth + 1, begin)
                val unary: Expr = { if (token == "!") (!arg().truthy()).number() else -arg().numeric() }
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
            "value" -> { -> meterLocals[token] ?: value }
            "previous" -> { -> meterLocals[token] ?: previous }
            "ticks" -> { -> tick.toDouble() }
            in state.meterVariables -> { -> meterVariables.getValue(token) }
            in state.variables -> { -> variables.getValue(token) }
            else -> {
                val literal = if (take(".")) token + "." + next() else token
                val number = literal.toDoubleOrNull()?.takeIf { it.isFinite() } ?: fail()
                val constant: Expr = { number }
                constant
            }
        }
        while (true) {
            if (peek() == "[" || peek() == ".") {
                val base = left
                val key = propertyKey(depth, begin)
                left = {
                    val obj = base()
                    val field = key()
                    if (obj is PlcMeterData) {
                        if (field in PlcMeterData.numbers && field != "meterId") obj.number(field) else obj.text(field)
                    } else obj.fields()[field] ?: JsNull
                }
                continue
            }
            val op = peek() ?: break
            val rank = operators[op] ?: break
            if (rank < min) break
            pos++
            val lhs = left
            val rhs = valueExpression(rank + 1, depth + 1, begin)
            left = evaluate@ {
                val first = lhs()
                if (op == "&&" && first.numeric() == 0.0) return@evaluate 0.0
                if (op == "||" && first.numeric() != 0.0) return@evaluate 1.0
                val second = rhs()
                if (op == "+" && (first is String || second is String))
                    return@evaluate (first.toString() + second).take(SOURCE_LIMIT)
                if (op == "==" || op == "!=" || op == "===" || op == "!==") {
                    val equal = first == second || (first is Double && second is Double && first == second)
                    return@evaluate (equal == (op == "==" || op == "===")).number()
                }
                val a = first.numeric()
                val b = second.numeric()
                val result = when (op) {
                    "&&", "||" -> (b != 0.0).number()
                    "+" -> a + b
                    "-" -> a - b
                    "*" -> a * b
                    "/" -> a / b
                    "%" -> a % b
                    ">" -> (a > b).number()
                    "<" -> (a < b).number()
                    ">=" -> (a >= b).number()
                    else -> (a <= b).number()
                }
                if (!result.isFinite()) throw ArithmeticException()
                result
            }
        }
        return left
    }

    companion object {
        private val operators = listOf(listOf("||"), listOf("&&"), listOf("==","!=","===","!=="),
            listOf("<",">","<=",">="), listOf("+","-"), listOf("*","/","%"))
            .flatMapIndexed { index, group -> group.map { it to index + 1 } }.toMap()
    }
}
