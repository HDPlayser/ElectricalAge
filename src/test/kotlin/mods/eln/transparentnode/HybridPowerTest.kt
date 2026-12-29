package mods.eln.transparentnode

import kotlin.test.*
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.sim.mna.RootSystem
import mods.eln.sim.mna.component.CurrentSource
import mods.eln.sim.mna.component.Resistor
import mods.eln.sim.mna.misc.IRootSystemPreStepProcess
import mods.eln.sim.nbt.NbtElectricalLoad
import mods.eln.transparentnode.solarpanel.SolarPanelPowerProcess
import mods.eln.sixnode.mqttmeter.PlcMeterData

class HybridPowerTest {
    @Test fun masterHumFollowsThroughputWithoutDoubleCounting() {
        assertEquals(0f, hybridHumVolume(0.0, 0.0, 0.0))
        val partial = hybridHumVolume(1250.0, 0.0, 0.0)
        assertEquals(0.05f, partial)
        assertEquals(partial, hybridHumVolume(1250.0, -1225.0, 0.0))
        assertEquals(partial, hybridHumVolume(250.0, 1000.0, 1225.0))
        assertEquals(partial, hybridHumVolume(0.0, 0.0, 1250.0))
        assertEquals(0.1f, hybridHumVolume(0.0, 20000.0, 19600.0))
    }

    @Test fun onlyWallSidePortsConnectInAllFourOrientations() {
        for (front in Direction.values().filter { it.isNotY }) {
            for (master in listOf(true, false)) {
                val ports = mutableMapOf<Direction, HybridPort>()
                for (side in Direction.values()) for (lrdu in LRDU.values()) {
                    val port = hybridPort(master, front, side, lrdu) ?: continue
                    assertEquals(front.inverse, side.applyLRDU(lrdu))
                    assertNull(ports.put(side, port))
                }
                assertEquals(if (master) 3 else 2, ports.size)
                assertEquals(HybridPort.BOTTOM, ports[Direction.YN])
                assertEquals(HybridPort.INPUT, ports[if (master) front.left() else Direction.YP])
                if (master) assertEquals(HybridPort.HEAT, ports[Direction.YP])
            }
        }
    }

    @Test fun tracksParallelPanelsWithDifferentLightAndCableResistance() {
        val root = RootSystem(0.1, 1)
        val pv = HybridTerminal("pv")
        pv.source.connectTo(pv.load, null)
        root.addState(pv.load)
        root.addComponent(pv.source)
        val panels = listOf(1.0, 0.5).mapIndexed { index, light ->
            val positive = NbtElectricalLoad("plus$index")
            val negative = NbtElectricalLoad("minus$index")
            val src = CurrentSource("panel$index", positive, negative)
            val shunt = Resistor(positive, negative)
            val panel = SolarPanelPowerProcess(positive, negative, src, shunt, 37.0, 30.0, 8.0, 8.6)
            root.addState(positive)
            root.addState(negative)
            root.addComponent(src)
            root.addComponent(shunt)
            root.addComponent(Resistor(positive, pv.load).setResistance(0.1))
            root.addComponent(Resistor(negative, null).setResistance(0.1))
            panel.setLightFactor(light)
            root.addProcess(panel)
            panel
        }
        val tracker = StringTracker()
        root.addProcess(IRootSystemPreStepProcess {
            pv.measure()
            val voltage = tracker.voltage(panels.sumOf { it.trackingVoltage } / 2, pv.open, pv.load.state)
            pv.drive(pv.trackedPower(voltage, 480.0), voltage < pv.open / 2)
        })
        repeat(60) { root.step() }
        // The darker panel reaches its knee first at 28.8 V minus 4 A * 0.2 ohm.
        assertEquals(28.0, pv.load.state, 0.05)
        assertEquals(336.0, kotlin.math.abs(pv.source.current * pv.load.state), 1.0)
    }

