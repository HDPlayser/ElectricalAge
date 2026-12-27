package mods.eln.shade

import java.lang.reflect.Field

internal object ShadeShadowPass {
    // OptiFine E7 bundles ShadersMod under a different package than the standalone mod.
    private val flag = findShadowFlag { Class.forName(it, false, ShadeShadowPass::class.java.classLoader) }

    fun active(): Boolean = flag?.getBoolean(null) == true
}

internal fun needsShadowBounds(kind: Int, drop: Double) = drop > 0.0 && (kind == 2 || kind == AWNING)

internal fun findShadowFlag(load: (String) -> Class<*>): Field? {
    for (name in listOf("shadersmod.client.Shaders", "shadersmodcore.client.Shaders")) {
        try {
            val field = load(name).getField("isShadowPass")
            if (field.type == Boolean::class.javaPrimitiveType && java.lang.reflect.Modifier.isStatic(field.modifiers)) {
                return field
            }
        } catch (_: ReflectiveOperationException) {
            // Optional shader implementation is absent or has a different API.
        } catch (_: LinkageError) {
            // A shader implementation may have missing optional dependencies.
        }
    }
    return null
}
