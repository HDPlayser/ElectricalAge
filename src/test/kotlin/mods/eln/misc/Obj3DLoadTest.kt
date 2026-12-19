package mods.eln.misc

import mods.eln.disableLog4jJmx
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Obj3DLoadTest {
    @Test
    fun buckBoostSocketsFaceOppositeSidesAndExtendBeyondTheCase() {
        disableLog4jJmx()
        val obj = Obj3D()
        assertTrue(obj.loadFile("transformator/buckboostports.obj"))
        for ((name, direction) in listOf("signal" to -1f, "thermal" to 1f)) {
            val group = assertNotNull(obj.getPart(name)).faceGroup.single()
            assertEquals("eln:model/transformator/onewayboostbuckvdcdc.png", group.textureResource.toString())
            val vertices = group.face.flatMap { it.vertex.asList() }
            assertTrue(vertices.all { it.x * direction in 0f..0.5f && it.y in -0.5f..0f })
            assertTrue(vertices.any { it.x * direction > 0.4f })
            val halfWidth = if (name == "thermal") 2f / 16 else 0.475f / 16
            assertTrue(vertices.minOf { it.z } < -halfWidth && vertices.maxOf { it.z } > halfWidth)
        }
    }

    @Test
    fun loadStreetLightReadsMtlAndTxtProperties() {
        disableLog4jJmx()
        val obj = Obj3D()

        assertTrue(obj.loadFile("StreetLight/StreetLight.obj"))

        val socket = obj.getPart("socket")
        assertNotNull(socket)
        assertTrue(socket.faceGroup.isNotEmpty())
        val fg = socket.faceGroup.first()
        assertNotNull(fg.textureResource)
        assertTrue(fg.textureResource.toString().contains("eln:model/StreetLight/StreetLight_on.png"))
        assertEquals("noLampDraw", obj.getString("type"))
        assertEquals("enable", obj.getString("cable"))
        assertTrue(obj.xDim > 0f)
        assertTrue(obj.dimMaxInv > 0f)
    }

    @Test
    fun loadMqttSignalControllerAppliesTxtOriginsAndFloats() {
        disableLog4jJmx()
        val obj = Obj3D()

        assertTrue(obj.loadFile("MqttSignalController/MqttSignalController.obj"))

        val door = obj.getPart("door")
        assertNotNull(door)
        assertEquals(0.3125f, door.ox)
        assertEquals(0.0f, door.oy)
        assertEquals(0.3125f, door.oz)
        assertEquals(90f, door.getFloat("alphaOff"))
    }
}