    @Test fun tracksPanelKneeAndCurtailsInSimulator() {
        val root = RootSystem(0.1, 1)
        val pv = HybridTerminal("pv")
        pv.source.connectTo(pv.load, null)
        val negative = NbtElectricalLoad("negative")
        val src = CurrentSource("panel", pv.load, negative)
        val shunt = Resistor(pv.load, negative)
        val panel = SolarPanelPowerProcess(pv.load, negative, src, shunt, 37.0, 30.0, 8.0, 8.6)
        root.addState(pv.load)
        root.addState(negative)
        root.addComponent(src)
        root.addComponent(shunt)
        root.addComponent(Resistor(negative, null).setResistance(0.001))
        root.addComponent(pv.source)
        root.addProcess(panel)
        var limit = 240.0
        root.addProcess(IRootSystemPreStepProcess {
            pv.measure()
            val knee = panel.trackingVoltage
            pv.drive(minOf(limit, pv.trackedPower(knee, 240.0)), knee < pv.open / 2)
        })
        panel.setLightFactor(1.0)
        repeat(10) { root.step() }
        assertEquals(240.0, panel.power, 1.0)
        panel.setLightFactor(0.5)
        repeat(10) { root.step() }
        assertEquals(115.2, panel.power, 1.0)
        limit = 40.0
        repeat(10) { root.step() }
        assertEquals(40.0, panel.power, 1.0)
    }

    @Test fun surplusChargesThenCurtails() {
        val flow = dispatchHybrid(980.0, 5000.0, 300.0, 980.0, 1000.0, 25.0)
        assertEquals(HybridFlow(2000.0, -980.0, 0.0, 980.0), flow)
        assertEquals(40.0, flow.heat)
    }

    @Test fun usesBatteryBeforeGridAndShedsLoadDuringOutage() {
        val normal = dispatchHybrid(980.0, 400.0, 200.0, 50.0, 500.0, 25.0)
        assertEquals(HybridFlow(400.0, 200.0, 400.0, 980.0), normal)
        val emergency = dispatchHybrid(980.0, 400.0, 200.0, 50.0, 0.0, 25.0)
        assertEquals(588.0, emergency.output)
    }

    @Test fun exportsOnlySurplusAfterStorageWithLiveGrid() {
        val flow = dispatchHybrid(980.0, 3000.0, 2000.0, 980.0, 500.0, 25.0, 1500.0)
        assertEquals(HybridFlow(3000.0, -980.0, -980.0, 980.0), flow)
        assertEquals(60.0, flow.heat)
        val island = dispatchHybrid(980.0, 3000.0, 2000.0, 980.0, 0.0, 25.0, 1500.0)
        assertEquals(0.0, island.grid)
        assertEquals(2000.0, island.pv)
        val limited = dispatchHybrid(0.0, 3000.0, 2000.0, 0.0, 500.0, 25.0, 490.0)
        assertEquals(-490.0, limited.grid)
        assertEquals(500.0, limited.pv)
    }

    @Test fun thermalLimitIncludesCharging() {
        for (t in listOf(130.0, 140.0, 150.0)) {
            val flow = dispatchHybrid(0.0, 10000.0, 0.0, 10000.0, 0.0, t)
            assertEquals(10 * (140 - t).coerceAtLeast(0.0), flow.heat, 1e-8)
        }
    }

    @Test fun bothSolarBranchesAndChargingConservePower() {
        for (p in listOf(-500.0, 0.0, 1600.0, 2500.0)) {
            for (low in listOf(false, true)) {
                val v = hybridVoltage(100.0, 1.0, p, low)
                assertEquals(p, v * (100 - v), 1e-8)
            }
        }
    }

    @Test fun plcReadsIndependentOutageFlag() {
        val data = PlcMeterData("PV-test", true, gridWatts = 0.0, pvWatts = 435.0, batterySoc = 67.0)
        assertEquals(0.0, data.number("emergency"))
        assertEquals(1.0, data.copy(emergency = true).number("emergency"))
        assertEquals(435.0, data.number("pvWatts"))
        assertEquals(67.0, data.number("batterySoc"))
    }
}
