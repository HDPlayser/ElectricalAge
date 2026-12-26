package mods.eln.client

import mods.eln.misc.UtilsClient
import org.lwjgl.opengl.GL11.*

/** Warm up OBJ display lists and lazy textures before recording a composite list. */
internal object FixedModels {
    private val cache = LinkedHashMap<Any, Int>(64, .75f, true)

    fun draw(key: Any, emit: () -> Unit) {
        val existing = cache[key]
        if (existing != null && existing != 0) {
            if (mods.eln.ElnProfiler.client.advanced) AdvancedRender.listCall()
            glCallList(existing)
            return
        }
        if (glGetInteger(GL_LIST_INDEX) != 0) return emit()
        if (existing == null) {
            emit()
            if (cache.size >= 128) {
                val first = cache.entries.first()
                if (first.value != 0) UtilsClient.glDeleteListsSafe(first.value)
                cache.remove(first.key)
            }
            cache[key] = 0
            return
        }
        val id = UtilsClient.glGenListsSafe()
        if (id == 0) return emit()
        glNewList(id, GL_COMPILE)
        try {
            emit()
        } finally {
            glEndList()
        }
        cache[key] = id
        glCallList(id)
    }

    fun clear() {
        for (id in cache.values) if (id != 0) UtilsClient.glDeleteListsSafe(id)
        cache.clear()
    }
}
