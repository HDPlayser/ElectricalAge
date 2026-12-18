package mods.eln.sixnode.plc

import kotlin.test.*

class PlcCallbackTest {
    @Test fun documentedExamplesRunForTenSeconds() {
        val guide = java.io.File("docs/advanced-plc-unit.md").readText().replace("\r", "")
        val examples = Regex("```js\n([\\s\\S]*?)\n```").findAll(guide).toList()
        assertTrue(examples.size >= 5)
        for (example in examples) {
            val program = PlcProgram(example.groupValues[1])
            repeat(205) { program.step((it % 10) / 10.0) }
        }
    }

    private fun PlcProgram.step(red: Double = 0.0) = scan(DoubleArray(64).also { it[1] = red })

    @Test fun startupRunsOnceAndNamedHandlerSeesInitializedState() {
        val p = PlcProgram("""
            let count = 0;
            AttachEventHandler(A.red, changed);
            analog(D, 0.8);
            function changed(current, old) {
                count = count + 1;
                analog(B, old);
                analog(C, current);
                analog(D, count / 10);
            }
        """)
        assertEquals(0.1, p.step(0.4)[48])
        assertEquals(0.1, p.step(0.4)[48])
        val frame = p.step(0.7)
        assertEquals(0.4, frame[16])
        assertEquals(0.7, frame[32])
        assertEquals(0.2, frame[48])
    }

    @Test fun restartableTimeoutCapturesCallbackParameter() {
        val p = PlcProgram("""
            let timer;
            AttachEventHandler(A.red, (level) => {
                clearTimeout(timer);
                timer = setTimeout(() => analog(D, level), 51);
            });
        """)
        assertTrue(p.step(0.2)[48].isNaN())
        assertTrue(p.step(0.8)[48].isNaN())
        assertTrue(p.step(0.8)[48].isNaN())
        assertEquals(0.8, p.step(0.1)[48])
    }

    @Test fun multipleTimersCaptureDistinctValues() {
        val p = PlcProgram("""
            AttachEventHandler(A.red, value => {
                setTimeout(function() { analog(D.red, value); }, 100);
            });
        """)
        p.step(0.2)
        p.step(0.6)
        assertEquals(0.2, p.step(0.7)[49])
        assertEquals(0.6, p.step(0.9)[49])
    }

    @Test fun intervalStopsItselfAndReadsTriggerHandlers() {
        val p = PlcProgram("""
            let n = 0;
            const id = setInterval(function() {
                n = n + 1;
                read(A.red);
                if (n >= 2) { clearInterval(id); }
            }, 100);
            AttachReadHandler(A.red, x => analog(D, x));
        """)
        assertTrue(p.step()[48].isNaN())
        assertTrue(p.step()[48].isNaN())
        assertEquals(0.1, p.step(0.1)[48])
        assertEquals(0.1, p.step(0.2)[48])
        assertEquals(0.3, p.step(0.3)[48])
        repeat(5) { assertEquals(0.3, p.step(0.8)[48]) }
    }

    @Test fun sameTickCancellationAndDeferredNestedTimer() {
        val p = PlcProgram("""
            let other;
            settimeout(() => {
                cleartimeout(other);
                setTimeout(() => digital(B, true), 0);
            }, 0);
            other = setTimeout(() => digital(D, true), 50);
        """)
        p.step()
        assertTrue(p.step().all { it.isNaN() })
        val result = p.step()
        assertTrue(result[48].isNaN())
        assertEquals(1.0, result[16])
    }

    @Test fun missingFunctionsAndRunawaySchedulingAreBounded() {
        assertFailsWith<PlcError> { PlcProgram("const x = 1; x = 2;") }
        assertFailsWith<PlcError> { PlcProgram("AttachEventHandler(A, missing);") }
        assertFailsWith<PlcError> { PlcProgram("setTimeout(() => {}, 1") }
        val p = PlcProgram("setinterval(() => { setTimeout(() => {}, 999999); }, 1);")
        assertFailsWith<ArithmeticException> { repeat(132) { p.step() } }
    }
}
