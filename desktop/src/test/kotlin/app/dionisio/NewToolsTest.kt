package app.dionisio

import app.dionisio.engine.Effect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.input.TextFieldValue
import app.dionisio.capture.Stitch
import app.dionisio.codec.Codecs
import app.dionisio.codec.Cutout
import app.dionisio.codec.ImageFormat
import app.dionisio.codec.Project
import app.dionisio.codec.SaveOptions
import app.dionisio.engine.Adjust
import app.dionisio.engine.Depth
import app.dionisio.engine.DocState
import app.dionisio.engine.Document
import app.dionisio.engine.Geometry
import app.dionisio.engine.Look
import app.dionisio.engine.imageFromArgb
import app.dionisio.engine.readArgb
import app.dionisio.ui.AdjustPanel
import app.dionisio.ui.Retouch
import app.dionisio.ui.Tab
import app.dionisio.ui.Tool
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.Image
import org.jetbrains.skia.Point

/** Funções da versão 1.2, usadas na tela real com ponteiro simulado. */
class NewToolsTest {
    private val s = Stage(1500, 950)
    private val ed = s.ed
    private val act get() = ed.actions
    private val tab: Tab get() = ed.tab!!
    private val white = 0xFFFFFFFF.toInt()
    private val red = 0xFFC8412F.toInt()
    private val gray = 0xFF808080.toInt()

    @AfterTest
    fun close() = s.close()

    private fun new(w: Int = 400, h: Int = 300, color: Int = white, depth: Depth = Depth.EIGHT) {
        s.ui { ed.newDocument(w, h, depth, color, 96f) }
        s.settle()
        s.ui { ed.color1 = red; ed.color2 = white }
    }

    private fun open(img: Image) {
        s.ui { ed.add(Document.fromImage(img, Depth.EIGHT, "foto", true)) }
        s.settle()
    }

    private fun tool(t: Tool, size: Int? = null) = s.ui { ed.chooseTool(t); size?.let { ed.size = it } }.also { s.settle(2) }
    private fun all(st: DocState = tab.state) = s.ui { st.flatten(Depth.EIGHT).use { it.readArgb() } }
    private fun px(x: Int, y: Int) = all()[y * tab.state.width + x]
    private fun dist(a: Int, b: Int) = listOf(0, 8, 16).maxOf { abs((a ushr it and 255) - (b ushr it and 255)) }
    private fun check(x: Int, y: Int, c: Int, tol: Int = 4) = px(x, y).let { assertTrue(dist(it, c) <= tol, "($x, $y) = ${Integer.toHexString(it)}, esperado ${Integer.toHexString(c)}") }

    private fun type(x: Int, y: Int, text: String) {
        tool(Tool.TEXT)
        s.click(x, y)
        s.settle()
        s.ui { tab.text!!.value = TextFieldValue(text) }
        s.settle()
        s.ui { act.commitText() }
        s.settle()
    }

    // ---- Texto

    @Test
    fun textStaysEditable() {
        new()
        type(40, 40, "Olá mundo")
        val st = tab.state
        assertEquals(2, st.layers.size)
        assertEquals(0, st.active, "a pintura continua na imagem")
        val b = assertNotNull(st.layers[1].text)
        assertEquals("Olá mundo", b.text)
        val written = all()
        assertTrue(written.any { dist(it, red) < 20 })
        // Clicar e sair sem mudar nada não deixa rastro.
        s.click(b.x + 12, b.y + 12)
        s.settle()
        assertEquals("Olá mundo", s.ui { tab.text!!.value.text })
        assertTrue(all().none { dist(it, red) < 20 }, "a caixa de edição substitui o desenho")
        s.ui { act.commitText() }
        assertTrue(tab.state === st)
        assertContentEquals(written, all())
        // Troca a palavra, a cor e o tamanho.
        s.click(b.x + 12, b.y + 12)
        s.ui {
            ed.color1 = 0xFF2F5D78.toInt()
            ed.textStyle = ed.textStyle.copy(size = 48)
            tab.text!!.value = TextFieldValue("Tchau")
        }
        s.settle()
        s.ui { act.commitText() }
        assertEquals(2, tab.state.layers.size)
        tab.state.layers[1].text!!.let { assertEquals("Tchau" to 48f, it.text to it.size) }
        assertTrue(all().none { dist(it, red) < 20 })
        s.ui { act.undo() }
        assertContentEquals(written, all())
        // Desistir da edição traz o texto de volta.
        s.click(b.x + 12, b.y + 12)
        s.settle()
        s.ui { act.undo() }
        assertNull(tab.text)
        assertContentEquals(written, all())
        // Apagar todas as letras exclui o texto.
        s.click(b.x + 12, b.y + 12)
        s.ui { tab.text!!.value = TextFieldValue(" ") }
        s.ui { act.commitText() }
        assertEquals(1, tab.state.layers.size)
    }

