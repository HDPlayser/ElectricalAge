package mods.eln.sixnode.lampsocket

import mods.eln.item.lampitem.LedWhite
import mods.eln.item.lampitem.BoilerplateLampData
import mods.eln.item.lampitem.LampDescriptor
import mods.eln.lightblock.LightBlockEntity
import mods.eln.misc.Coordinate
import mods.eln.misc.Utils
import mods.eln.sim.IProcess
import mods.eln.sixnode.lampsocket.objrender.Fixture
import mods.eln.sixnode.lampsupply.LampSupplyElement
import net.minecraft.item.ItemStack
import net.minecraft.util.Vec3
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt

// Preserve the short throw while allowing nearly full output at rated voltage.
internal fun recessedLight(value: Int): Int =
    (value.coerceIn(0, BoilerplateLampData.MAX_LIGHT_VALUE) * 14.0 / BoilerplateLampData.MAX_LIGHT_VALUE).roundToInt()

class LampSocketProcess(var element: LampSocketElement) : IProcess {

    private var processElapsedTime = 0.0

    var cachedBestChannelHandle: Pair<Double, LampSupplyElement.PowerSupplyChannelHandle>? = null
    var stableLightProbability = 0.0
    var fastLightValue = 0
    var signalPercent = 100
        private set
    var baseLight = 0
        private set

    private var lampInInventory = false
    private var cableInInventory = false

    override fun process(time: Double) {
        val lampStack = element.inventory.getStackInSlot(LampSocketContainer.LAMP_SLOT_ID)
        val cableStack = element.inventory.getStackInSlot(LampSocketContainer.CABLE_SLOT_ID)

        var nextSignal = 100
        var nextBase = 0
        var activeLampSupplyConnection = false
        var newLightValue = BoilerplateLampData.MIN_LIGHT_VALUE

        if (lampStack != null && cableStack != null) {
            val lampDescriptor = Utils.getItemObject(lampStack) as LampDescriptor

            val white = if (lampDescriptor.multicolor) LedWhite.read(lampStack) else null
            if (element.poweredByLampSupply) {
                findBestLampSupply(element.sixNode!!.coordinate)

                val bestLampSupply = cachedBestChannelHandle?.second

                nextSignal = when {
                    bestLampSupply == null -> 0
                    white != null -> bestLampSupply.element.getChannelPercent(bestLampSupply.id)
                    bestLampSupply.element.getChannelState(bestLampSupply.id) -> 100
                    else -> 0
                }
                if (bestLampSupply != null && nextSignal > 0) {
                    // The resistor already includes the local setting. Keep the LED at supply
                    // voltage and scale its duty cycle, so low signals stay above turn-on voltage.
                    if (white?.percent != 0) bestLampSupply.element.addToRp(element.lampResistor.resistance / (nextSignal / 100.0))
                    element.electricalLoad.state = bestLampSupply.element.powerLoad.state
                } else {
                    element.electricalLoad.state = 0.0
                }

                activeLampSupplyConnection = (bestLampSupply != null)
            }

            val lampData = lampDescriptor.lampData
            val lampVoltage = abs(element.lampResistor.voltage)

            if (lampVoltage > (lampData.nominalU * lampData.technology.minimalUFactor)) {
                val num: Double = lampVoltage - (lampData.nominalU * lampData.technology.minimalUFactor)
                val den: Double = lampData.nominalU - (lampData.nominalU * lampData.technology.minimalUFactor)

                newLightValue = ((num / den) * lampData.nominalLightValue).toInt()

                // This code makes the fluorescent lights blink, and the other lights are just "stable"
                if (lampData.technology.lampType == "fluorescent") {
                    if (newLightValue >= LampSocketRender.MIN_LIGHT_ON_VALUE && stableLightProbability <= 1.0) {
                        stableLightProbability += (lampVoltage / lampData.nominalU) * (time / lampData.technology.timeUntilStableInSeconds)
                        if (stableLightProbability < Math.random()) newLightValue = BoilerplateLampData.MIN_LIGHT_VALUE
                        if (stableLightProbability > 1.0) stableLightProbability = 1.0
                    } else {
                        newLightValue = BoilerplateLampData.MIN_LIGHT_VALUE
                        stableLightProbability = 0.0
                    }
                } else {
                    stableLightProbability = 1.0
                }

                if (newLightValue < BoilerplateLampData.MIN_LIGHT_VALUE) newLightValue = BoilerplateLampData.MIN_LIGHT_VALUE
                else if (newLightValue > BoilerplateLampData.MAX_LIGHT_VALUE) newLightValue = BoilerplateLampData.MAX_LIGHT_VALUE
            } else {
                stableLightProbability = 0.0
            }

            if (element.descriptor.renderType == Fixture.RECESSED) {
                newLightValue = recessedLight(newLightValue)
            }

            if (white != null) {
                nextBase = newLightValue
                newLightValue = white.dim(nextBase, nextSignal)
            } else nextSignal = 100

            if (element.coordinate!!.blockExist) {
                updateNearbyBlocks(lampData.technology.cropGrowthRateFactor, lampData.nominalLightValue, newLightValue, time)
            }

            /* Only decrease the life of a bulb once a second. This reduces the update rate at which the NBT is changed
             * to once per second from once per tick, reducing the probability of an NBT mismatch bug occurring when
             * shift-clicking. When the bug is eventually fixed, the processElapsedTime variable and supporting code can
             * be deleted. Also update the decreaseLampLife function definition according to the note there.
             */
            if (white?.percent != 0 && processElapsedTime in -0.001..0.001) {
                val lampLife = lampDescriptor.decreaseLampLife(lampStack, lampVoltage)

                if (lampLife <= 0.0) {
                    newLightValue = BoilerplateLampData.MIN_LIGHT_VALUE
                    element.inventory.setInventorySlotContents(LampSocketContainer.LAMP_SLOT_ID, null)
                    element.inventory.markDirty()
                }
            }
        } else {
            stableLightProbability = 0.0
        }

        // Only run raytracing when the lamp socket is actually on.
        if (newLightValue > BoilerplateLampData.MIN_LIGHT_VALUE) placeSpot(newLightValue)

        if (nextSignal != signalPercent || nextBase != baseLight) {
            signalPercent = nextSignal
            baseLight = nextBase
            element.needPublish()
        }
        updateFastLight(newLightValue)
        updateInventoryAndPublish(lampStack, cableStack, activeLampSupplyConnection, newLightValue)

        processElapsedTime += time
        if (processElapsedTime >= 1.0) processElapsedTime = 0.0
    }

