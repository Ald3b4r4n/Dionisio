package app.dionisio

import androidx.compose.ui.text.input.TextFieldValue
import app.dionisio.engine.BrushKind
import app.dionisio.engine.Depth
import app.dionisio.engine.Effect
import app.dionisio.engine.Look
import app.dionisio.engine.Resample
import app.dionisio.engine.ShapeKind
import app.dionisio.engine.readArgb
import app.dionisio.ui.AdjustPanel
import app.dionisio.ui.Clip
import app.dionisio.ui.Retouch
import app.dionisio.ui.Tab
import app.dionisio.ui.Tool
import java.awt.datatransfer.Clipboard
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Usa o aplicativo como uma pessoa: escolhe ferramentas e arrasta o ponteiro na tela real. */
class UseTest {
    private val s = Stage(1400, 900)
    private val ed = s.ed
    private val act get() = ed.actions
    private val tab: Tab get() = ed.tab!!

    private val white = 0xFFFFFFFF.toInt()
    private val red = 0xFFC8412F.toInt()
    private val blue = 0xFF2F5D78.toInt()

    init {
        val c = Clipboard("teste")
        s.ui { Clip.clipboard = { c } }
    }

    @AfterTest
    fun close() = s.close()

    private fun new(w: Int = 400, h: Int = 300, depth: Depth = Depth.EIGHT, color: Int? = white) {
        s.ui { ed.newDocument(w, h, depth, color, 96f) }
        s.settle()
        s.ui { ed.color1 = red; ed.color2 = white }
    }

    private fun tool(t: Tool, size: Int? = null) = s.ui { ed.chooseTool(t); size?.let { ed.size = it } }.also { s.settle(2) }
    private fun px(x: Int, y: Int) = s.ui { tab.state.flatten(Depth.EIGHT).use { it.readArgb()[y * tab.state.width + x] } }
    private fun all() = s.ui { tab.state.flatten(Depth.EIGHT).use { it.readArgb() } }
    private fun same(a: Int, b: Int, tol: Int = 3) = listOf(0, 8, 16, 24).all { kotlin.math.abs((a ushr it and 255) - (b ushr it and 255)) <= tol }
    private fun check(x: Int, y: Int, c: Int, tol: Int = 3) = px(x, y).let { assertTrue(same(it, c, tol), "($x, $y) = ${Integer.toHexString(it)}, esperado ${Integer.toHexString(c)}") }

    @Test
    fun paintEraseAndUndo() {
        new()
        val before = all()
        tool(Tool.BRUSH, 20)
        s.drag(50 to 50, 350 to 50)
        check(200, 50, red)
        check(200, 80, white)
        tool(Tool.ERASER, 30)
        s.drag(200 to 20, 200 to 80)
        check(200, 50, white)
        check(100, 50, red)
        tool(Tool.PENCIL, 1)
        s.drag(10.5f to 200.5f, 100.5f to 200.5f)
        check(50, 200, red)
        check(50, 202, white)
        s.ui { ed.color2 = blue }
        s.drag(10.5f to 220.5f, 100.5f to 220.5f, right = true)
        check(50, 220, blue)
        assertEquals(4, s.ui { tab.doc.history.size })
        s.ui { repeat(4) { act.undo() } }
        assertContentEquals(before, all())
        s.ui { repeat(4) { act.redo() } }
        check(50, 220, blue)
        s.ui { act.backTo(1) }
        check(200, 50, red)
        assertEquals(1, s.ui { tab.doc.history.size })
    }

    @Test
    fun everyBrushLeavesPaint() {
        for (d in Depth.entries) {
            new(400, 600, d)
            tool(Tool.BRUSH, 24)
            BrushKind.entries.forEachIndexed { i, b ->
                val before = all()
                s.ui { ed.brush = b }
                s.drag(40 to 30 + i * 55, 200 to 40 + i * 55, 360 to 30 + i * 55)
                val after = all()
                assertTrue(before.indices.count { before[it] != after[it] } > 1000, "$b em $d")
            }
        }
    }