    @Test
    fun textFollowsTheImage() {
        new()
        type(100, 80, "Preço")
        val b = tab.state.layers[1].text!!
        s.ui { act.resize(800, 600, app.dionisio.engine.Resample.BEST) }
        s.idle()
        tab.state.layers[1].text!!.let { assertEquals(listOf(b.x * 2, b.y * 2, b.w * 2, b.size * 2), listOf(it.x, it.y, it.w, it.size)) }
        s.ui { act.canvasSize(900, 700, 50, 60) }
        s.idle()
        assertEquals(b.x * 2 + 50, tab.state.layers[1].text!!.x)
        s.ui { act.rotate(1) }
        s.idle()
        assertNull(tab.state.layers[1].text, "girado, o texto vira desenho")
        s.ui { act.undo() }
        assertNotNull(tab.state.layers[1].text)
    }

    // ---- Ajustes à parte

    @Test
    fun adjustmentNeverTouchesThePhoto() {
        new(color = gray)
        val photo = tab.state.layer.tiles
        s.ui { act.openAdjust(AdjustPanel.Color); act.colors(Adjust(brightness = 50f)) }
        s.idle()
        s.ui { act.applyAdjust("Cor e luz") }
        s.idle()
        assertEquals(2, tab.state.layers.size)
        assertTrue(tab.state.layer.tiles === photo)
        val expected = 128 + (0.5f * 0.4f * 255).toInt()
        check(50, 50, (0xFF shl 24) or (expected * 0x010101), 3)
        // Reabre com os valores guardados e muda.
        s.ui { act.openTune(1) }
        s.settle()
        assertEquals(50f, act.tuned!!.tune!!.adjust.brightness)
        s.ui { act.colors(Adjust(brightness = -50f)) }
        s.idle()
        s.ui { act.applyAdjust("x") }
        s.idle()
        assertEquals(2, tab.state.layers.size)
        check(50, 50, (0xFF shl 24) or (77 * 0x010101), 3)
        // O retoque vai para a foto, mesmo com o ajuste selecionado.
        s.ui { act.selectLayer(1) }
        tool(Tool.ERASER, 30)
        s.ui { ed.color2 = red }
        s.drag(100 to 100, 200 to 100)
        assertEquals(0, tab.state.active)
        assertTrue(tab.state.layer.tiles !== photo)
        s.ui { act.openTune(1); act.removeTune() }
        s.idle()
        assertEquals(1, tab.state.layers.size)
        check(50, 50, gray, 1)
        check(150, 100, red)
    }

    @Test
    fun drawingsKeepTheirColorOverAnAdjustment() {
        new(color = gray)
        s.ui { act.openAdjust(AdjustPanel.Looks); act.look(Look.GRAY, 1f) }
        s.idle()
        s.ui { act.applyAdjust("x") }
        s.idle()
        tool(Tool.BRUSH, 30)
        s.drag(100 to 100, 200 to 100)
        check(150, 100, red)
        assertEquals(listOf("Fundo", Look.GRAY.label, "Desenho"), tab.state.layers.map { it.name })
        // Números e formas vão para a mesma camada.
        tool(Tool.STEP, 40)
        s.click(300, 200)
        s.ui { act.commitAll() }
        check(300 - 14, 200, red)
        assertEquals(3, tab.state.layers.size)
        // A borracha apaga o desenho onde há desenho, e a foto onde não há.
        tool(Tool.ERASER, 40)
        s.drag(150 to 100, 152 to 100)
        check(150, 100, gray, 3)
        s.drag(50 to 250, 80 to 250)
        check(60, 250, white)
        assertEquals(0, tab.state.active)
        repeat(4) { s.ui { act.undo() } }
        assertEquals(2, tab.state.layers.size)
        assertEquals(0, tab.state.active)
    }

