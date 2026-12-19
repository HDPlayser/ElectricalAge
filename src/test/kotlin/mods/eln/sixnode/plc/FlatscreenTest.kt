package mods.eln.sixnode.plc

import mods.eln.misc.Coordinate
import mods.eln.misc.Direction
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.DataInputStream
import kotlin.test.*

class FlatscreenTest {
    private val pins = DoubleArray(CHANNELS)

    @Test fun onlyExplicitRenderCommitsMutableObjects() {
        val program = PlcProgram("""
            const ctx = new MonitorContext(A, 64);
            const bar = ctx.AddRectFilled(0, 0, 120, 25, "#101820");
            const label = ctx.AddText(1, 2, 16, "#FFFFFF");
            label.Text("25 °C");
            renderMonitor(A, ctx);
            label.Text("80 °C");
            label.Color("FF8800");
            bar.Size(200, 30);
            after(2) { renderMonitor(A, ctx); }
        """.trimIndent())
        program.scan(pins)
        val old = program.monitorFrames.getValue(0)
        assertEquals("25 °C", old.drawings.last().text)
        program.scan(pins)
        val frame = program.monitorFrames.getValue(0)
        assertEquals(120, old.drawings.first().endX)
        assertEquals(200, frame.drawings.first().endX)
        assertEquals("80 °C", frame.drawings.last().text)
        assertEquals(0xff8800, frame.drawings.last().color)
        assertEquals(frame.copy(ids = emptyList()), decodeFrame(frame.encode()))
        assertEquals(1, frame.forPanel(2, 0)!!.drawings.size)
        assertNull(frame.forPanel(4, 0))
    }

    @Test fun dimensionsSurviveDisconnectAndAdaptOnReconnect() {
        val program = PlcProgram("""
            const ctx = new MonitorContext(B, 64);
            tick {
                digital(A, ctx.Connected);
                analog(B, ctx.Width / 512);
                analog(C, ctx.Height / 512);
                analog(D, (ctx.WidthBlocks + ctx.HeightBlocks) / 16);
                renderMonitor(B, ctx);
            }
        """.trimIndent())
        assertEquals(0.0, program.scan(pins)[16])
        val first = program.scan(pins, monitors = mapOf(1 to ScreenSize(4, 3)))
        assertEquals(1.0, first[0])
        assertEquals(0.5, first[16])
        assertEquals(0.375, first[32])
        assertEquals(7.0 / 16, first[48])
        val disconnected = program.scan(pins)
        assertEquals(0.0, disconnected[0])
        assertEquals(0.5, disconnected[16])
        assertEquals(1.0, program.scan(pins, monitors = mapOf(1 to ScreenSize(8, 3)))[16])
    }

    @Test fun editHideAndRemovePrimitives() {
        val program = PlcProgram("""
            const c = new MonitorContext(D, 32);
            const line = c.AddLine(0, 0, 1, 2, "#00ff00");
            const rect = c.AddRect(0, 0, 20, 20, "#ff0000", 1);
            line.Points(1, 2, 3, 4);
            line.Thickness(3);
            rect.Position(5, 6);
            rect.Border(2);
            line.Visible(false);
            renderMonitor(D, c);
            after(2) { line.Visible(true); rect.Remove(); renderMonitor(D, c); }
        """.trimIndent())
        program.scan(pins)
        val rect = program.monitorFrames.getValue(3).drawings.single()
        assertEquals(25, rect.endX)
        assertEquals(2, rect.thickness)
        program.scan(pins)
        assertEquals(Drawing(Primitive.Line, 1, 2, 3, 4, 0x00ff00, 3), program.monitorFrames.getValue(3).drawings.single())
    }

    @Test fun expandRepairAndShrink() {
        val area = Area(0, 0, 3, 2)
        val cells = (0..3).flatMap { x -> (0..2).map { Cell(x, it) } }.toMutableSet()
        cells.add(Cell(4, 1))
        assertEquals(area, Area.resolve(cells, area))
        cells.addAll(listOf(Cell(4, 0), Cell(4, 2)))
        val expanded = Area.resolve(cells, area)!!
        assertEquals(ScreenSize(5, 3), expanded.size)
        assertEquals(expanded, Area.resolve(cells - Cell(1, 1), expanded))
        assertEquals(area, Area.resolve(cells.filter { it.x < 4 }.toSet(), expanded))
    }

    @Test fun timerUsesMostRecentSizeAndFormatsNumbers() {
        val program = PlcProgram("""
            const ctx = new MonitorContext(C, 16);
            const label = ctx.AddText(0, 0, 8, "#FFFFFF");
            setInterval(() => {
                label.Text("Width " + ctx.Width + " px");
                renderMonitor(C, ctx);
            }, 50);
        """.trimIndent())
        program.scan(pins)
        program.scan(pins, monitors = mapOf(2 to ScreenSize(5, 3)))
        assertEquals("Width 80.0 px", program.monitorFrames.getValue(2).drawings.single().text)
    }

