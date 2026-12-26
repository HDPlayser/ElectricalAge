package mods.eln.misc

import net.minecraft.client.renderer.OpenGlHelper
import org.lwjgl.opengl.GL11.*

// KUDA-ELN recognizes this near-full lightmap pair as an emissive surface.
internal inline fun lampSurface(on: Boolean, tint: Int? = null, draw: () -> Unit) {
    if (!on) return draw()
    val x = OpenGlHelper.lastBrightnessX
    val y = OpenGlHelper.lastBrightnessY
    if (tint != null) glPushAttrib(GL_CURRENT_BIT)
    val lit = glIsEnabled(GL_LIGHTING)
    glDisable(GL_LIGHTING)
    try {
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 239f, 238f)
        if (tint != null) glColor3f((tint shr 16) / 255f, (tint shr 8 and 255) / 255f, (tint and 255) / 255f)
        draw()
    } finally {
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, x, y)
        if (lit) glEnable(GL_LIGHTING)
        if (tint != null) glPopAttrib()
    }
}
