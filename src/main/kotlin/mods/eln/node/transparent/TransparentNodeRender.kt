package mods.eln.node.transparent

import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer
import net.minecraft.tileentity.TileEntity
import org.lwjgl.opengl.GL11

class TransparentNodeRender : TileEntitySpecialRenderer() {
    override fun renderTileEntityAt(entity: TileEntity, x: Double, y: Double, z: Double, var8: Float) {
        if (!mods.eln.client.RenderChunks.ready(entity)) return
        val tileEntity = entity as TransparentNodeEntity
        if (tileEntity.elementRender == null) return
        GL11.glPushMatrix()
        GL11.glTranslatef(x.toFloat() + .5f, y.toFloat() + .5f, z.toFloat() + .5f)
        val renderer = tileEntity.elementRender!!
        val profile = mods.eln.ElnProfiler.client
        if (profile.advanced) mods.eln.client.AdvancedRender.beginDraw()
        val start = if (profile.active) System.nanoTime() else 0L
        renderer.draw()
        if (profile.active) {
            val elapsed = System.nanoTime() - start
            profile.addTime(2, elapsed)
            if (renderer is mods.eln.mechanical.ShaftRender) profile.addTime(3, elapsed)
            val desc = renderer.transparentNodeDescriptor
            if (profile.advanced) mods.eln.client.AdvancedRender.draw("transparent", tileEntity.elementRenderId.toInt(), elapsed)
            profile.recordDraw(desc, "transparent", tileEntity.elementRenderId.toInt(), desc.name, renderer, elapsed)
        }
        GL11.glPopMatrix()
    }
}
