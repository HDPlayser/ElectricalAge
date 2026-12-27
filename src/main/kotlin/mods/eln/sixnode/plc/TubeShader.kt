package mods.eln.sixnode.plc

import mods.eln.misc.Direction
import mods.eln.sixnode.EmergencyLampRender
import mods.eln.sixnode.lampsocket.LampSocketRender
import mods.eln.node.NodeBlockEntity
import mods.eln.node.six.SixNodeEntity
import mods.eln.node.transparent.TransparentNodeEntity
import mods.eln.transparentnode.floodlight.FloodlightRender
import net.minecraft.client.Minecraft
import net.minecraft.world.World
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL20
import org.lwjgl.opengl.GL41
import org.lwjgl.opengl.GLContext

internal const val LIGHT_DISTANCE_SQUARED = 96 * 96

/** Optional OptiFine E7 bridge. No GL program switch, no dependency on shader classes. */
object TubeShader {
    private val cabinLights=java.util.WeakHashMap<mods.eln.lift.LiftTile,CabinLightCache>()
    private val programs by lazy {
        sequenceOf("shadersmod.client.Shaders", "shadersmodcore.client.Shaders").mapNotNull { name ->
            runCatching {
                val type = Class.forName(name, false, javaClass.classLoader)
                val ids = type.getDeclaredField("programsID").apply { isAccessible = true }
                ids to type.getField("ProgramComposite").getInt(null)
            }.getOrNull()
        }.firstOrNull()
    }
    private val buffer = BufferUtils.createFloatBuffer(MAX_TUBE_LIGHTS * 12)
    private val lampBuffer = BufferUtils.createFloatBuffer(MAX_LAMPS * 12)
    private val shadowCache = Array(MAX_LAMPS) { LampShadowCache() }
    private val shadows = BufferUtils.createFloatBuffer(MAX_LAMPS * LAMP_FACES * 8)
    private val depths = BufferUtils.createFloatBuffer(MAX_TUBE_LIGHTS * LINE_BLOCKS)
    private var nextUpdate = 0L
    private var disabled = false
    private var reported = false

