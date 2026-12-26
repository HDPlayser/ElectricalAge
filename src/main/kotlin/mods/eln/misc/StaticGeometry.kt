package mods.eln.misc

import org.lwjgl.opengl.GL11.*

/** Render-thread only. Keep textures, lightmap values and world state outside the list. */
internal class StaticGeometry(private val emit: () -> Unit) {
    private var list = 0

    fun draw() {
        if (list == 0) {
            // Inventory renderers may already be compiling their own list.
            if (glGetInteger(GL_LIST_INDEX) != 0) return emit()
            val id = UtilsClient.glGenListsSafe()
            if (id == 0) return emit()
            glNewList(id, GL_COMPILE)
            try {
                emit()
            } finally {
                glEndList()
            }
            list = id
            compiled.add(this)
        }
        if (mods.eln.ElnProfiler.client.advanced) mods.eln.client.AdvancedRender.listCall()
        glCallList(list)
    }

    companion object {
        private val compiled = mutableListOf<StaticGeometry>()

        fun invalidateAll() {
            compiled.forEach { it.list = 0 }
            compiled.clear()
        }
    }
}
