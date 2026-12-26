package mods.eln.sixnode.plc

import mods.eln.misc.Direction
import mods.eln.node.NodeBlockEntity
import mods.eln.node.six.SixNodeEntity
import net.minecraft.client.Minecraft
import net.minecraft.world.World
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL20
import org.lwjgl.opengl.GL41
import org.lwjgl.opengl.GLContext

/** Optional OptiFine E7 bridge. No GL program switch, no dependency on shader classes. */
object TubeShader {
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
    private val depths = BufferUtils.createFloatBuffer(MAX_TUBE_LIGHTS * LINE_BLOCKS)
    private var nextUpdate = 0L
    private var disabled = false
    private var reported = false

    @JvmStatic fun update(world: World?, now: Long) {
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
            val parts = ArrayList<TubeLight>()
            for (tile in NodeBlockEntity.clientList) {
                if (tile !is SixNodeEntity || tile.isInvalid || tile.worldObj !== world) continue
                val led = tile.elementRenderList[Direction.YP.int] as? LedRender ?: continue
                val light = led.tubeLight ?: continue
                if (light.distanceSquared(camera.posX, camera.posY, camera.posZ) > 96 * 96) continue
                if (mods.eln.client.RenderChunks.ready(tile)) parts.add(led.clippedLight(light, now))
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