    @Test
    fun fillWandAndPicker() {
        new()
        tool(Tool.SHAPE, 3)
        s.ui { ed.shape = ShapeKind.RECT; ed.color1 = 0xFF000000.toInt() }
        s.drag(100 to 80, 300 to 220)
        assertNotNull(s.ui { tab.floating })
        s.ui { act.commitAll(); ed.color1 = blue }
        tool(Tool.FILL)
        s.click(200, 150)
        check(200, 150, blue)
        check(50, 50, white)
        tool(Tool.WAND)
        s.click(200, 150)
        val b = s.ui { tab.selection!!.bounds }
        assertTrue(b.left in 100f..104f && b.right in 296f..300f, "$b")
        s.ui { act.deleteSelection() }
        check(200, 150, white)
        s.ui { act.undo(); act.deselect() }
        tool(Tool.PICKER)
        s.click(200, 150)
        assertEquals(blue, s.ui { ed.color1 })
    }

    @Test
    fun selectMoveCopyPaste() {
        new()
        tool(Tool.BRUSH, 40)
        s.drag(60 to 60, 70 to 60)
        tool(Tool.SELECT)
        s.drag(30 to 30, 100 to 90)
        s.drag(60 to 60, 260 to 160)
        assertNotNull(s.ui { tab.floating })
        s.ui { act.commitAll() }
        check(65, 60, white)
        check(265, 160, red)
        s.drag(230 to 130, 300 to 190)
        s.ui { act.copy(); act.deselect(); act.paste() }
        assertNotNull(s.ui { tab.floating })
        s.ui { act.commitAll() }
        val n = s.ui { ed.tabs.size }
        s.ui { act.paste(asNew = true) }
        assertEquals(n + 1, s.ui { ed.tabs.size })
        assertEquals(70 to 60, s.ui { tab.state.width to tab.state.height })
        s.ui { ed.transparentSelection = true; ed.color2 = white; act.selectAll(); act.lift(false) }
        assertEquals(0, s.ui { (tab.floating as app.dionisio.engine.ImageObject).image.readArgb()[0] })
    }

    @Test
    fun handlesResizeAndRotate() {
        new()
        tool(Tool.SHAPE, 4)
        s.ui { ed.shape = ShapeKind.OVAL }
        s.drag(100 to 100, 200 to 160)
        s.drag(200 to 160, 300 to 250)
        var box = s.ui { (tab.floating as app.dionisio.engine.Boxed).box }
        assertTrue(kotlin.math.abs(box.w - 200) < 3 && kotlin.math.abs(box.h - 150) < 3, "$box")
        s.ui { act.rotate(1) }
        box = s.ui { (tab.floating as app.dionisio.engine.Boxed).box }
        assertEquals(90f, box.angle)
        s.ui { act.cancelFloating() }
        assertNull(s.ui { tab.floating })
        assertEquals(0, s.ui { tab.doc.history.size })
    }

    @Test
    fun cropResizeAndCanvasDrag() {
        new()
        tool(Tool.CROP)
        s.drag(400 to 300, 300 to 200)
        s.ui { act.crop() }
        s.idle()
        assertEquals(300 to 200, s.ui { tab.state.width to tab.state.height })
        s.ui { act.resize(600, 400, Resample.BEST) }
        s.idle()
        assertEquals(600 to 400, s.ui { tab.state.width to tab.state.height })
        s.ui { act.rotate(1) }
        s.idle()
        assertEquals(400 to 600, s.ui { tab.state.width to tab.state.height })
        s.ui { act.transform(30f, 0f, 0f) }
        s.idle()
        assertEquals(646 to 720, s.ui { tab.state.width to tab.state.height })
        s.ui { repeat(4) { act.undo() } }
        assertEquals(400 to 300, s.ui { tab.state.width to tab.state.height })
        s.settle()
        tool(Tool.BRUSH)
        val z = s.ui { tab.zoom }
        s.drag(400 + 7 * s.scale / z to 300 + 7 * s.scale / z, 500 to 360)
        s.idle()
        assertEquals(500 to 360, s.ui { tab.state.width to tab.state.height })
    }

