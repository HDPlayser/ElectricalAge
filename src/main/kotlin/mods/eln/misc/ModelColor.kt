package mods.eln.misc

import net.minecraft.client.renderer.OpenGlHelper
import net.minecraft.util.ResourceLocation
import org.lwjgl.opengl.GL11.*

private val whiteTexture = ResourceLocation("eln", "sprites/white.png")

// Block shaders may sample the diffuse texture even when fixed-function texturing is disabled.
internal inline fun withModelColor(noinline texture: (() -> Int)? = null, draw: () -> Unit) {
    glPushAttrib(GL_ENABLE_BIT or GL_CURRENT_BIT or GL_TEXTURE_BIT or if (texture != null) GL_COLOR_BUFFER_BIT else 0)
    glPushMatrix()
    try {
        OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit)
        glEnable(GL_TEXTURE_2D)
        if (texture == null) {
            UtilsClient.bindTexture(whiteTexture)
        } else {
            glBindTexture(GL_TEXTURE_2D, texture())
            glEnable(GL_ALPHA_TEST)
            glAlphaFunc(GL_GREATER, .35f)
        }
        glTexCoord2f(0.5f, 0.5f)
        draw()
    } finally {
        glPopMatrix()
        glPopAttrib()
    }
}