    @JvmStatic fun update(world: World?, now: Long, partial: Float) {
        if (world == null || disabled || now < nextUpdate) return
        nextUpdate = now + 50_000_000L
        try {
            val (ids, index) = programs ?: return
            val program = (ids.get(null) as? IntArray)?.getOrNull(index) ?: return
            if (program == 0 || !GLContext.getCapabilities().OpenGL41 || !GL20.glIsProgram(program)) return
            val count = GL20.glGetUniformLocation(program, "elnLineCount")
            if (count < 0) return
            val data = GL20.glGetUniformLocation(program, "elnLines[0]")
            if (data < 0) return
            val camera = Minecraft.getMinecraft().renderViewEntity ?: return
            val lampCount = GL20.glGetUniformLocation(program, "elnLampCount")
            val lamps = ArrayList<ShaderLamp>()
            val parts = ArrayList<TubeLight>()
            for (tile in NodeBlockEntity.clientList) {
                if (tile.isInvalid || tile.worldObj !== world) continue
                if (tile is TransparentNodeEntity && lampCount >= 0) {
                    val flood = tile.elementRender as? FloodlightRender ?: continue
                    if (tile.getDistanceFrom(camera.posX, camera.posY, camera.posZ) <= LIGHT_DISTANCE_SQUARED &&
                        mods.eln.client.RenderChunks.ready(tile)) flood.shaderLamp()?.let(lamps::add)
                    continue
                }
                if (tile !is SixNodeEntity) continue
                if (lampCount >= 0 && tile.getDistanceFrom(camera.posX, camera.posY, camera.posZ) <= LIGHT_DISTANCE_SQUARED) {
                    for (render in tile.elementRenderList) {
                        val lamp = when (render) {
                            is LampSocketRender -> if (render.lightValue > 0) render.shaderLamp() else null
                            is EmergencyLampRender -> if (render.on) ShaderLamp(tile.xCoord + .5, tile.yCoord + .5,
                                tile.zCoord + .5, render.desc.lightLevel, "led") else null
                            else -> null
                        }
                        if (lamp != null && mods.eln.client.RenderChunks.ready(tile)) lamps.add(lamp)
                    }
                }
                val led = tile.elementRenderList[Direction.YP.int] as? LedRender ?: continue
                val light = led.tubeLight ?: continue
                if (light.distanceSquared(camera.posX, camera.posY, camera.posZ) > LIGHT_DISTANCE_SQUARED) continue
                if (mods.eln.client.RenderChunks.ready(tile)) parts.add(led.clippedLight(light, now))
            }
            if (lampCount >= 0) {
                for (lift in mods.eln.lift.Lifts.nearby(world)) {
                    val dx=lift.east-.235-camera.posX
                    val dy=lift.roof+lift.renderOffset(partial)-.10-camera.posY
                    val dz=(lift.north+lift.south)*.5-camera.posZ
                    if(dx*dx+dy*dy+dz*dz>LIGHT_DISTANCE_SQUARED) continue
                    val lamp = cabinLights.getOrPut(lift) { CabinLightCache() }.get(lift,partial)
                    if (lamp.distanceSquared(camera.posX, camera.posY, camera.posZ) <= LIGHT_DISTANCE_SQUARED)
                        lamps.add(lamp)
                }
                lamps.sortBy { it.distanceSquared(camera.posX, camera.posY, camera.posZ) }
                lampBuffer.clear()
                val size = minOf(MAX_LAMPS, lamps.size)
                for (i in 0 until size) lamps[i].write(lampBuffer)
                lampBuffer.flip()
                if (size > 0) GL41.glProgramUniform4(program, GL20.glGetUniformLocation(program, "elnLamps[0]"), lampBuffer)
                val faces = GL20.glGetUniformLocation(program, "elnFaces[0]")
                if (size > 0 && faces >= 0) {
                    shadows.clear()
                    for (i in 0 until size) shadowCache[i].append(shadows, lamps[i], now) { x, y, z ->
                        world.getBlock(x, y, z).isOpaqueCube
                    }
                    shadows.flip()
                    GL41.glProgramUniform4(program, faces, shadows)
                }
                GL41.glProgramUniform1i(program, lampCount, size)
            }
            val lines = mergeTubeLights(parts, camera.posX, camera.posY, camera.posZ)
            if (mods.eln.ElnProfiler.client.advanced) {
                mods.eln.ElnProfiler.client.sample("tubeParts", parts.size.toLong())
                mods.eln.ElnProfiler.client.sample("tubeLines", lines.size.toLong())
            }
            buffer.clear()
            depths.clear()
            for ((i, line) in lines.withIndex()) {
                line.writeUniforms(buffer)
                val profile = line.profile ?: continue
                depths.position(i * LINE_BLOCKS)
                for (j in 0 until LINE_BLOCKS) depths.put(profile.getOrElse(j) { profile.last() }.toFloat())
            }
            if (depths.position() > 0) {
                depths.flip()
                val location = GL20.glGetUniformLocation(program, "elnDepths[0]")
                if (location >= 0) GL41.glProgramUniform4(program, location, depths)
            }
            buffer.flip()
            if (lines.isNotEmpty()) GL41.glProgramUniform4(program, data, buffer)
            GL41.glProgramUniform1i(program, count, lines.size)
            if (!reported && lines.isNotEmpty()) {
                mods.eln.Eln.logger.info("KUDA-ELN: {} strips, {} RGB lines", parts.size, lines.size)
                reported = true
            }
        } catch (e: Exception) {
            disabled = true
            mods.eln.Eln.logger.warn("KUDA-ELN lighting disabled", e)
        }
    }
}
