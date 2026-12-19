package mods.eln.sixnode.plc

import mods.eln.sixnode.mqttmeter.PlcMeterData
import java.util.concurrent.Executor
import kotlin.test.*

class PlcEditorMeterTest {
    @Test fun resolvesLeadingZeroIdsAndReleasesLocation() {
        val registry = mods.eln.mqtt.MqttMeterRegistry
        val at = mods.eln.misc.Coordinate().apply { x = 11357; dimension = 337 }
        val id = registry.ensureMeterId(at, "001234")
        try {
            assertEquals(at, registry.location(id))
            registry.location(id)!!.x = 0
            assertEquals(at, registry.location(id))
        } finally {
            registry.release(at)
        }
        assertNull(registry.location(id))
    }

    @Test fun meterCompletionsDistinguishNumbersAndBusColors() {
        fun options(s: String) = PlcCompletion(s, s.length).choices.map { it.name }
        assertTrue("power" in options("value."))
        assertTrue("mqttMeter" in options("AttachEventHandler(mq"))
        assertTrue(options("0.").isEmpty())
        assertTrue("red" in options("A."))
    }
    private val sample = PlcMeterData("001234", true, true, 120.0, 2.0, 240.0, 3.6, 12.0,
        "Werkstatt", "local", "Overworld", 0, 1, 2, 3)
    private val pins = DoubleArray(CHANNELS)

    @Test fun scrollCanLeaveCursorOffscreenUntilEditingResumes() {
        val view = PlcViewport()
        assertEquals(80, view.update(99, 100, 20))
        view.scroll(-3, 100, 20)
        assertEquals(77, view.update(99, 100, 20))
        view.scroll(-200, 100, 20)
        assertEquals(0, view.update(99, 100, 20))
        view.followCursor()
        assertEquals(80, view.update(99, 100, 20))
        assertEquals(0, view.update(0, 1, 20))
    }

    @Test fun declarationsVariablesAndFunctionsHaveDistinctColors() {
        for (keyword in listOf("let", "var", "const")) {
            val line = "$keyword level = read(A); // read(A)"
            val colors = PlcSyntax.colors(line).single()
            assertEquals(PlcSyntax.DECLARATION, colors.first())
            assertEquals(PlcSyntax.VARIABLE, colors[line.indexOf("level")])
            assertEquals(PlcSyntax.FUNCTION, colors[line.indexOf("read")])
            assertNotEquals(PlcSyntax.FUNCTION, colors[line.lastIndexOf("read")])
        }
        assertEquals(3, setOf(PlcSyntax.VARIABLE, PlcSyntax.DECLARATION, PlcSyntax.FUNCTION).size)
    }

    @Test fun meterObjectChangesAndPreservesPreviousSample() {
        val p = PlcProgram("""
            const meterId = "001234";
            let count = 0;
            AttachEventHandler(mqttMeter(meterId), (value, previous) => {
                count = count + 1;
                analog(A, value.voltage / 240);
                analog(B, previous.power / 480);
                digital(C, value.available && value.enabled);
                log(value.meterId, value.name, value.level, value.pos);
            });
            tick { analog(D, count / 10); }
        """)
        fun step(data: PlcMeterData) = p.scan(pins, meterData = mapOf(sample.meterId to data))
        assertEquals(0.5, step(sample)[0])
        assertEquals("001234 Werkstatt Overworld 1,2,3", p.logSnapshot.single())
        assertEquals(0.1, step(sample)[48])
        val next = step(sample.copy(enabled = false, power = 0.0))
        assertEquals(0.5, next[16])
        assertEquals(0.0, next[32])
        assertEquals(0.2, next[48])
        assertEquals(0.3, p.scan(pins)[48])
    }

    @Test fun getterAndControlUseTickWindowOnce() {
        val program = PlcProgram("""
            const meterId = 1234;
            let data = getMeterData(meterId);
            if (data.power > 200 && data.energyWh == 1 && data.time == 12)
                setMeterOutput(meterId, false);
            digital(D, getMeterData("001234").status);
        """)
        val runtime = PlcRuntime(program, Executor { it.run() })
        fun step() = runtime.tick { PlcInputs(pins, meters = mapOf(sample.meterId to sample)) }
        step()
        assertTrue(runtime.meterOutputs.isEmpty())
        assertEquals(1.0, step()[48])
        assertEquals(mapOf("001234" to false), runtime.meterOutputs)
        step()
        assertTrue(runtime.meterOutputs.isEmpty())
    }

    @Test fun namedHandlerAndDelayedSnapshot() {
        val p = PlcProgram("""
            function update(m) {
                setTimeout(() => analog(A, m.current / 4), 50);
                setMeterOutput("001234", m.available);
            }
            AttachEventHandler(mqttMeter("001234"), update);
        """)
        p.scan(pins, meterData = mapOf(sample.meterId to sample))
        assertEquals(true, p.meterOutputs[sample.meterId])
        assertEquals(0.5, p.scan(pins)[0])
        assertEquals(false, p.meterOutputs[sample.meterId])
        assertFailsWith<PlcError> { PlcProgram("let d = getMeterData(1234); log(d.unknown);") }
    }
}
