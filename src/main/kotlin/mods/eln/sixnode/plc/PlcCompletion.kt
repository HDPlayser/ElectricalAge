package mods.eln.sixnode.plc

import mods.eln.api.v1.electrical.ElectricalIntegration.SignalBusChannel
import mods.eln.sixnode.mqttmeter.PlcMeterData

internal data class Suggestion(val label: String, val template: String = label) {
    val name = label.substringBefore('(')
}

internal class PlcCompletion(private val text: String, cursor: Int, force: Boolean = false) {
    private val before = text.take(cursor)
    private val word = before.takeLastWhile { it.isLetterOrDigit() || it == '_' }
    private val start = cursor - word.length
    private val end = cursor + text.drop(cursor).takeWhile { it.isLetterOrDigit() || it == '_' }.length
    private val context = text.take(start).trimEnd()
    val choices = suggestions(force)

    private fun suggestions(force: Boolean): List<Suggestion> {
        if (insideText(before.substringAfterLast('\n'))) return emptyList()
        val color = portSuffix.containsMatchIn(context)
        val property = context.endsWith('.') && context.dropLast(1).lastOrNull()?.isDigit() != true
        if (!force && !property && word.isEmpty()) return emptyList()
        val candidates = when {
            color -> colors
            property -> literalMembers() ?: monitorMembers() ?: meterFields
            portArgument.containsMatchIn(context) -> if (context.substringBeforeLast('(').trimEnd().endsWith("AttachEventHandler"))
                ports + wireless + meter else ports
            else -> {
                val symbols = declaration.findAll(comments.replace(text, ""))
                    .map { Suggestion(it.groupValues[1]) }.toList()
                val local = callbackArgs.findAll(comments.replace(before, "")).lastOrNull()
                    ?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
                    ?.split(',')?.map { Suggestion(it.trim()) }.orEmpty()
                (local + symbols + builtins).distinctBy { it.name }
            }
        }
        return candidates.filter { it.name.startsWith(word, ignoreCase = true) && (force || it.name != word || it.template != word) }
    }

    private fun literalMembers(): List<Suggestion>? {
        val source = comments.replace(context.dropLast(1), "").trimEnd()
        val ref = Regex("""(\w+)(\[[^]]+])?$""").find(source) ?: return null
        val name = ref.groupValues[1]
        val loop = Regex("""\bfor\s*\(\s*(?:let|var|const)\s+$name\s+of\s+(\w+)""")
            .findAll(source).lastOrNull()
        val target = loop?.groupValues?.get(1) ?: name
        val assignment = Regex("""\b$target\s*=\s*([\[{])""").findAll(source).lastOrNull() ?: return null
        val array = assignment.groupValues[1] == "["
        if (array && loop == null && ref.groupValues[2].isEmpty()) return listOf(Suggestion("length"))
        val fields = linkedSetOf<String>()
        var depth = 0
        val tokens = Regex(""""(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'|\w+|[{}\[\]:,]""")
        var previous = ""
        for (match in tokens.findAll(source, assignment.range.last)) {
            val token = match.value
            when (token) {
                "{", "[" -> depth++
                "}", "]" -> if (--depth == 0) break
                ":" -> if (depth == (if (array) 2 else 1)) fields.add(previous.trim('"', '\''))
            }
            previous = token
        }
        return fields.map { Suggestion(it) }
    }

    private fun monitorMembers(): List<Suggestion>? {
        val name = context.dropLast(1).trimEnd().takeLastWhile { it.isLetterOrDigit() || it == '_' }
        val assignment = Regex("""\b$name\s*=\s*(?:new\s+MonitorContext|[A-Za-z_]\w*\s*\.\s*Add(RectFilled|Text|Rect|Line))\s*\(""")
        val type = assignment.find(comments.replace(before, ""))?.groupValues?.get(1) ?: return null
        if (type.isEmpty()) return listOf("Width", "Height", "WidthBlocks", "HeightBlocks", "Connected").map { Suggestion(it) } +
            listOf(Suggestion("AddText", "AddText(|0, 0, 16, \"#FFFFFF\")"),
                Suggestion("AddRect", "AddRect(|0, 0, 32, 32, \"#FFFFFF\", 1)"),
                Suggestion("AddRectFilled", "AddRectFilled(|0, 0, 32, 32, \"#FFFFFF\")"),
                Suggestion("AddLine", "AddLine(|0, 0, 32, 32, \"#FFFFFF\", 1)"))
        val methods = when (type) {
            "Text" -> listOf("Text", "FontSize")
            "Rect" -> listOf("Size", "Border")
            "Line" -> listOf("Points", "Thickness")
            else -> listOf("Size")
        }
        return (methods + listOf("Position", "Color", "Visible", "Remove")).map { Suggestion(it, "$it(|);") } +
            Suggestion("OnClick", "OnClick((x, y) => {\n    |\n});")
    }

