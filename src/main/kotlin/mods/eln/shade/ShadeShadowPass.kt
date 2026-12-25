package mods.eln.shade

import cpw.mods.fml.common.Loader
import java.lang.reflect.Field

internal object ShadeShadowPass {
    // OptiFine E7 bundles ShadersMod under a different package than the standalone mod.
    private val flag = if (Loader.isModLoaded("FastCraft")) {
        findShadowFlag { Class.forName(it, false, ShadeShadowPass::class.java.classLoader) }
    } else null

    fun active(): Boolean = flag?.getBoolean(null) == true
}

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
