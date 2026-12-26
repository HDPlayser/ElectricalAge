package mods.eln.client

import kotlin.test.*

class SectionModelsTest {
    @Test fun onlyOppositePairsAreBatched() {
        assertEquals(listOf(3, 12), (0..15).filter(::straightCable))
    }

    @Test fun updatesIncludeCornersAndVerticalDependencies() {
        val section = ModelSection(-16, 16, 0)
        assertTrue(section.affected(-17, 14, -1, -17, 14, -1))
        assertTrue(section.affected(0, 33, 16, 0, 33, 16))
        assertTrue(section.affected(-32, 0, -16, 32, 255, 32))
        assertFalse(section.affected(1, 16, 0, 15, 31, 15))
        assertFalse(section.affected(-16, 34, 0, -1, 48, 15))
        assertFalse(section.affected(-16, 16, -16, -1, 31, -2))
    }
}