    private fun findBestLampSupply(coordinate: Coordinate, forceUpdate: Boolean = false) {
        val channelMap = LampSupplyElement.channelMap[element.lampSupplyChannel]

        if (channelMap != null) {
            if (channelMap.contains(cachedBestChannelHandle?.second) && !forceUpdate) return
            else {
                channelMap.filterNotNull()
                cachedBestChannelHandle = channelMap
                    .map { Pair(it.element.sixNode!!.coordinate.trueDistanceTo(coordinate), it) }
                    .filter { it.first < it.second.element.range }
                    .minByOrNull { it.first }
            }
        } else cachedBestChannelHandle = null
    }

    private fun updateNearbyBlocks(growRate: Double, nominalLight: Int, actualLight: Int, deltaT: Double) {
        val randTarget = growRate * deltaT * (actualLight.toDouble() / nominalLight.toDouble())

        if (randTarget > Math.random()) {
            val rotationVector = Vec3.createVectorHelper(1.0, 0.0, 0.0)
            rotationVector.rotateAroundZ((element.projectionRotationAngle * (Math.PI / 180.0)).toFloat())
            rotationVector.rotateAroundY(((Math.random() - 0.5) * Math.PI / 2.0).toFloat())
            rotationVector.rotateAroundZ(((Math.random() - 0.5) * Math.PI / 2.0).toFloat())
            element.front.rotateOnXnLeft(rotationVector)
            element.side.rotateFromXN(rotationVector)

            val lbCoordinate = raytrace(rotationVector, actualLight)
            lbCoordinate.block.updateTick(lbCoordinate.world(), lbCoordinate.x, lbCoordinate.y, lbCoordinate.z, lbCoordinate.world().rand)
        }
    }

