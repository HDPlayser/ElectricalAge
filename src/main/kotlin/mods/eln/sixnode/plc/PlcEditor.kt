package mods.eln.sixnode.plc

internal class PlcViewport {
    var first = 0
        private set
    private var follow = true

    fun scroll(delta: Int, lines: Int, rows: Int) {
        follow = false
        first = (first + delta).coerceIn(0, (lines - rows).coerceAtLeast(0))
    }

    fun followCursor() { follow = true }

    fun update(cursor: Int, lines: Int, rows: Int): Int {
        if (follow) first = first.coerceIn((cursor - rows + 1).coerceAtLeast(0), cursor)
        first = first.coerceAtMost((lines - rows).coerceAtLeast(0))
        return first
    }
}

internal object PlcSyntax {
    const val NORMAL = 0xDCE6F2
    const val VARIABLE = 0x86D9FF
    const val FUNCTION = 0xFFDA85
    const val DECLARATION = 0xCA9BFF
    private val declarations = setOf("let", "var", "const", "function")
    private val keywords = setOf("if", "else", "return", "start", "tick", "true", "false")
    private val tokens = Regex("""//.*|"(?:[^"\\]|\\.)*+"?|'(?:[^'\\]|\\.)*+'?|[A-Za-z_]\w*|\d+(?:\.\d+)?""")
    private val definitions = Regex("""\bfunction\s+(\w+)""")

    fun colors(source: String): List<IntArray> {
        val functions = definitions.findAll(source).map { it.groupValues[1] }.toSet()
        return source.split('\n').map { line ->
            val colors = IntArray(line.length) { NORMAL }
            for (match in tokens.findAll(line)) {
                val token = match.value
                val color = when {
                    token.startsWith("//") -> 0x83A18C
                    token.first() in "\"'" -> 0xA8DC92
                    token.first().isDigit() -> 0xFFAC83
                    token in declarations -> DECLARATION
                    token in keywords -> 0xFF93B6
                    token in functions || line.substring(match.range.last + 1).trimStart().startsWith("(") -> FUNCTION
                    else -> VARIABLE
                }
                colors.fill(color, match.range.first, match.range.last + 1)
            }
            colors
        }
    }
}
