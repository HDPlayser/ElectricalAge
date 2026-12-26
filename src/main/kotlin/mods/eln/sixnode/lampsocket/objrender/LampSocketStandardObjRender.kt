package mods.eln.sixnode.lampsocket.objrender

import mods.eln.misc.LRDU
import mods.eln.misc.Obj3D
import mods.eln.misc.Utils
import mods.eln.misc.UtilsClient
import mods.eln.sixnode.lampsocket.LampSocketDescriptor
import mods.eln.sixnode.lampsocket.LampSocketRender
import net.minecraftforge.client.IItemRenderer.ItemRenderType
import mods.eln.misc.lampSurface
import org.lwjgl.opengl.GL11

class LampSocketStandardObjRender(obj: Obj3D, val onOffModel: Boolean) : ILampSocketObjRender {

    private val socket = obj.getPart("socket")
    private val lampOn = obj.getPart("lampOn")
    private val lampOff = obj.getPart("lampOff")
    private val socketUnlightable = obj.getPart("socket_unlightable")
    private val socketLightable = obj.getPart("socket_lightable")
    private val lightAlphaPlane = obj.getPart("lightAlpha")
    private val lightAlphaPlaneNoDepth = obj.getPart("lightAlphaNoDepth")
    private val tOff = obj.getModelResourceLocation(obj.getString("tOff"))
    private val tOn = obj.getModelResourceLocation(obj.getString("tOn"))

    override fun draw(descriptor: LampSocketDescriptor, type: ItemRenderType, distanceToPlayer: Double) {
        if (type == ItemRenderType.INVENTORY) {
            if (descriptor.hasGhostGroup()) {
                GL11.glRotated(-90.0, 0.0, 0.0, 1.0) // Undo initial rotation
                GL11.glScaled(0.5, 0.5, 0.5)
                GL11.glRotated(90.0, 0.0, -1.0, 0.0)
                GL11.glTranslated(-1.5, 0.0, 0.0)
            }
        } else if (type == ItemRenderType.EQUIPPED_FIRST_PERSON) {
            if (descriptor.hasGhostGroup()) {
                GL11.glRotated(-90.0, 0.0, 0.0, 1.0) // Undo initial rotation
                GL11.glScaled(0.3, 0.3, 0.3)
                GL11.glRotated(90.0, 0.0, -1.0, 0.0)
                GL11.glTranslated(-0.5, 0.0, -1.0)
            }
        }

        draw(LRDU.Up, 0, true, LampSocketRender.DEFAULT_PAINT_COLOR, distanceToPlayer)
    }

    override fun draw(render: LampSocketRender, distanceToPlayer: Double) {
        val color = if (render.descriptor.paintable) render.paintColor else LampSocketRender.DEFAULT_PAINT_COLOR

        draw(render.front!!, render.lightValue, render.lampDescriptor != null, color, distanceToPlayer, render.surfaceTint)
    }

    fun draw(front: LRDU, light: Int, hasBulb: Boolean, color: Int, distanceToPlayer: Double, tint: Int? = null) {
        val on = if (tint != null) light > 0 else light >= LampSocketRender.MIN_LIGHT_ON_VALUE
        front.glRotateOnX()

        UtilsClient.disableCulling()
        Utils.setGlColorFromLamp(color)

        if (!onOffModel) {
            lampSurface(on && tint != null, tint) { socket?.draw() }
        } else {
            if (on) {
                UtilsClient.bindTexture(tOn)
            } else {
                UtilsClient.bindTexture(tOff)
            }

            if (socketUnlightable != null) socketUnlightable.drawNoBind()

            lampSurface(on, tint) {
                if (on) socketLightable?.drawNoBind()
                if (hasBulb) (if (on) lampOn else lampOff)?.draw()
                socket?.drawNoBind()
            }
        }

        UtilsClient.enableBlend()
        UtilsClient.disableLight()

        if (lightAlphaPlaneNoDepth != null) {
            // Beautiful effect, but overlay the whole render (i.e. through wall), so distance limited.
            val coefficient = /* 1.5 */ 2.0 - distanceToPlayer

            if (coefficient > 0.0) {
                UtilsClient.enableCulling()
                UtilsClient.disableDepthTest()

                GL11.glColor4d(1.0, 1.0, 1.0, light * 0.06667 * coefficient)
                lightAlphaPlaneNoDepth.draw()

                UtilsClient.enableDepthTest()
                UtilsClient.disableCulling()
            }
        }

        if (lightAlphaPlane != null) {
            GL11.glColor4d(1.0, 0.98, 0.92, light * 0.06667)
            lightAlphaPlane.draw()
        }

        UtilsClient.enableLight()
        UtilsClient.disableBlend()
        UtilsClient.enableCulling()
    }

}