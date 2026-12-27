package mods.eln.shade

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShadeShadowPassTest {
    class ShaderStub {
        companion object {
            @JvmField var isShadowPass = false
        }
    }

    @Test fun extendedAwningUsesShadowBoundsAndLongerRange() {
        val tile = ShadeTile()
        val normal = tile.maxRenderDistanceSquared
        tile.kind = AWNING
        assertFalse(needsShadowBounds(tile.kind, tile.drop))
        assertTrue(tile.maxRenderDistanceSquared == normal)
        tile.drop = .05
        assertTrue(needsShadowBounds(tile.kind, tile.drop))
        assertTrue(tile.maxRenderDistanceSquared == 256.0 * 256.0)
        tile.kind = 2
        assertTrue(needsShadowBounds(tile.kind, tile.drop))
        assertTrue(tile.maxRenderDistanceSquared == normal)
        assertFalse(needsShadowBounds(1, tile.drop))
    }

    @Test fun noShaders() {
        assertNull(findShadowFlag { throw ClassNotFoundException(it) })
    }

    @Test fun readsLivePassForBothShaderPackages() {
        for (name in listOf("shadersmod.client.Shaders", "shadersmodcore.client.Shaders")) {
            val flag = assertNotNull(findShadowFlag {
                if (it != name) throw ClassNotFoundException(it)
                ShaderStub::class.java
            })
            assertFalse(flag.getBoolean(null))
            try {
                ShaderStub.isShadowPass = true
                assertTrue(flag.getBoolean(null))
            } finally {
                ShaderStub.isShadowPass = false
            }
        }
    }
}
