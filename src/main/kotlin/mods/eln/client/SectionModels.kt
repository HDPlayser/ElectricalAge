package mods.eln.client

import mods.eln.ElnProfiler
import mods.eln.misc.*
import mods.eln.node.six.SixNodeEntity
import mods.eln.node.transparent.TransparentNodeEntity
import mods.eln.shade.findShadowFlag
import mods.eln.sixnode.electricalcable.ElectricalCableRender
import mods.eln.transparentnode.fence.*
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.OpenGlHelper
import net.minecraft.client.resources.IReloadableResourceManager
import net.minecraft.tileentity.TileEntity
import net.minecraft.world.World
import org.lwjgl.opengl.GL11.*
import java.lang.ref.WeakReference

internal fun straightCable(mask: Int) = mask == 3 || mask == 12

internal data class ModelSection(val x: Int, val y: Int, val z: Int) {
    fun affected(x0: Int, y0: Int, z0: Int, x1: Int, y1: Int, z1: Int) =
        x0 <= x + 16 && x1 >= x - 1 && y0 <= y + 17 && y1 >= y - 2 && z0 <= z + 16 && z1 >= z - 1
}

// Only the first visible TESR of a type submits the section. No deferred drawing
// after the shader pass, no tile or world references in compiled geometry.
object SectionModels : ModelUpdates() {
    private class Batch {
        var list = 0
        var dirty = true
        var frame = -1L
        fun release() {
            if (list != 0) UtilsClient.glDeleteListsSafe(list)
            list = 0
        }
    }

    private val sections = HashMap<ModelSection, MutableMap<Any, Batch>>()
    private var world = WeakReference<World>(null)
    private var frame = 0L
    private var hooked = false
    private val shadow by lazy {
        findShadowFlag { Class.forName(it, false, SectionModels::class.java.classLoader) }
    }

    @JvmStatic fun begin(next: World?) {
        frame++
        val old = world.get()
        if (old !== next) {
            old?.removeWorldAccess(this)
            clear()
            world = WeakReference(next)
            next?.addWorldAccess(this)
        }
        if (!hooked) {
            (Minecraft.getMinecraft().resourceManager as? IReloadableResourceManager)?.registerReloadListener { clear() }
            hooked = true
        }
        if (frame % 60L == 0L) {
            sections.values.removeAll { types ->
                types.values.removeAll {
                    (frame - it.frame > 120).also { stale -> if (stale) it.release() }
                }
                types.isEmpty()
            }
        }
    }

    fun clear() {
        sections.values.forEach { it.values.forEach(Batch::release) }
        sections.clear()
        FixedModels.clear()
    }

    fun changed(tile: TileEntity) {
        if (tile.worldObj === world.get()) markBlockForUpdate(tile.xCoord, tile.yCoord, tile.zCoord)
    }

    // A light flood can notify thousands of individual blocks. Only the section
    // containing that lightmap coordinate can have baked its value.
    override fun markBlockForRenderUpdate(x: Int, y: Int, z: Int) {
        if (sections.isEmpty()) return
        val types = sections[ModelSection(x and -16, y and -16, z and -16)] ?: return
        for (batch in types.values) batch.dirty = true
    }

    override fun markBlockRangeForRenderUpdate(a: Int, b: Int, c: Int, d: Int, e: Int, f: Int) {
        for ((key, types) in sections) if (key.affected(a,b,c,d,e,f)) {
            for (batch in types.values) batch.dirty = true
        }
    }

    // Called with modelview translated to the centre of the requesting block.
    internal fun draw(tile: TileEntity, type: Any, cable: ElectricalCableRender? = null): Boolean {
        val w = world.get() ?: return false
        if (tile.worldObj !== w || Minecraft.getMinecraft().gameSettings.anaglyph ||
            shadow?.getBoolean(null) == true) return false
        val key = ModelSection(tile.xCoord and -16, tile.yCoord and -16, tile.zCoord and -16)
        val batch = sections.getOrPut(key) { HashMap() }.getOrPut(type) { Batch() }
        if (batch.frame == frame) return true
        val oldX = OpenGlHelper.lastBrightnessX
        val oldY = OpenGlHelper.lastBrightnessY
        glPushMatrix()
        try {
            glTranslatef((key.x - tile.xCoord).toFloat(), (key.y - tile.yCoord).toFloat(), (key.z - tile.zCoord).toFloat())
            if (batch.dirty) {
                if (glGetInteger(GL_LIST_INDEX) != 0) return false
                if (batch.list == 0) batch.list = UtilsClient.glGenListsSafe()
                if (batch.list == 0) return false
                val members = w.getChunkFromBlockCoords(key.x, key.z).chunkTileEntityMap.values.toTypedArray()
                glNewList(batch.list, GL_COMPILE)
                try {
                    for (member in members) {
                        if (member !is TileEntity || member.isInvalid || member.yCoord and -16 != key.y) continue
                        if (member is TransparentNodeEntity) {
                            val render = member.elementRender ?: continue
                            if (render.transparentNodeDescriptor !== type) continue
                            positioned(member, key) {
                                when (render) {
                                    is FenceRender -> drawFenceParts(render.view, member, 0f)
                                    is WalkRender -> drawWalkParts(render.view, member)
                                }
                            }
                        } else if (member is SixNodeEntity && cable != null) {
                            for (r in member.elementRenderList) {
                                if (r !is ElectricalCableRender || r.sixNodeDescriptor !== type ||
                                    !straightCable(r.connectedSide.mask)) continue
                                positioned(member, key) {
                                    r.side.glRotateXnRef()
                                    glTranslatef(-.5f, 0f, 0f)
                                    Utils.setGlColorFromDye(r.getCableDry(LRDU.Left), 1f)
                                    r.glListDraw()
                                }
                            }
                        }
                    }
                } finally {
                    glEndList()
                }
                batch.dirty = false
                ElnProfiler.client.sample("sectionRebuilds", 1)
            }
            if (cable == null) {
                withModelColor({ gridTexture.glTextureId }) { glCallList(batch.list) }
            } else {
                UtilsClient.bindTexture(cable.getCableRender(LRDU.Left)?.cableTexture ?: return false)
                glCallList(batch.list)
                UtilsClient.glDefaultColor()
            }
            if (ElnProfiler.client.advanced) AdvancedRender.listCall()
            batch.frame = frame
            ElnProfiler.client.sample("sectionDraws", 1)
            return true
        } finally {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, oldX, oldY)
            glPopMatrix()
        }
    }

    private inline fun positioned(tile: TileEntity, section: ModelSection, emit: () -> Unit) {
        val light = tile.worldObj.getLightBrightnessForSkyBlocks(tile.xCoord, tile.yCoord, tile.zCoord, 0)
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
            (light and 65535).toFloat(), (light ushr 16).toFloat())
        glPushMatrix()
        try {
            glTranslatef((tile.xCoord - section.x).toFloat(), (tile.yCoord - section.y).toFloat(),
                (tile.zCoord - section.z).toFloat())
            emit()
        } finally {
            glPopMatrix()
        }
    }
}
