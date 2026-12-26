package mods.eln.client

import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.RenderGlobal
import net.minecraft.client.renderer.WorldRenderer
import net.minecraft.tileentity.TileEntity
import kotlin.math.abs

internal fun withinRenderChunks(x: Int, z: Int, cameraX: Int, cameraZ: Int, radius: Int) =
    abs((x shr 4) - (cameraX shr 4)) <= radius && abs((z shr 4) - (cameraZ shr 4)) <= radius

// RenderGlobal reuses the same slots as the camera moves, including across zero.
internal fun sectionIndex(x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int): Int {
    val row = y shr 4
    if (width <= 0 || depth <= 0 || row !in 0 until height) return -1
    return (Math.floorMod(z shr 4, depth) * height + row) * width + Math.floorMod(x shr 4, width)
}

internal object RenderChunks {
    // Forge 1.7.10 has no public query for a terrain section's build state.
    // Alternate renderers without this grid still get the distance and chunk checks.
    private class Grid {
        private fun Class<*>.field(mcp: String, srg: String) =
            declaredFields.first { it.name == mcp || it.name == srg }.apply { isAccessible = true }

        private val sections = RenderGlobal::class.java.field("worldRenderers", "field_72765_l")
        private val width = RenderGlobal::class.java.field("renderChunksWide", "field_72766_m")
        private val height = RenderGlobal::class.java.field("renderChunksTall", "field_72763_n")
        private val depth = RenderGlobal::class.java.field("renderChunksDeep", "field_72764_o")
        private val built = WorldRenderer::class.java.field("isInitialized", "field_78915_A")

        fun ready(global: RenderGlobal, x: Int, y: Int, z: Int): Boolean {
            val array = sections.get(global) as? Array<*> ?: return false
            val w = width.getInt(global)
            val h = height.getInt(global)
            val d = depth.getInt(global)
            if (w * h * d != array.size) return true
            val index = sectionIndex(x, y, z, w, h, d)
            val section = array.getOrNull(index) as? WorldRenderer ?: return false
            return section.posX == (x and -16) && section.posY == (y and -16) &&
                section.posZ == (z and -16) && built.getBoolean(section)
        }
    }

    private val grid = runCatching { Grid() }.getOrNull()

    fun ready(tile: TileEntity): Boolean {
        val visible = checkTile(tile)
        val profiler = mods.eln.ElnProfiler.client
        if (profiler.advanced) profiler.sample(if (visible) "visibilityPassed" else "visibilityRejected", 1)
        return visible
    }

    private fun checkTile(tile: TileEntity): Boolean {
        val mc = Minecraft.getMinecraft()
        val world = mc.theWorld ?: return false
        val camera = mc.renderViewEntity ?: return false
        if (tile.isInvalid || tile.worldObj !== world) return false
        val x = tile.xCoord
        val z = tile.zCoord
        if (!withinRenderChunks(x, z, kotlin.math.floor(camera.posX).toInt(),
                kotlin.math.floor(camera.posZ).toInt(), mc.gameSettings.renderDistanceChunks)) return false
        // ChunkProviderClient.chunkExists always returns true. Its missing-chunk
        // placeholder is not loaded, and provideChunk never requests server data.
        val chunk = world.chunkProvider.provideChunk(x shr 4, z shr 4)
        if (!chunk.isChunkLoaded || chunk.isEmpty) return false
        return grid?.ready(mc.renderGlobal ?: return false, x, tile.yCoord, z) ?: true
    }
}