    @Test fun editorSuggestsMembersByObjectKind() {
        val context = "const ctx = new MonitorContext(A, 64); ctx."
        assertTrue(PlcCompletion(context, context.length).choices.any { it.name == "AddText" })
        val line = "const l = ctx.AddLine(0,0,1,1,0); l."
        val names = PlcCompletion(line, line.length).choices.map { it.name }
        assertTrue("Points" in names && "Text" !in names)
    }

    @Test fun conflictingSourcesAndRepairsUseLastCommittedImage() {
        val first = ScreenPanel()
        val second = ScreenPanel()
        val wall = Wall(mapOf(Cell(0, 0) to first, Cell(1, 0) to second), Area(0, 0, 1, 0))
        first.wall = wall
        second.wall = wall
        val a = ScreenInput()
        val b = ScreenInput()
        val image = MonitorFrame(64, listOf(Drawing(Primitive.RectFilled, 0, 0, 128, 64, 0xff00, 1)))
        a.connect(first, image)
        wall.update()
        assertEquals(image, second.image)
        b.connect(second, null)
        wall.update()
        assertTrue(first.conflict && second.conflict)
        assertNull(first.image)
        val newer = image.copy(scale = 32)
        a.connect(first, newer)
        b.connect(null, null)
        wall.update()
        assertFalse(second.conflict)
        assertEquals(newer, second.image)
        val replacement = ScreenPanel()
        val repaired = Wall(mapOf(Cell(0, 0) to first, Cell(1, 0) to replacement), wall.bounds)
        first.wall = repaired
        replacement.wall = repaired
        repaired.update()
        assertEquals(newer, replacement.image)
        assertEquals(1, replacement.column)
        a.connect(null, null)
        repaired.update()
        assertNull(replacement.image)
    }

    @Test fun documentedMeterExample() {
        val source = java.io.File("docs/flatscreen.md").readText().substringAfter("```javascript").substringBefore("```")
        val program = PlcProgram(source)
        pins[16] = 0.75
        repeat(6) { program.scan(pins, monitors = mapOf(0 to ScreenSize(4, 3))) }
        val frame = program.monitorFrames.getValue(0)
        assertEquals(192, frame.drawings.first().endX)
        assertEquals("75.0 %", frame.drawings.last().text)
    }

    @Test fun mountedPanelsJoinAndReplicateTheirOwnViewport() {
        val panels = List(4) { ScreenPanel() }
        val coords = List(4) { Coordinate(it % 2, 20 - it / 2, 0, 0) }
        try {
            panels.forEachIndexed { index, tile -> tile.update(coords[index], Direction.ZP) }
            val image = MonitorFrame(64, listOf(Drawing(Primitive.RectFilled, 70, 70, 90, 90, 123, 1)))
            ScreenInput().connect(panels.first(), image)
            panels.first().update(coords.first(), Direction.ZP)
            assertNull(panels.first().image)
            val bytes = ByteArrayOutputStream()
            panels.last().write(DataOutputStream(bytes))
            val client = ScreenPanel()
            client.read(DataInputStream(bytes.toByteArray().inputStream()))
            assertEquals(ScreenSize(2, 2), client.size)
            assertEquals(1, client.column)
            assertEquals(1, client.row)
            assertEquals(image, client.image)
        } finally {
            panels.forEach { it.detach() }
        }
    }

    @Test fun onlyOutsideEdgesKeepTheIndustrialBezel() {
        val size = ScreenSize(3, 3)
        assertFalse(PanelEdges(1, 1, size).hasFrame)
        for (i in 0..2) {
            val left = PanelEdges(0, i, size)
            val right = PanelEdges(2, i, size)
            val top = PanelEdges(i, 0, size)
            val bottom = PanelEdges(i, 2, size)
            assertTrue(left.glassLeft > 0 && left.glassRight > 1)
            assertTrue(right.glassRight < 1 && right.glassLeft < 0)
            assertTrue(top.glassTop > 0 && top.glassBottom > 1)
            assertTrue(bottom.glassBottom < 1 && bottom.glassTop < 0)
        }
        val single = PanelEdges(0, 0, ScreenSize(1, 1))
        assertEquals(single.left, single.glassLeft)
        assertEquals(single.right, single.glassRight)
        assertEquals(single.top, single.glassTop)
        assertEquals(single.bottom, single.glassBottom)
    }

    @Test fun rightClickDispatchesToTopListenerOnRenderedFrame() {
        val program = PlcProgram("""
            const ctx = new MonitorContext(A, 64);
            const button = ctx.AddRectFilled(60, 60, 130, 130, "#FFFFFF");
            const label = ctx.AddText(90, 90, 14, "#FFFFFF");
            label.Text("OK");
            let count = 0;
            button.OnClick((x, y) => {
                count = count + 1;
                log(x, y, count);
                button.Color("#00FF00");
                renderMonitor(A, ctx);
            });
            renderMonitor(A, ctx);
            button.Position(0, 0);
        """.trimIndent())
        program.scan(pins)
        val frame = program.monitorFrames.getValue(0)
        val panel = ScreenPanel()
        panel.display(1, 1, ScreenSize(3, 3), false, frame)
        val event = assertNotNull(frame.hit(panel, 0.5, 0.5))
        assertEquals(listOf("label", "button"), event.targets)
        program.scan(pins, events = listOf(event))
        assertEquals("96.0 96.0 1.0", program.logSnapshot.single())
        val newFrame = program.monitorFrames.getValue(0)
        assertEquals(0x00ff00, newFrame.drawings.first().color)
        assertEquals(listOf("label"), newFrame.hit(panel, 0.5, 0.5)?.targets)
        program.scan(pins)
        assertEquals(1, program.logSnapshot.size)
    }

