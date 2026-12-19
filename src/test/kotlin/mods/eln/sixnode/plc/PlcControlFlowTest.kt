package mods.eln.sixnode.plc

import kotlin.test.*

class PlcControlFlowTest {
    private fun PlcProgram.step(level: Double = 0.0) = scan(DoubleArray(CHANNELS).also { it[0] = level })

    @Test fun directCallAndTopLevelReturn() {
        val p = PlcProgram("""
            if (true)
                func();
            else
                return;
            digital(B, true);
            if (false) func(); else return;
            digital(C, true);
            function func() { digital(D, true); return; digital(D, false); }
        """)
        val frame = p.step()
        assertEquals(1.0, frame[48])
        assertEquals(1.0, frame[16])
        assertTrue(frame[32].isNaN())
    }

    @Test fun nearestElseAndMixedBranches() {
        val p = PlcProgram("""
            tick {
                if (read(A) > 0.5)
                    if (read(A) > 0.8) digital(D, true);
                    else analog(D, 0.7);
                else if (read(A) == 0) { digital(D, false); }
                else analog(D, 0.2);
            }
        """)
        for (x in listOf(0.0, 0.2, 0.7, 1.0)) assertEquals(x, p.step(x)[48])
    }

    @Test fun earlyReturnStaysInsideItsOwnFunctionOrEvent() {
        val p = PlcProgram("""
            function set(x, y) {
                if (x < 0.5) return;
                analog(D, y);
            }
            AttachEventHandler(A, (level, old) => {
                set(level, 0.8);
                analog(C, level);
                if (!level) { if (true) return; }
                digital(B, true);
            });
            tick { log("tick"); }
        """)
        val off = p.step()
        assertTrue(off[48].isNaN() && off[16].isNaN())
        assertEquals(0.0, off[32])
        assertEquals(listOf("tick"), p.logSnapshot)
        val on = p.step(1.0)
        assertEquals(0.8, on[48])
        assertEquals(1.0, on[32])
        assertEquals(1.0, on[16])
    }

    @Test fun invalidCallsAndRecursionAreBounded() {
        assertFailsWith<PlcError> { PlcProgram("if (true) missing();") }
        assertFailsWith<PlcError> { PlcProgram("if (true) return else return;") }
        assertFailsWith<ArithmeticException> { PlcProgram("function f() { f(); } f();").step() }
    }
}
