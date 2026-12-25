package mods.eln.transparentnode

import mods.eln.Eln
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.misc.Obj3D
import mods.eln.node.NodeBase
import mods.eln.node.transparent.TransparentNode
import mods.eln.sixnode.electricalcable.ElectricalCableDescriptor
import net.minecraft.nbt.NBTTagCompound
import kotlin.test.*

class BuckBoostControlTest {
    @Test fun rotatedPortsCableDetectionAndHeatInjection() {
        val saved = Eln.instance
        val cable = saved?.signalCableDescriptor
        try {
            if (saved == null) Eln.instance = Eln()
            Eln.instance.signalCableDescriptor = ElectricalCableDescriptor("test", null, "", true)
            val model = Obj3D()
            val desc = OneWayDcDcDescriptor("test", model, model, model, OneWayDcDcMode.CONSTANT)
            val node = TransparentNode()
            val converter = OneWayDcDcElement(node, desc)
            for (front in listOf(Direction.XN, Direction.XP, Direction.ZN, Direction.ZP)) {
                converter.front = front
                assertSame(converter.control, converter.getElectricalLoad(front, LRDU.Down))
                assertNull(converter.getElectricalLoad(front.back(), LRDU.Down))
                assertNull(converter.getThermalLoad(front, LRDU.Down))
                assertEquals(NodeBase.maskThermal, converter.getConnectionMask(front.back(), LRDU.Down))
                assertSame(converter.primaryLoad, converter.getElectricalLoad(front.left(), LRDU.Down))
                assertSame(converter.secondaryLoad, converter.getElectricalLoad(front.right(), LRDU.Down))
                node.lrduCubeMask[front.back(), LRDU.Down] = true
                assertEquals(50.0, converter.targetVoltage())
                node.lrduCubeMask[front, LRDU.Down] = true
                assertEquals(0.0, converter.targetVoltage())
                node.lrduCubeMask.clear()
                assertEquals(50.0, converter.targetVoltage())
            }
            val heat = assertNotNull(converter.getThermalLoad(converter.front.back(), LRDU.Down))
            converter.movedPower = 950.0
            converter.thermalFastProcessList.single().process(0.05)
            assertEquals(50.0, heat.PcTemp, 1e-8)
        } finally {
            Eln.instance.signalCableDescriptor = cable
            Eln.instance = saved
        }
    }

    private val control = BuckBoostControl()
    private fun th(v: Double, r: Double) = object : OneWayDcDcThevenin {
        override val voltage = v
        override val resistance = r
    }

    @Test fun cablePresenceSelectsModeEvenAtZeroSignal() {
        assertTrue(control.set(0, 48.0))
        assertTrue(control.set(1, 12.0))
        assertTrue(control.set(2, 36.0))
        assertEquals(48.0, control.target(false, 1.0))
        assertEquals(12.0, control.target(true, 0.0))
        assertEquals(18.0, control.target(true, 0.25))
        assertEquals(36.0, control.target(true, 1.5))
        assertEquals(12.0, control.target(true, -1.0))
        assertEquals(48.0, control.target(false, 0.0))
    }

    @Test fun rejectsBadPacketsAndInvertedLimits() {
        for (v in listOf(Double.NaN, Double.POSITIVE_INFINITY, -1.0, 120001.0)) assertFalse(control.set(0, v))
        assertFalse(control.set(3, 10.0))
        assertFalse(control.set(1, 201.0))
        assertTrue(control.set(1, 80.0))
        assertFalse(control.set(2, 79.0))
        assertEquals(50.0, control.target(false, 0.0))
    }

    @Test fun savedRangeCanExceedDefaultMaximum() {
        val tag = NBTTagCompound()
        control.set(0, 24.5)
        control.set(2, 1200.0)
        control.set(1, 400.0)
        control.write(tag)
        val restored = BuckBoostControl()
        restored.read(tag)
        assertContentEquals(control.values, restored.values)
    }

    @Test fun holdsVoltageAcrossInputAndLoadChanges() {
        for (vin in listOf(12.0, 48.0, 200.0, 3200.0)) {
            for (load in listOf(10.0, 100.0, 10000.0)) {
                val t = assertNotNull(control.solve(th(vin, 0.01), th(0.0, load), 48.0, 20.0))
                assertEquals(48.0, t.outputSourceVoltage, 1e-8)
                val power = (vin - t.inputSourceVoltage) * t.inputSourceVoltage / 0.01
                assertEquals(t.power + control.loss(t.power), power, 1e-6)
            }
        }
    }

