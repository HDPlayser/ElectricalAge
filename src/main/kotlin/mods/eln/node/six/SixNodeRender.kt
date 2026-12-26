package mods.eln.node.six

import mods.eln.misc.Direction.Companion.fromInt
import mods.eln.misc.UtilsClient.glDefaultColor
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer
import net.minecraft.tileentity.TileEntity
import org.lwjgl.opengl.GL11

class SixNodeRender : TileEntitySpecialRenderer() {
    override fun renderTileEntityAt(entity: TileEntity, x: Double, y: Double, z: Double, var8: Float) {
        if (!mods.eln.client.RenderChunks.ready(entity)) return
        Minecraft.getMinecraft().mcProfiler.startSection("SixNode")
        val tileEntity = entity as SixNodeEntity
        GL11.glPushMatrix()
        GL11.glTranslatef(x.toFloat() + .5f, y.toFloat() + .5f, z.toFloat() + .5f)
        for ((idx, render) in tileEntity.elementRenderList.withIndex()) {
            if (render != null) {
                val profile = mods.eln.ElnProfiler.client
                if (profile.advanced) mods.eln.client.AdvancedRender.beginDraw()
                val start = if (profile.active) System.nanoTime() else 0L
                if (render !is mods.eln.sixnode.electricalcable.ElectricalCableRender ||
                    !mods.eln.client.straightCable(render.connectedSide.mask) ||
                    !mods.eln.client.SectionModels.draw(tileEntity, render.sixNodeDescriptor, render)) {
                    glDefaultColor()
                    GL11.glPushMatrix()
                    fromInt(idx)!!.glRotateXnRef()
                    GL11.glTranslatef(-0.5f, 0f, 0f)
                    render.draw()
                    GL11.glPopMatrix()
                }
                if (profile.active) {
                    val elapsed = System.nanoTime() - start
                    val desc = render.sixNodeDescriptor
                    if (profile.advanced) mods.eln.client.AdvancedRender.draw("six", tileEntity.elementRenderIdList[idx].toInt(), elapsed)
                    profile.recordDraw(desc, "six", tileEntity.elementRenderIdList[idx].toInt(), desc.name, render, elapsed)
                }
            }
        }
        GL11.glPopMatrix()
        Minecraft.getMinecraft().mcProfiler.endSection()
    }
}
