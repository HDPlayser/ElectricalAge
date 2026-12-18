package mods.eln.sixnode.plc

import java.util.concurrent.*
import kotlin.test.*

class PlcTest {
    private fun frame(a: Double = 0.0) = DoubleArray(64).also { it[0] = a }
    private fun PlcProgram.step(a: Double = 0.0) = scan(frame(a))

    @Test fun physicalBrushColorsAndAllPorts() {
        val colors = "black red green brown blue purple cyan light_gray gray pink lime yellow light_blue magenta orange white".split(" ")
        for (port in "ABCD") {
            val program = PlcProgram(colors.joinToString("\n") { "tick { analog($port.$it, read(A.$it)); }" })
            val input = DoubleArray(64) { it / 16.0 }
            val result = program.scan(input)
            val base = (port - 'A') * 16
            for (i in 0..15) assertEquals(input[i], result[base + i])
            colors.forEachIndexed { index, color ->
                val single = PlcProgram("start { digital($port.$color, true); }").step()
                assertEquals(1.0, single[base + index])
                assertEquals(63, single.count { it.isNaN() })
            }
        }
    }

    @Test fun mixedOutputsHoldAndRelease() {
        val p = PlcProgram("""
            start { analog(D, 2); analog(D.red, -1); digital(D.blue, 0.49); }
            after(3) { release(D.red); }
            tick { digital(C, read(A)); analog(B, read(A) / 2); }
        """)
        val first = p.step(0.5)
        assertEquals(1.0, first[48])
        assertEquals(0.0, first[49])
        assertEquals(0.0, first[52])
        assertEquals(1.0, first[32])
        assertEquals(0.25, first[16])
        assertEquals(0.0, p.step()[49])
        assertTrue(p.step()[49].isNaN())
        assertEquals(0.0, first[49])
    }

    @Test fun changesTrackPreviousAndIgnoreNoise() {
        val p = PlcProgram("""
            start { let count = 0; }
            onChange(A.red) { count = count + 1; analog(D, count / 10); analog(B, previous); analog(C, value); }
        """)
        fun change(x: Double) = p.scan(frame().also { it[1] = x })
        assertEquals(0.1, change(0.2)[48])
        assertEquals(0.1, change(0.2000001)[48])
        val next = change(0.9)
        assertEquals(0.2, next[48])
        assertEquals(0.2, next[16])
        assertEquals(0.9, next[32])
    }

    @Test fun readsDispatchOnceEvenInCycles() {
        val p = PlcProgram("""
            start { let n = 0; }
            tick { read(A); read(A); }
            onRead(A) { read(B); n = n + 1; analog(D, n / 10); }
            onRead(B) { read(A); analog(C, value); }
        """)
        repeat(5) {
            val result = p.scan(frame().also { f -> f[16] = 0.7 })
            assertEquals((it + 1) / 10.0, result[48])
            assertEquals(0.7, result[32])
        }
    }

    @Test fun delayedPulseCanBeRetriggered() {
        val p = PlcProgram("""
            onChange(A) { if (value > 0) { digital(D, true); after(3) { digital(D, false); } } }
        """)
        val samples = listOf(1.0, 0.0, 1.0, 0.0, 0.0, 0.0)
        assertEquals(listOf(1.0,1.0,1.0,1.0,1.0,0.0), samples.map { p.step(it)[48] })
    }

    @Test fun intervalsAndPrecedence() {
        val p = PlcProgram("""
            start { let led = false; }
            every(2) { led = !led; }
            tick { if (ticks % 2 == 0 && 2 + 3 * 4 == 14) { digital(D, led); } else { analog(D, 0.3); } }
        """)
        assertEquals(listOf(0.3,1.0,0.3,0.0,0.3,1.0), List(6) { p.step()[48] })
    }

    @Test fun untrustedSourceIsBounded() {
        listOf("while(true){}", "tick { read(E); }", "tick { read(A.unknown); }", "every(0) {}",
            "start { java.lang.Runtime(); }", "tick { let x = " + "!".repeat(900) + "0; }",
            "tick {" + "if(true){".repeat(100) + "}".repeat(101), " ".repeat(4097)
        ).forEach { assertFailsWith<PlcError> { PlcProgram(it) } }
        assertEquals(2, assertFailsWith<PlcError> { PlcProgram("tick {\n analog(D, );\n}") }.line)
    }

    @Test fun lateWorkerPreservesPulsesAndCopiedInputs() {
        val jobs = ArrayDeque<Runnable>()
        val r = PlcRuntime(PlcProgram("tick { analog(D, read(A)); digital(B, !read(A)); }"), Executor { jobs.add(it) })
        val input = frame(1.0)
        assertTrue(r.tick(input)[48].isNaN())
        input[0] = 0.0
        assertTrue(r.tick(input)[48].isNaN())
        assertEquals(1, jobs.size)
        jobs.removeFirst().run()
        val pulse = r.tick(input)
        assertEquals(1.0, pulse[48])
        assertEquals(0.0, pulse[16])
        assertEquals(0.0, r.tick(input)[48])
        assertEquals(1.0, pulse[48])
    }

    @Test fun overloadAndArithmeticFaultReleaseOutputs() {
        val stalled = PlcRuntime(PlcProgram("tick {}"), Executor {})
        repeat(33) { stalled.tick(frame()) }
        assertTrue(stalled.failed)
        val rejected = PlcRuntime(PlcProgram("tick {}"), Executor { throw RejectedExecutionException() })
        assertTrue(rejected.tick(frame()).all { it.isNaN() })
        assertTrue(rejected.failed)
        val bad = PlcRuntime(PlcProgram("tick { digital(D,true); analog(B, 1 / read(A)); }"), Executor { it.run() })
        bad.tick(frame(1.0))
        assertTrue(bad.tick(frame()).all { it.isNaN() })
        assertTrue(bad.failed)
    }

    @Test fun parallelControllersKeepWindowsAndStateIsolated() {
        val pool = Executors.newFixedThreadPool(4)
        try {
            val units = List(48) {
                PlcRuntime(PlcProgram("""
                    start { let n = 0; }
                    tick { n = n + 1; analog(D, n / 100); analog(D.red, read(A)); analog(D.blue, 1 - read(A)); }
                """), pool)
            }
            repeat(81) { tick ->
                val done = CountDownLatch(units.size)
                // Submit a marker after each scan round and await workers via a barrier below.
                units.forEachIndexed { id, unit ->
                    val input = ((id + tick) % 48) / 48.0
                    val window = unit.tick(frame(input))
                    if (tick > 0) {
                        val expected = ((id + tick - 1) % 48) / 48.0
                        assertEquals(tick / 100.0, window[48])
                        assertEquals(expected, window[49])
                        assertEquals(1 - expected, window[52])
                    }
                    assertFalse(unit.failed)
                    done.countDown()
                }
                val barrier = CyclicBarrier(5)
                repeat(4) { pool.execute { barrier.await(10, TimeUnit.SECONDS) } }
                barrier.await(10, TimeUnit.SECONDS)
            }
        } finally {
            pool.shutdownNow()
        }
    }
}