    @Test fun clicksRespectTheVisibleStrokeAndConnection() {
        val line = Drawing(Primitive.Line, 0, 0, 64, 64, 0, 2)
        assertTrue(line.contains(30.0, 31.0))
        assertFalse(line.contains(30.0, 33.0))
        val outline = line.copy(type = Primitive.Rect)
        assertFalse(outline.contains(32.0, 32.0))
        assertTrue(outline.contains(1.0, 32.0))
        assertFalse(outline.copy(visible = false).contains(1.0, 32.0))
        val tile = ScreenPanel()
        val wall = Wall(mapOf(Cell(0, 0) to tile), Area(0, 0, 0, 0))
        tile.wall = wall
        val clicks = mutableListOf<ScreenClick>()
        val source = ScreenInput { clicks.add(it) }
        val frame = MonitorFrame(64, listOf(line), listOf("line"))
        source.connect(tile, frame)
        wall.update()
        assertFalse(wall.click(tile, 0.01, 0.01))
        assertTrue(wall.click(tile, 0.5, 0.445))
        ScreenInput().connect(tile, frame)
        wall.update()
        assertFalse(wall.click(tile, 0.5, 0.445))
        assertEquals(1, clicks.size)
    }

    @Test fun allObjectKindsSupportNamedAndInlineClickHandlers() {
        val program = PlcProgram("""
            const c = new MonitorContext(B, 64);
            const text = c.AddText(0, 0, 12, 0);
            const line = c.AddLine(0, 0, 32, 32, 0, 2);
            const border = c.AddRect(0, 0, 32, 32, 0, 2);
            function pressed() { log("line"); }
            text.OnClick(() => { log("text"); });
            line.OnClick(pressed);
            border.OnClick(() => { log("border"); });
        """.trimIndent())
        program.scan(pins, events = listOf(ScreenClick(listOf("text", "line"), 0, 0),
            ScreenClick(listOf("line"), 0, 0), ScreenClick(listOf("border"), 0, 0)))
        assertEquals(listOf("text", "line", "border"), program.logSnapshot)
    }

    @Test fun tankDemoFillsPausesDrainsAndResets() {
        val program = PlcProgram(java.io.File("docs/flatscreen-demo.js").readText())
        fun frame() = program.monitorFrames.getValue(0)
        fun label(id: String) = frame().let { it.drawings[it.ids.indexOf(id)].text }
        fun click(x: Int, y: Int) {
            val tile = ScreenPanel()
            tile.display(x / 64, y / 64, ScreenSize(3, 3), false, frame())
            val edges = PanelEdges(tile.column, tile.row, tile.size)
            val event = frame().hit(tile, edges.left + (x % 64 + 0.5) / 64 * (edges.right - edges.left),
                edges.top + (y % 64 + 0.5) / 64 * (edges.bottom - edges.top))
            program.scan(pins, events = listOf(assertNotNull(event)))
        }
        repeat(101) { program.scan(pins) }
        assertEquals("ZIEL ERREICHT", label("status"))
        click(40, 166)
        click(45, 118)
        repeat(10) { program.scan(pins) }
        assertEquals("80.0 %", label("actual"))
        assertEquals("20.0 %", label("goal"))
        click(40, 166)
        assertEquals("ABLASSEN", label("status"))
        repeat(120) { program.scan(pins) }
        assertEquals("20.0 %", label("actual"))
        click(130, 166)
        assertEquals("80.0 %", label("goal"))
        assertEquals("FUELLEN", label("status"))
    }

    @Test fun documentedButtonSwitchesOutputAndRepaintsThroughLabel() {
        val source = java.io.File("docs/flatscreen.md").readText()
            .substringAfter("## Rechtsklick").substringAfter("```javascript").substringBefore("```")
        val program = PlcProgram(source)
        assertEquals(0.0, program.scan(pins)[16])
        val tile = ScreenPanel()
        val frame = program.monitorFrames.getValue(0)
        tile.display(1, 1, ScreenSize(3, 3), false, frame)
        val click = assertNotNull(frame.hit(tile, 0.25, 0.5))
        assertEquals(listOf("label", "button"), click.targets)
        assertEquals(1.0, program.scan(pins, events = listOf(click))[16])
        assertEquals("EIN", program.monitorFrames.getValue(0).drawings.last().text)
        assertEquals(0.0, program.scan(pins, events = listOf(click))[16])
        assertEquals("AUS", program.monitorFrames.getValue(0).drawings.last().text)
    }
}