    @Test
    fun adjustmentOnSelectionAndMerge() {
        for (depth in Depth.entries) {
            new(color = red, depth = depth)
            tool(Tool.SELECT)
            s.drag(100 to 50, 300 to 250)
            s.ui { act.openAdjust(AdjustPanel.Looks); act.look(Look.GRAY, 1f) }
            s.idle()
            s.ui { act.applyAdjust(Look.GRAY.label) }
            s.idle()
            s.ui { act.deselect() }
            check(20, 20, red)
            px(200, 150).let { assertTrue(dist(it, (it and 255) * 0x010101 or (0xFF shl 24)) <= 2, "cinza") }
            val before = all()
            s.ui { act.selectLayer(1); act.mergeDown() }
            assertEquals(1, tab.state.layers.size)
            val after = all()
            assertTrue(before.indices.all { dist(before[it], after[it]) <= 1 })
        }
    }

    @Test
    fun adjustmentKeepsTransparency() {
        val half = IntArray(64 * 64) { if (it % 64 < 32) 0 else (0x80 shl 24) or 0x404040 }
        s.ui { ed.add(Document.fromImage(imageFromArgb(64, 64, half), Depth.EIGHT, "t", false)) }
        s.settle()
        s.ui { act.openAdjust(AdjustPanel.Looks); act.look(Look.INVERT, 1f) }
        s.idle()
        s.ui { act.applyAdjust("x") }
        s.idle()
        val out = all()
        assertEquals(0, out[10 * 64 + 10] ushr 24)
        assertEquals(0x80, out[10 * 64 + 50] ushr 24)
        assertTrue(dist(out[10 * 64 + 50], 0xBFBFBF) <= 3, Integer.toHexString(out[10 * 64 + 50]))
    }

    @Test
    fun projectKeepsTextAndAdjustment() {
        new(color = gray)
        type(60, 60, "Linha 1\nLinha 2 = é")
        s.ui { act.openAdjust(AdjustPanel.Looks); act.look(Look.GRAY, 0.5f) }
        s.idle()
        s.ui { act.applyAdjust("x") }
        s.idle()
        val f = File.createTempFile("projeto", ".dionisio")
        try {
            Project.save(tab.doc, tab.state, f)
            val back = Project.open(f).state
            assertEquals(tab.state.layers.map { Triple(it.name, it.text, it.tune) }, back.layers.map { Triple(it.name, it.text, it.tune) })
            assertContentEquals(all(), all(back))
        } finally {
            f.delete()
        }
    }

    private fun apply(l: Look?) {
        s.ui { act.openAdjust(AdjustPanel.Looks); act.look(l, 1f) }
        s.idle()
        s.ui { act.applyAdjust("x") }
        s.idle()
    }

    // ---- Voltar atrás: seleção e filtro

    @Test
    fun undoRemovesTheSelectionFirstOnlyWhenItIsTheLastStep() {
        new(color = red)
        tool(Tool.SELECT)
        s.drag(100 to 50, 300 to 250)
        assertEquals("Seleção", act.undoLabel)
        s.ui { act.undo() }
        assertNull(tab.selection)
        assertNull(act.undoLabel)
        // Depois de apagar a área, o desfazer traz a imagem de volta.
        s.drag(100 to 50, 300 to 250)
        s.ui { ed.color2 = white; act.deleteSelection() }
        check(200, 150, white)
        s.ui { act.undo() }
        check(200, 150, red)
    }

    @Test
    fun aFilterCanAlwaysBeRemoved() {
        new(color = red)
        val before = all()
        apply(Look.GRAY)
        check(50, 50, px(60, 60))
        assertTrue(dist(px(50, 50), red) > 30)
        // Abrir de novo muda o mesmo filtro, sem empilhar.
        apply(Look.SEPIA)
        assertEquals(2, tab.state.layers.size)
        assertEquals(Look.SEPIA, act.filter!!.tune!!.look)
        // "Sem filtro" e Aplicar tiram a camada.
        apply(null)
        assertEquals(1, tab.state.layers.size)
        assertContentEquals(before, all())
        assertEquals("Retirar ajuste", act.undoLabel)
        s.ui { act.undo() }
        assertEquals(Look.SEPIA, act.filter!!.tune!!.look)
        // O botão sobre a imagem.
        s.ui { act.removeFilter() }
        assertNull(act.filter)
        assertContentEquals(before, all())
    }

