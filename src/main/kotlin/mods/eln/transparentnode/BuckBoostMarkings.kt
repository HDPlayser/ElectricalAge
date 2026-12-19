package mods.eln.transparentnode

import net.minecraft.client.renderer.texture.DynamicTexture
import org.lwjgl.opengl.GL11.*

// The transformer atlas shares UVs with the bottom and sides. Apply the two
// pixel markings only to the intended faces, without extruding the casing.
internal object BuckBoostMarkings {
    private val signal by lazy {
        pixels(
            "############",
            "#bbbbbbbbbb#",
            "#b........b#",
            "#b..wwww..b#",
            "#b..w..w..b#",
            "#bwww..wwwb#",
            "#b........b#",
            "#bbb####bbb#",
            "#bb#....#bb#",
            "####....####"
        )
    }
    private val thermal by lazy {
        pixels(
            "##################",
            "#cccccccccccccccc#",
            "#c..............c#",
            "#c...o...o...o..c#",
            "#c..o...o...o...c#",
            "#c..o...o...o...c#",
            "#c...o...o...o..c#",
            "#c...o...o...o..c#",
            "#c..o...o...o...c#",
            "#c..............c#",
            "#cccccccccccccccc#",
            "##################"
        )
    }

    private fun pixels(vararg rows: String): DynamicTexture {
        val texture = DynamicTexture(rows.first().length, rows.size)
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, pixel ->
                val rgb = when (pixel) {
                    '#' -> 0x343434
                    'b' -> 0x3483B7
                    'w' -> 0xE8F8FF
                    'c' -> 0xCB773F
                    'o' -> 0xFFB44F
                    else -> 0x171C21
                }
                texture.textureData[y * row.length + x] = rgb or 0xFF000000.toInt()
            }
        }
        texture.updateDynamicTexture()
        return texture
    }

    fun drawBase() = draw(false, 0f)
    fun drawCase(open: Float) = draw(true, open)

    private fun draw(cased: Boolean, open: Float) {
        glPushAttrib(GL_ENABLE_BIT or GL_POLYGON_BIT or GL_CURRENT_BIT or GL_TEXTURE_BIT)
        glEnable(GL_POLYGON_OFFSET_FILL)
        glPolygonOffset(-1f, -1f)
        glColor3f(1f, 1f, 1f)
        glBindTexture(GL_TEXTURE_2D, thermal.glTextureId)
        face(if (cased) .378348f else .25f, -.5f, -.1875f, -.15625f, .15625f, 0f, 1f)
        glBindTexture(GL_TEXTURE_2D, signal.glTextureId)
        if (!cased) {
            face(-.25f, -.5f, -.34375f, .09375f, -.09375f, 0f, 1f)
        } else {
            // Both door leaves share a mirrored UV island. Follow their OBJ pivots.
            for (leaf in 0..1) {
                val right = leaf == 1
                val x = if (right) -.37835f else -.38618f
                val z = if (right) .49915f else -.49296f
                glPushMatrix()
                glTranslatef(x, 0f, z)
                glRotatef(if (right) open * 90f else -open * 90f, 0f, 1f, 0f)
                glTranslatef(-x, 0f, -z)
                if (right) face(-.393227f, -.498f, -.34175f, .09375f, 0f, 0f, .5f)
                else face(-.393227f, -.498f, -.34175f, -.000451f, -.09375f, .5f, 1f)
                glPopMatrix()
            }
        }
        glPopAttrib()
    }

    private fun face(x: Float, bottom: Float, top: Float, z0: Float, z1: Float, u0: Float, u1: Float) {
        glBegin(GL_QUADS)
        glNormal3f(if (x < 0) -1f else 1f, 0f, 0f)
        glTexCoord2f(u0, 1f)
        glVertex3f(x, bottom, z0)
        glTexCoord2f(u0, 0f)
        glVertex3f(x, top, z0)
        glTexCoord2f(u1, 0f)
        glVertex3f(x, top, z1)
        glTexCoord2f(u1, 1f)
        glVertex3f(x, bottom, z1)
        glEnd()
    }
}
