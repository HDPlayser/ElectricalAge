package mods.eln.sixnode.plc

import kotlin.test.*

class PlcCompletionTest {
    private fun menu(text: String, force: Boolean = false) = PlcCompletion(text, text.length, force)

    @Test fun filtersByPortAndColor() {
        assertEquals(16, menu("read(A.").choices.size)
        assertEquals("light_blue", menu("analog(B.light_b").choices.single().name)
        assertEquals(listOf("A","B","C","D"), menu("digital(", true).choices.map { it.name })
        assertTrue(menu("// read(A.", true).choices.isEmpty())
    }

    @Test fun findsDeclaredSymbolsAndIgnoresComments() {
        val code = "let power = 0;\n// let pretend = 1;\nfunction pump() {}\np"
        val names = menu(code).choices.map { it.name }
        assertTrue("power" in names && "pump" in names && "pretend" !in names)
        assertEquals("level", menu("AttachEventHandler(A, (level, old) => { analog(D, lev").choices.single().name)
    }

    @Test fun snippetsCompileAndPlaceCursorInsideBody() {
        for (prefix in listOf("setT", "setI", "AttachE", "AttachR")) {
            val m = menu(prefix)
            val (source, cursor) = m.apply(m.choices.single())!!
            PlcProgram(source.replaceRange(cursor, cursor, "digital(D, true);"))
            assertTrue(source.substring(0, cursor).endsWith("    "))
        }
    }

    @Test fun replacesSuffixWithoutDuplicatingArgumentsOrOverflowing() {
        val m = PlcCompletion("read(A)", 2)
        assertEquals("read(A)" to 4, m.apply(m.choices.first { it.name == "read" }))
        val full = menu(" ".repeat(SOURCE_LIMIT - 3) + "set")
        assertNull(full.apply(full.choices.first()))
        assertTrue(menu("", true).choices.isNotEmpty())
    }
}