    @Test
    fun removingAFilterWhoseLayerIsActiveKeepsThePhoto() {
        new(color = red)
        val before = all()
        apply(Look.GRAY)
        s.ui { act.selectLayer(1); act.openTune(1); act.look(null, 1f) }
        s.idle()
        s.ui { act.look(Look.SEPIA, 1f); act.look(null, 1f) }
        s.idle()
        s.ui { act.applyAdjust("x") }
        s.idle()
        assertEquals(1, tab.state.layers.size)
        assertContentEquals(before, all())
        // Na seleção, um filtro novo não mexe no que já existe.
        apply(Look.GRAY)
        tool(Tool.SELECT)
        s.drag(100 to 50, 300 to 250)
        apply(Look.SEPIA)
        assertEquals(3, tab.state.layers.size)
        s.ui { act.deselect(); act.openAdjust(AdjustPanel.Fx(Effect.entries.first())); act.dropEffect() }
        assertNull(ed.lookGroup)
        s.ui { act.cancelAdjust() }
        assertEquals(3, tab.state.layers.size)
    }

    // ---- Pincel de desfazer

    @Test
    fun undoBrushRestoresOnlyWhatIsPainted() {
        new(color = red)
        tool(Tool.RETOUCH, 60)
        s.ui { ed.retouch = Retouch.RESTORE }
        s.drag(100 to 100, 200 to 100)
        assertEquals(0, tab.doc.history.size, "sem mudanças, nada a desfazer")
        // Preto e branco direto na foto.
        s.ui { act.chooseAsLayer(false); act.openAdjust(AdjustPanel.Looks); act.look(Look.GRAY, 1f) }
        s.idle()
        s.ui { act.applyAdjust("x") }
        s.idle()
        val gray = px(300, 250)
        assertTrue(dist(gray, red) > 30)
        s.drag(100 to 100, 200 to 100)
        check(150, 100, red)
        assertEquals(gray, px(300, 250))
        // E como ajuste à parte.
        s.ui { act.backTo(0); act.chooseAsLayer(true); act.openAdjust(AdjustPanel.Looks); act.look(Look.GRAY, 1f) }
        s.idle()
        s.ui { act.applyAdjust("x") }
        s.idle()
        check(150, 100, gray)
        s.drag(100 to 100, 200 to 100)
        check(150, 100, red)
        check(300, 250, gray)
        assertTrue(tab.state.layers[1].tune!!.masked)
    }

    @Test
    fun undoBrushCanRevertOnlyTheLastChange() {
        new()
        tool(Tool.BRUSH, 80)
        s.drag(50 to 150, 350 to 150)
        s.ui { ed.color1 = 0xFF000000.toInt() }
        s.drag(50 to 150, 350 to 150)
        tool(Tool.RETOUCH, 50)
        s.ui { ed.retouch = Retouch.RESTORE; ed.restoreLast = true }
        s.drag(100 to 150, 130 to 150)
        check(115, 150, red)
        // O próprio pincel não conta como última mudança.
        s.drag(200 to 150, 230 to 150)
        check(215, 150, red)
        s.ui { ed.restoreLast = false }
        s.drag(290 to 150, 310 to 150)
        check(300, 150, white)
        check(170, 150, 0xFF000000.toInt())
    }

    // ---- Documento

    private fun tiltedSheet(): Pair<Image, List<Point>> {
        val quad = listOf(Point(180f, 90f), Point(640f, 130f), Point(700f, 690f), Point(90f, 620f))
        val img = Depth.EIGHT.surface(800, 760).use { f ->
            f.canvas.clear(0xFF5A4636.toInt())
            val p = org.jetbrains.skia.Paint().apply { color = 0xFFF4F1EA.toInt(); isAntiAlias = true }
            f.canvas.drawPath(org.jetbrains.skia.PathBuilder().addPoly(quad.toTypedArray(), true).detach(), p)
            p.color = red
            // Marca perto do canto superior direito da folha.
            f.canvas.drawCircle(600f, 170f, 14f, p)
            f.makeImageSnapshot()
        }
        return img to quad
    }

    @Test
    fun straightensASheetFoundByItself() {
        val (img, quad) = tiltedSheet()
        open(img)
        tool(Tool.STRAIGHTEN)
        val found = assertNotNull(tab.quad)
        found.zip(quad).forEach { (a, b) -> assertTrue(hypot(a.x - b.x, a.y - b.y) < 2.5f, "$a $b") }
        // Um canto é levado ao lugar exato pelo mouse.
        s.drag(found[2].x to found[2].y, quad[2].x to quad[2].y)
        assertTrue(hypot(tab.quad!![2].x - 700f, tab.quad!![2].y - 690f) < 2)
        s.ui { act.straighten() }
        s.idle()
        val st = tab.state
        val (w, h) = Geometry.sheetSize(quad, 800, 760)
        assertTrue(abs(st.width - w) < 12 && abs(st.height - h) < 12, "${st.width} × ${st.height}, esperado $w × $h")
        for ((x, y) in listOf(12 to 12, st.width - 13 to 12, st.width - 13 to st.height - 13, 12 to st.height - 13)) check(x, y, 0xFFF4F1EA.toInt(), 6)
        val reds = all().withIndex().filter { dist(it.value, red) < 10 }.map { it.index % st.width to it.index / st.width }
        assertTrue(reds.map { it.first }.average() > st.width * 0.8 && reds.map { it.second }.average() < st.height * 0.15)
        s.ui { act.undo() }
        assertEquals(800 to 760, tab.state.width to tab.state.height)
    }

