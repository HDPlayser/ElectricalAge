package mods.eln.misc

import net.minecraft.client.renderer.OpenGlHelper
import net.minecraft.util.ResourceLocation
import org.lwjgl.opengl.GL11.*

private val whiteTexture = ResourceLocation("eln", "sprites/white.png")

// Block shaders may sample the diffuse texture even when fixed-function texturing is disabled.
internal inline fun withModelColor(draw: () -> Unit) {
    glPushAttrib(GL_ENABLE_BIT or GL_CURRENT_BIT or GL_TEXTURE_BIT)
    glPushMatrix()
    try {
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit)
        glEnable(GL_TEXTURE_2D)
        UtilsClient.bindTexture(whiteTexture)
        glTexCoord2f(0.5f, 0.5f)
        draw()
    } finally {
        glPopMatrix()
        glPopAttrib()
    }
}