    private fun placeSpot(lightValue: Int) {
        val fixture = element.descriptor.renderType
        if (fixture == Fixture.WALL) {
            for (dy in listOf(-1.0, 1.0)) {
                LightBlockEntity.addLight(raytrace(Vec3.createVectorHelper(0.0, dy, 0.0), 0), lightValue, 5)
            }
            return
        }
        val rotationVector = Vec3.createVectorHelper(1.0, 0.0, 0.0)
        rotationVector.rotateAroundZ((element.projectionRotationAngle * (Math.PI / 180.0)).toFloat())
        element.front.rotateOnXnLeft(rotationVector)
        element.side.rotateFromXN(rotationVector)

        val lbCoordinate = raytrace(rotationVector, 0)

        // This makes the projected light "flicker" when a fluorescent bulb is turning on. It's not quite in sync with
        // the bulb, but it's the best that can be done without rewriting the light block handler to allow updating the
        // light value of an existing light block.
        val lightTimeout = if (stableLightProbability <= 1.0) 1 else 5

        if (fixture == Fixture.FLOOD) {
            val brightness = (lightValue * 3 / 2).coerceAtMost(BoilerplateLampData.MAX_LIGHT_VALUE)
            LightBlockEntity.addLight(lbCoordinate, brightness, lightTimeout)
            // Two outer beams and a nearer pool keep the middle of the floodlit area bright.
            for (dz in listOf(-0.4, 0.4)) {
                val beam = Vec3.createVectorHelper(1.0, 0.0, dz).normalize()
                beam.rotateAroundZ(Math.toRadians(element.projectionRotationAngle).toFloat())
                element.front.rotateOnXnLeft(beam)
                element.side.rotateFromXN(beam)
                LightBlockEntity.addLight(raytrace(beam, 0), brightness, lightTimeout)
            }
            LightBlockEntity.addLight(raytrace(rotationVector, -element.descriptor.range / 2), brightness, lightTimeout)
        } else {
            LightBlockEntity.addLight(lbCoordinate, lightValue, lightTimeout)
        }
    }

    private fun raytrace(rotationVector: Vec3, vectorLengthModifier: Int): Coordinate {
        val source = element.sixNode!!.coordinate
        val world = source.world()
        val cell = IntArray(3)
        traceLampRay(doubleArrayOf(source.x + .5, source.y + .5, source.z + .5),
            doubleArrayOf(rotationVector.xCoord, rotationVector.yCoord, rotationVector.zCoord),
            (element.descriptor.range + vectorLengthModifier).toDouble(), cell) { x, y, z ->
            !world.blockExists(x, y, z) || world.getBlock(x, y, z).isOpaqueCube
        }
        return Coordinate(cell[0], cell[1], cell[2], source.dimension)
    }

    /**
     * Sync "fast" light changes (fluorescent flicker)
     */
    private fun updateFastLight(newLightValue: Int) {
        if (fastLightValue != newLightValue) {
            fastLightValue = newLightValue

            val bos = ByteArrayOutputStream(64)
            val packet = DataOutputStream(bos)

            element.preparePacketForClient(packet)

            try {
                packet.writeInt(newLightValue)
            } catch (e: IOException) {
                e.printStackTrace()
            }

            element.sendPacketToAllClient(bos)
        }
    }

    /**
     * Manually update the server-side inventory every time an item is inserted/removed from the GUI.
     * This should be happening automatically, but it is not.
     */
    private fun updateInventoryAndPublish(lampStack: ItemStack?, cableStack: ItemStack?, activeLampSupplyConnection: Boolean, newLightValue: Int) {
        var inventoryChanged = false
        var publishChanges = false

        if (lampInInventory != (lampStack != null)) {
            lampInInventory = (lampStack != null)
            inventoryChanged = true
        }

        if (cableInInventory != (cableStack != null)) {
            cableInInventory = (cableStack != null)
            inventoryChanged = true
        }

        if (element.activeLampSupplyConnection != activeLampSupplyConnection) {
            element.activeLampSupplyConnection = activeLampSupplyConnection
            publishChanges = true
        }

        if (element.sixNode!!.lightValue != newLightValue) {
            element.sixNode!!.lightValue = newLightValue
            publishChanges = true
        }

        // Prevent duplicate calls of these functions
        if (inventoryChanged) element.inventoryChange(element.inventory)
        else if (publishChanges) element.needPublish()
    }

}