    /** Retângulo de [w] × [h] fotografado por uma câmera inclinada. */
    private fun photographed(w: Double, h: Double, tilt: Double, turn: Double, lens: Double): List<Point> =
        listOf(-w / 2 to -h / 2, w / 2 to -h / 2, w / 2 to h / 2, -w / 2 to h / 2).map { (x, y) ->
            val a = Math.toRadians(tilt)
            val b = Math.toRadians(turn)
            val x1 = x * Math.cos(b)
            val z1 = -x * Math.sin(b)
            val y2 = y * Math.cos(a) - z1 * Math.sin(a)
            val z2 = y * Math.sin(a) + z1 * Math.cos(a) + 700
            Point((2000 + lens * x1 / z2).toFloat(), (1500 + lens * y2 / z2).toFloat())
        }

    @Test
    fun recoversTheRealProportionOfThePage() {
        for ((tilt, turn) in listOf(0.0 to 0.0, 30.0 to 0.0, -40.0 to 12.0, 25.0 to -30.0, 45.0 to 20.0)) {
            val (w, h) = Geometry.sheetSize(photographed(210.0, 297.0, tilt, turn, 2900.0), 4000, 3000)
            assertEquals(210f / 297, w.toFloat() / h, 0.002f, "A4 com $tilt° e $turn°")
            val (a, b) = Geometry.sheetSize(photographed(200.0, 120.0, tilt, turn, 2900.0), 4000, 3000)
            assertEquals(200f / 120, a.toFloat() / b, 0.06f, "cartaz com $tilt° e $turn°")
        }
    }

    // ---- Apagar objeto

    @Test
    fun removesAnObjectAndRebuildsTheBackground() {
        // Grama: textura com variação, sobre degradê.
        val r = Random(4)
        val w = 420
        val h = 320
        val clean = IntArray(w * h) {
            val n = r.nextInt(26) - 13 + (sin(it % w / 5.0) * 6).toInt()
            (0xFF shl 24) or ((70 + n + it / w / 8) shl 16) or ((120 + n + it / w / 8) shl 8) or (50 + n)
        }
        val px = clean.copyOf()
        for (y in 120..190) for (x in 170..230) px[y * w + x] = red
        open(imageFromArgb(w, h, px))
        tool(Tool.RETOUCH, 40)
        s.ui { ed.retouch = Retouch.REMOVE }
        s.drag(180 to 130, 220 to 130, 220 to 155, 180 to 155, 180 to 180, 222 to 182)
        s.idle()
        assertEquals("Apagar objeto", tab.doc.undoLabel)
        val out = all()
        assertTrue(out.none { dist(it, red) < 45 }, "sobrou vermelho")
        fun mean(a: IntArray, shift: Int) = (125..185).flatMap { y -> (175..225).map { x -> a[y * w + x] shr shift and 255 } }.average()
        for (c in listOf(0, 8, 16)) assertTrue(abs(mean(out, c) - mean(clean, c)) < 5, "cor média do trecho refeito")
        // Longe do objeto nada muda.
        assertEquals(px[20 * w + 20], out[20 * w + 20])
        assertEquals(px[300 * w + 400], out[300 * w + 400])
    }

    // ---- Fundo

