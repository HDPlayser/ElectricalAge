package mods.eln.sixnode.plc

import kotlin.test.*

class PlcControlFlowTest {
    @Test fun textArgumentsSurviveForwardingAndTimers() {
        val p = PlcProgram("""
            const label = "Grün";
            function show(text, level, mode) {
                if (mode == 'an') analog(D, level);
                setTimeout(() => log(text + "!", level), 50);
            }
            function relay(msg) { show("LED " + msg, 0.4, "an"); }
            relay(label);
            show("", 0.8, "aus");
        """)
        assertEquals(0.4, p.step()[48])
        p.step()
        assertEquals(listOf("LED Grün! 0.4", "! 0.8"), p.logSnapshot)
    }

    @Test fun meterArgumentsKeepTextAndNumbers() {
        val p = PlcProgram("""
            function report(data, label) { log(label, data.power * 2); }
            AttachEventHandler(mqttMeter("001234"), data => report(data, data.name));
        """)
        val meter = mods.eln.sixnode.mqttmeter.PlcMeterData("001234", true, power = 5.0, meterName = "Haus")
        p.scan(DoubleArray(CHANNELS), meterData = mapOf("001234" to meter))
        assertEquals(listOf("Haus 10.0"), p.logSnapshot)
    }

    @Test fun multipleArgumentsAreLocalAndCapturedByTimers() {
        val p = PlcProgram("""
            function write(a, b, c) {
                analog(A, a);
                analog(B, b);
                setTimeout(() => analog(C, c), 50);
            }
            function outer(a, b, c, d) {
                write(b, a, c * 2);
                digital(D, d);
            }
            outer(0.1, 0.2, read(A), true);
        """)
        val first = p.step(0.3)
        assertEquals(0.2, first[0])
        assertEquals(0.1, first[16])
        assertEquals(1.0, first[48])
        assertEquals(0.6, p.step()[32])
    }

    @Test fun parameterLimitsAndDefaults() {
        val names = (1..16).joinToString(",") { "p$it" }
        val values = (1..16).joinToString(",")
        val p = PlcProgram("function f($names) { analog(D, p16 / 32); } f($values);")
        assertEquals(0.5, p.step()[48])
        assertEquals(0.0, PlcProgram("function f(a,b,c) { analog(D,c); } f(1);").step()[48])
        assertFailsWith<PlcError> { PlcProgram("function f($names,x) {}") }
        assertFailsWith<PlcError> { PlcProgram("function f() {} f($values,17);") }
        assertFailsWith<PlcError> { PlcProgram("function f(a,b,a) {}") }
    }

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
