package mods.eln.sixnode.plc

import java.io.*
import java.util.concurrent.Executor
import kotlin.test.*

class PlcLogTest {
    @Test fun logsStringsAndCallbackValues() {
        val p = PlcProgram("""
            log("Grün // \"Start\""); // comment
            AttachEventHandler(A.black, value => {
                log('A =', value);
                log("Tick " + ticks);
            });
            setTimeout(() => log("Ende"), 50);
        """)
        val frame = DoubleArray(CHANNELS) { 0.75 }
        p.scan(frame)
        assertEquals(listOf("Grün // \"Start\"", "A = 0.75", "Tick 1.0"), p.logSnapshot)
        p.scan(frame)
        assertEquals("Ende", p.logSnapshot.last())
        val bytes = ByteArrayOutputStream()
        PlcLog.write(DataOutputStream(bytes), p.logSnapshot)
        assertEquals(p.logSnapshot, PlcLog.read(DataInputStream(bytes.toByteArray().inputStream())))
    }

    @Test fun boundedAndPairedWithOutputWindow() {
        val runtime = PlcRuntime(PlcProgram("tick { log(ticks); analog(D, ticks / 100); }"), Executor { it.run() })
        val frame = DoubleArray(CHANNELS)
        runtime.tick(frame)
        assertTrue(runtime.log.isEmpty())
        repeat(50) {
            val outputs = runtime.tick(frame)
            assertEquals((it + 1).toDouble().toString(), runtime.log.last())
            assertEquals((it + 1) / 100.0, outputs[48])
            assertTrue(runtime.log.size <= LOG_LINES)
        }
        val p = PlcProgram("log(\"" + "x".repeat(3000) + "\");")
        p.scan(frame)
        assertEquals(LOG_LENGTH, p.logSnapshot.single().length)
    }

    @Test fun completionAndMalformedLiterals() {
        val menu = PlcCompletion("lo", 2)
        val (text, cursor) = menu.apply(menu.choices.single())!!
        assertEquals("log(\"\");", text)
        assertEquals(5, cursor)
        assertTrue(PlcCompletion("log(\"set", 8).choices.isEmpty())
        assertFailsWith<PlcError> { PlcProgram("log(\"missing);") }
        assertFailsWith<PlcError> { PlcProgram("log();") }
    }
}