    /** Replace the entire identifier, preserving an argument list already present. */
    fun apply(choice: Suggestion): Pair<String, Int>? {
        val template = if (text.getOrNull(end) == '(') choice.name else choice.template
        val insertion = template.replace("|", "")
        if (text.length - (end - start) + insertion.length > SOURCE_LIMIT) return null
        val position = template.indexOf('|').takeIf { it >= 0 } ?: insertion.length
        return text.replaceRange(start, end, insertion) to (start + position)
    }

    companion object {
        private fun insideText(line: String): Boolean {
            var quote: Char? = null
            var escaped = false
            for ((i, c) in line.withIndex()) {
                if (escaped) escaped = false
                else if (quote != null) {
                    if (c == '\\') escaped = true else if (c == quote) quote = null
                } else if (c == '"' || c == '\'') quote = c
                else if (c == '/' && line.getOrNull(i + 1) == '/') return true
            }
            return quote != null
        }
        private val portSuffix = Regex("""\b[A-D]\s*\.$""")
        private val portArgument = Regex("""\b(?:AttachEventHandler|AttachReadHandler|read|MonitorContext|renderMonitor|getLedBlocks|getLedPixels|getLedPixel|setLedPixelOf|setLedOf|clearLedOf|analog|digital|release|onChange|onRead)\s*\($""")
        private val comments = Regex("""//[^\n]*""")
        private val declaration = Regex("""\b(?:function|let|var|const)\s+([A-Za-z_]\w*)""")
        private val callbackArgs = Regex("""(?:\bfunction\s*\w*\s*\(([\w,\s]*)\)|\(([\w,\s]*)\)\s*=>|(\w+)\s*=>)\s*\{[^}]*$""")
        private val colors = SignalBusChannel.values().map { Suggestion(it.name.lowercase()) }.sortedBy { it.name }
        private val ports = "ABCD".map { Suggestion(it.toString()) }
        private val meterFields = PlcMeterData.fields.map { Suggestion(it) }
        private val meter = Suggestion("mqttMeter(id)", "mqttMeter(\"|\")")
        private val wireless = Suggestion("wirelessChannel(\"name\")", "wirelessChannel(\"|\")")
        private val builtins = listOf(
            Suggestion("MonitorContext", "MonitorContext(A, |64)"),
            Suggestion("renderMonitor", "renderMonitor(A, |context);"),
            meter,
            Suggestion("getMeterData(id)", "getMeterData(\"|\")"),
            Suggestion("setMeterOutput(id, onOff)", "setMeterOutput(\"|\", true);"),
            wireless,
            Suggestion("getWirelessChannel(\"name\")", "getWirelessChannel(\"|\")"),
            Suggestion("setShadePosition(\"name\", percent)", "setShadePosition(\"|\", 50);"),
            Suggestion("setShadePositionAndAngle(\"name\", percent, degrees)", "setShadePositionAndAngle(\"|\", 70, 45);"),
            Suggestion("setShadeAngle(\"name\", degrees)", "setShadeAngle(\"|\", 45);"),
            Suggestion("setWirelessChannel(\"name\", value)", "setWirelessChannel(\"|\", 1);"),
            Suggestion("getLedBlocks(A)", "getLedBlocks(|)"),
            Suggestion("getLedPixels(A)", "getLedPixels(|)"),
            Suggestion("getLedPixel(A, n)", "getLedPixel(A, |0)"),
            Suggestion("log(\"...\")", "log(\"|\");"),
            Suggestion("AttachEventHandler(A, callback)", "AttachEventHandler(A, (value, previous) => {\n    |\n});"),
            Suggestion("AttachReadHandler(A, callback)", "AttachReadHandler(A, value => {\n    |\n});"),
            Suggestion("setInterval(callback, ms)", "setInterval(() => {\n    |\n}, 1000);"),
            Suggestion("setTimeout(callback, ms)", "setTimeout(() => {\n    |\n}, 1000);"),
            Suggestion("clearInterval(id)", "clearInterval(|);"),
            Suggestion("clearTimeout(id)", "clearTimeout(|);"),
            Suggestion("read(A)", "read(|)"),
            Suggestion("analog(D, value)", "analog(D, |);"),
            Suggestion("digital(D, value)", "digital(D, |);"),
            Suggestion("setLedPixelOf(A, pixelNo, r, g, b)", "setLedPixelOf(A, |0, 255, 255, 255);"),
            Suggestion("setLedOf(A, r, g, b)", "setLedOf(A, |255, 255, 255);"),
            Suggestion("clearLedOf(A)", "clearLedOf(|);"),
            Suggestion("release(D)", "release(|);"),
            Suggestion("if(condition)", "if (|) {\n    \n}"),
            Suggestion("return", "return;"),
            Suggestion("else", "else "),
            Suggestion("function", "function |(value, previous) {\n    \n}")
        ) + listOf("let", "var", "const", "true", "false", "value", "previous", "ticks",
            "start", "tick", "after", "every", "onChange", "onRead").map { Suggestion(it) }
    }
}
