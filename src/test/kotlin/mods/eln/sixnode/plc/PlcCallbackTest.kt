package mods.eln.sixnode.plc

import kotlin.test.*

class PlcCallbackTest {
    @Test fun fallingEdgeCancelsBlinkEvenWhenIntervalIsDue() {
        val program = PlcProgram("""
            var interval = 0;
            var switch = true;
            AttachEventHandler(A.black, (value, previous) => {
                clearInterval(interval);
                digital(D, value);
                if (value >= 0.5) {
                    interval = setInterval(function() {
                        switch = !switch;
                        digital(C, switch);
                    }, 1000);
                } else {
                    switch = true;
                    digital(C, false);
                }
            });
        """)
        val runtime = PlcRuntime(program, java.util.concurrent.Executor { it.run() })
        fun tick(x: Double) = runtime.tick(DoubleArray(64).also { it[0] = x })
        tick(0.0)
        for (duration in listOf(41, 60, 80, 95)) {
            repeat(duration) { tick(1.0) }
            val before = tick(0.0)
            assertEquals(1.0, before[48])
            assertEquals(if ((duration - 1) / 20 % 2 == 1) 0.0 else 1.0, before[32])
            repeat(120) {
                val off = tick(0.0)
                assertEquals(0.0, off[32])
                assertEquals(0.0, off[48])
                assertFalse(runtime.failed)
            }
        }
    }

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

    @Test fun millisecondStripFillsAndWrapsAcrossSeventeenBlocks() {
        val p = PlcProgram("""
            var n = 0;
            clearLedOf(C);
            setInterval(() => {
                n = n + 1;
                log(n);
                if (n >= 17 * 16) {
                    n = 0;
                    clearLedOf(C);
                }
                setLedPixelOf(C, n, 255, 255, 255);
            }, 1);
        """)
        val strip = IntArray(272)
        fun advance() {
            p.step()
            for (write in p.ledWrites) {
                assertEquals(2, write.port)
                assertTrue(write.applyTo(strip))
            }
        }
        advance()
        assertTrue(strip.all { it == 0 })
        repeat(5) { tick ->
            advance()
            assertEquals(50, p.ledWrites.size)
            assertEquals((tick + 1) * 50, strip.count { it == 0xffffff })
        }
        advance()
        assertTrue(strip.take(29).all { it == 0xffffff })
        assertTrue(strip.drop(29).all { it == 0 })
    }

    @Test fun subTickDeadlinesStayOrderedAndCanCancelThemselves() {
        val p = PlcProgram("""
            const a = setInterval(() => log("a"), 20);
            const b = setInterval(() => log("b"), 15);
            setTimeout(() => clearInterval(a), 35);
            setTimeout(() => clearInterval(b), 60);
        """)
        p.step()
        p.step()
        assertEquals(listOf("b", "a", "b", "b"), p.logSnapshot)
        p.step()
        assertEquals(listOf("b", "a", "b", "b", "b"), p.logSnapshot)
        val once = PlcProgram("const id = setInterval(() => { log(1); clearInterval(id); }, 1);")
        repeat(3) { once.step() }
        assertEquals(1, once.logSnapshot.size)
    }

    @Test fun nonDivisibleIntervalsKeepTheirPhase() {
        val p = PlcProgram("setInterval(() => clearLedOf(A), 7);")
        p.step()
        repeat(7) { i ->
            p.step()
            assertEquals(if (i == 6) 8 else 7, p.ledWrites.size)
        }
    }

    @Test fun missingFunctionsAndRunawaySchedulingAreBounded() {
        assertFailsWith<PlcError> { PlcProgram("const x = 1; x = 2;") }
        assertFailsWith<PlcError> { PlcProgram("AttachEventHandler(A, missing);") }
        assertFailsWith<PlcError> { PlcProgram("setTimeout(() => {}, 1") }
        val p = PlcProgram("setinterval(() => { setTimeout(() => {}, 999999); }, 1);")
        assertFailsWith<ArithmeticException> { repeat(132) { p.step() } }
    }
}