    @Test
    fun recognizesTheSubjectAndRemovesTheRest() {
        assertTrue(Cutout.available, "rode scripts/get-codecs.ps1")
        s.ui { ed.open(listOf(File("../docs/sample/lagoa.jpg").absoluteFile)) }
        s.idle()
        val before = all()
        s.ui { act.cutOut() }
        s.idle()
        val w = tab.state.width
        fun alpha(x: Int, y: Int) = px(x, y) ushr 24
        assertEquals(255, alpha(760, 730), "casco do barco")
        for ((x, y) in listOf(100 to 100, 450 to 480, 200 to 950, 1000 to 600)) assertEquals(0, alpha(x, y), "fundo em $x, $y")
        // O pincel de desfazer traz de volta o que saiu a mais.
        tool(Tool.RETOUCH, 80)
        s.ui { ed.retouch = Retouch.RESTORE }
        s.drag(420 to 480, 480 to 480)
        assertEquals(before[480 * w + 450], px(450, 480))
        assertEquals(0, alpha(200, 950))
        // Sem nada em destaque, a imagem fica como está.
        new()
        s.ui { act.cutOut() }
        s.idle()
        assertEquals(0, tab.doc.history.size)
    }

    // ---- Números

    @Test
    fun numbersCountAndUndo() {
        new()
        tool(Tool.STEP, 40)
        s.click(60, 60)
        s.click(160, 60)
        s.click(260, 60)
        s.ui { act.commitAll() }
        assertEquals(listOf("Número 1", "Número 2", "Número 3"), tab.doc.history)
        assertEquals(4, ed.stepNumber)
        check(60 - 14, 60, red)
        s.ui { act.undo() }
        assertEquals(3, ed.stepNumber)
        s.click(300, 200)
        s.ui { act.undo() }
        assertEquals(3, ed.stepNumber, "descartar o número solto também volta a contagem")
        assertEquals(2, tab.doc.history.size)
    }

    // ---- Tamanho máximo

    @Test
    fun fitsTheSizeLimit() {
        val r = Random(2)
        val noise = imageFromArgb(900, 700, IntArray(900 * 700) { (0xFF shl 24) or (((it % 900) / 4 + r.nextInt(30)) shl 16) or ((it / 900 / 3 + r.nextInt(30)) shl 8) or (90 + r.nextInt(30)) })
        val st = Document.fromImage(noise, Depth.EIGHT, "x", true).state
        for (f in listOf(ImageFormat.JPEG, ImageFormat.WEBP)) {
            val fit = assertNotNull(Codecs.fit(st, Depth.EIGHT, 96f, f, SaveOptions(), 200_000))
            assertTrue(fit.bytes.size <= 200_000 && fit.bytes.size > 120_000, "${f.label}: ${fit.bytes.size}")
            assertEquals(900, fit.width)
        }
        val small = assertNotNull(Codecs.fit(st, Depth.EIGHT, 96f, ImageFormat.JPEG, SaveOptions(), 20_000))
        assertTrue(small.bytes.size <= 20_000 && small.width < 900)
        Image.makeFromEncoded(small.bytes).use { assertEquals(small.width to small.height, it.width to it.height) }
    }

    // ---- Página que rola

    @Test
    fun stitchesAScrollingPage() {
        val w = 300
        val page = 3170
        val r = Random(9)
        // Parágrafos repetidos, espaços em branco, cabeçalho e rodapé fixos e barra de rolagem.
        val content = IntArray(w * page) { white }
        var y = 8
        while (y < page - 12) {
            val lines = 1 + r.nextInt(5)
            repeat(lines) {
                if (y < page - 12) for (x in 12 until 40 + r.nextInt(220)) if (r.nextInt(3) > 0) for (k in 0..6) content[(y + k) * w + x] = 0xFF1F2A33.toInt()
                y += 13
            }
            y += 10 + r.nextInt(60)
        }
        val h = 460
        val head = 44
        val foot = 30
        val view = h - head - foot
        var at = 0
        fun frame() = IntArray(w * h) {
            val x = it % w
            val yy = it / w
            when {
                x > w - 10 -> if (abs(yy - at * h / page) < 30) gray else white
                yy < head -> red
                yy >= h - foot -> 0xFF2F5D78.toInt()
                else -> content[(at + yy - head) * w + x]
            }
        }
        val (height, px) = Stitch.run(w, h, 30_000, ::frame, { n -> at = (at + n * 57).coerceAtMost(page - view) }, { false })
        assertEquals(page + head + foot, height)
        for (yy in 0 until page) for (x in 0 until w - 10) if (px[(yy + head) * w + x] != content[yy * w + x]) error("linha $yy difere")
        assertEquals(red, px[5 * w + 5])
        assertEquals(0xFF2F5D78.toInt(), px[(height - 5) * w + 5])
    }

    @Test
    fun keysChooseTheNewTools() {
        assertEquals(listOf("Q", "N"), listOf(Tool.STRAIGHTEN, Tool.STEP).map { it.key })
        assertTrue(Key.Q != Key.N)
    }
}