    @Test
    fun textIsWrittenWhereItWasTyped() {
        new()
        tool(Tool.TEXT)
        s.click(40, 60)
        s.settle()
        assertEquals(1, s.ui { ed.typing })
        s.ui { tab.text!!.value = TextFieldValue("Olá, Dionisio") }
        s.settle()
        s.ui { act.commitText() }
        s.settle()
        assertEquals(0, s.ui { ed.typing })
        val px = all()
        val hits = px.indices.filter { px[it] != white }
        assertTrue(hits.size > 200)
        assertTrue(hits.minOf { it % 400 } in 38..50 && hits.minOf { it / 400 } in 60..85, "${hits.minOf { it % 400 }}, ${hits.minOf { it / 400 }}")
        assertEquals(listOf("Texto"), s.ui { tab.doc.history })
    }

    @Test
    fun layersAndAdjustments() {
        new()
        s.ui { act.addLayer() }
        tool(Tool.BRUSH, 60)
        s.drag(100 to 100, 300 to 100)
        s.ui { act.layerOpacity(0.5f, true) }
        check(200, 100, 0xFFE4A097.toInt(), 4)
        tool(Tool.ERASER, 80)
        s.drag(200 to 60, 200 to 140)
        check(200, 100, white)
        s.ui { act.mergeDown() }
        assertEquals(1, s.ui { tab.state.layers.size })
        check(120, 100, 0xFFE4A097.toInt(), 4)
        s.ui { act.openAdjust(AdjustPanel.Looks); act.look(Look.INVERT, 1f) }
        Thread.sleep(300)
        s.settle()
        check(20, 250, 0xFF000000.toInt())
        s.ui { act.cancelAdjust() }
        check(20, 250, white)
        for (e in Effect.entries) {
            s.ui { act.openAdjust(AdjustPanel.Fx(e)) }
            s.settle()
            s.ui { act.effect(e, 0.5f) }
            Thread.sleep(200)
            s.ui { act.applyAdjust(e.label) }
            s.settle(20)
            assertNull(s.ui { act.adjust }, "$e")
            assertNull(s.ui { ed.dialog }, "$e")
        }
        assertEquals(Effect.entries.map { it.label }, s.ui { tab.doc.history.takeLast(Effect.entries.size) })
    }

    @Test
    fun cloneCoversCompletely() {
        new()
        tool(Tool.SHAPE, 2)
        s.ui { ed.shape = ShapeKind.RECT; ed.shapeStyle = ed.shapeStyle.copy(fill = app.dionisio.engine.FillKind.SOLID); ed.color1 = 0xFF000000.toInt(); ed.color2 = 0xFF000000.toInt() }
        s.drag(200 to 100, 230 to 130)
        s.ui { act.commitAll() }
        check(215, 115, 0xFF000000.toInt())
        tool(Tool.RETOUCH, 80)
        s.ui { ed.retouch = Retouch.CLONE; ed.cloneSource = org.jetbrains.skia.Point(80f, 220f); ed.cloneOffset = null }
        s.drag(190 to 115, 240 to 115)
        for (x in listOf(202, 215, 228)) check(x, 115, white, 8)
    }

    @Test
    fun retouchAndGradient() {
        new()
        tool(Tool.GRADIENT)
        s.ui { ed.color1 = 0xFF000000.toInt() }
        s.drag(0 to 150, 399 to 150)
        assertTrue((px(10, 150) and 255) < 20 && (px(390, 150) and 255) > 235)
        for (r in Retouch.entries) {
            tool(Tool.RETOUCH, 60)
            s.ui { ed.retouch = r; ed.cloneSource = org.jetbrains.skia.Point(40f, 100f); ed.cloneOffset = null }
            val before = all()
            s.drag(250 to 80 + r.ordinal * 28, 330 to 80 + r.ordinal * 28)
            s.idle()
            assertTrue(!before.contentEquals(all()), "$r")
        }
        tool(Tool.SHAPE, 4)
        for (k in ShapeKind.entries.filter { it != ShapeKind.POLYGON }) {
            s.ui { ed.shape = k }
            val before = all()
            s.drag(100 to 60, 220 to 200)
            s.ui { act.commitAll() }
            assertTrue(!before.contentEquals(all()), "$k")
            s.ui { act.undo() }
        }
        s.ui { ed.shape = ShapeKind.POLYGON }
        s.click(100, 60)
        s.click(220, 60)
        s.click(160, 200)
        s.ui { s.input.finishPolygon(tab) }
        assertNotNull(s.ui { tab.floating })
    }
}