    @Test fun respectsLoadedRatioLimits() {
        for ((target, ratio) in listOf(0.01 to 1.0 / 256, 100000.0 to 256.0)) {
            val t = assertNotNull(control.solve(th(50.0, 0.1), th(0.0, 10000.0), target, 25.0))
            assertEquals(ratio, t.outputSourceVoltage / t.inputSourceVoltage, 1e-8)
        }
    }

    @Test fun weakSupplyLimitsOutputAndAccountsForHeat() {
        val t = assertNotNull(control.solve(th(100.0, 1.0), th(0.0, 1.0), 200.0, 20.0))
        assertEquals(2375.0, t.power, 1e-8)
        assertEquals(125.0, control.loss(t.power), 1e-8)
        assertEquals(0.0, control.loss(0.0))
    }

    @Test fun noReverseTransferOrPowerWithoutInput() {
        assertNull(control.solve(th(50.0, 1.0), th(51.0, 1.0), 50.0, 20.0))
        assertNull(control.solve(th(0.0, 1.0), th(0.0, 1.0), 50.0, 20.0))
        assertNull(control.solve(th(50.0, 1.0), th(0.0, 1.0), 0.0, 20.0))
    }

    @Test fun sweepLoadsAcrossPowerAndRatioLimits() {
        for (vin in listOf(1.0, 12.0, 200.0, 3200.0, 120000.0))
            for (rin in listOf(0.0, 0.001, 0.1, 1.0, 100.0))
                for (load in listOf(0.01, 1.0, 100.0, 1e5, 1e10))
                    for (target in listOf(0.001, 12.0, 50.0, 800.0, 120000.0)) {
                        val t = assertNotNull(control.solve(th(vin, rin), th(0.0, load), target, 25.0))
                        val ratio = t.outputSourceVoltage / t.inputSourceVoltage
                        assertTrue(ratio >= 1.0 / 256 - 1e-8 && ratio <= 256.0 + 1e-8)
                        assertTrue(t.outputSourceVoltage in 0.0..120000.0)
                        assertTrue(t.inputSourceVoltage in vin * 0.5..vin)
                        assertEquals(t.outputSourceVoltage * t.outputSourceVoltage / load, t.power, t.power * 1e-9)
                    }
    }

    @Test fun warningOnlyWhenHeatActuallyLimitsPower() {
        val input = th(200.0, 0.01)
        val load = th(0.0, 1.0)
        control.solve(input, load, 100.0, 119.99)
        assertFalse(control.throttling)
        control.solve(input, load, 100.0, 125.0)
        assertTrue(control.throttling)
        control.solve(input, load, 10.0, 130.0)
        assertFalse(control.throttling)
        control.solve(th(10.0, 1.0), load, 100.0, 130.0)
        assertFalse(control.throttling)
        control.solve(input, load, 100.0, 140.0)
        assertTrue(control.throttling)
        control.solve(input, load, 100.0, 80.0)
        assertFalse(control.throttling)
    }

    @Test fun thermalProtectionRecoversOnCooling() {
        fun runAt(temp: Double) = control.solve(th(200.0, 0.01), th(0.0, 1.0), 100.0, temp)
        val cold = assertNotNull(runAt(25.0))
        assertEquals(cold, runAt(110.0))
        assertEquals(cold, runAt(119.99))
        assertEquals(cold, runAt(120.0))
        assertEquals(cold.power, assertNotNull(runAt(120.001)).power, 0.001)
        assertEquals((cold.power + 2850.0) / 2, assertNotNull(runAt(125.0)).power, 1e-8)
        var previous = cold.power
        for (step in 1..199) {
            val power = assertNotNull(runAt(120.0 + step / 10.0)).power
            assertTrue(power <= previous)
            previous = power
        }
        val warm = assertNotNull(runAt(130.0))
        assertTrue(warm.power < cold.power)
        assertEquals(100.0, control.loss(warm.power), 1e-8)
        assertNotNull(runAt(139.99))
        assertNull(runAt(140.0))
        assertEquals(cold, runAt(119.99))
    }
}
