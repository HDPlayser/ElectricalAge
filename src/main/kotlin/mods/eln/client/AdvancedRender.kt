package mods.eln.client

import mods.eln.ElnProfiler
import mods.eln.shade.findShadowFlag
import org.lwjgl.opengl.GL15
import org.lwjgl.opengl.GL33
import org.lwjgl.opengl.GLContext

object AdvancedRender {
    private val profile = ElnProfiler.client
    private val shadow by lazy {
        findShadowFlag { Class.forName(it, false, AdvancedRender::class.java.classLoader) }
    }
    private var lists = 0L
    @JvmStatic fun listCall() { lists++ }
    fun beginDraw() { lists = 0 }
    fun draw(family: String, id: Int, ns: Long) {
        val pass = when (shadow?.getBoolean(null)) {
            true -> "shadow"
            false -> "main"
            null -> "unknown"
        }
        profile.sample("$family.$id.$pass.drawNs", ns)
        profile.sample("$family.$id.$pass.modelLists", lists)
    }

    // Timestamp pairs avoid conflicting with elapsed queries from other mods.
    private val ids = IntArray(16)
    private var head = 0
    private var pending = 0
    private var current = -1
    private var disabled = false
    @JvmStatic fun begin() {
        if (!profile.advanced) {
            if (ids[0] != 0) {
                for (id in ids) if (id != 0) GL15.glDeleteQueries(id)
                ids.fill(0)
                pending = 0
                head = 0
            }
            current = -1
            return
        }
        if (disabled || !GLContext.getCapabilities().OpenGL33) {
            profile.sample("gpuUnavailable", 1)
            return
        }
        try {
            if (ids[0] == 0) for (i in ids.indices) ids[i] = GL15.glGenQueries()
            while (pending > 0) {
                val end = ids[head + 1]
                if (GL15.glGetQueryObjecti(end, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) break
                val elapsed = GL33.glGetQueryObjectui64(end, GL15.GL_QUERY_RESULT) -
                    GL33.glGetQueryObjectui64(ids[head], GL15.GL_QUERY_RESULT)
                if (elapsed >= 0) profile.sample("gpuRenderSpanNs", elapsed)
                head = (head + 2) % ids.size
                pending--
            }
            if (pending * 2 == ids.size) {
                profile.sample("gpuSkipped", 1)
                return
            }
            current = (head + pending * 2) % ids.size
            GL33.glQueryCounter(ids[current], GL33.GL_TIMESTAMP)
        } catch (_: RuntimeException) {
            current = -1
            disabled = true
        }
    }

    @JvmStatic fun end() {
        if (current < 0) return
        try {
            GL33.glQueryCounter(ids[current + 1], GL33.GL_TIMESTAMP)
            pending++
        } catch (_: RuntimeException) {
            disabled = true
        } finally {
            current = -1
        }
    }
}
