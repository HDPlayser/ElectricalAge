package mods.eln.client

import kotlin.test.*

class RenderChunksTest {
    @Test fun distanceUsesWholeChunksOnBothAxes() {
        assertTrue(withinRenderChunks(47, -32, 0, 15, 2))
        assertFalse(withinRenderChunks(48, 0, 15, 0, 2))
        assertFalse(withinRenderChunks(0, -33, 0, 0, 2))
        assertTrue(withinRenderChunks(-16, -1, -1, -16, 0))
        assertFalse(withinRenderChunks(0, -1, -1, -16, 0))
    }

    @Test fun sectionSlotsWrapAtNegativeCoordinatesAndAtGridEdges() {
        assertEquals(0, sectionIndex(15, 15, 15, 5, 16, 5))
        assertEquals(399, sectionIndex(-1, 255, -16, 5, 16, 5))
        assertEquals(399, sectionIndex(64, 240, 79, 5, 16, 5))
        assertEquals(-1, sectionIndex(0, 256, 0, 5, 16, 5))
        assertEquals(-1, sectionIndex(0, 0, 0, 0, 0, 0))
    }
}
