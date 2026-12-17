package app.dionisio

import app.dionisio.codec.Codecs
import app.dionisio.codec.ImageFormat
import app.dionisio.codec.Project
import app.dionisio.codec.SaveOptions
import app.dionisio.docs.DocExport
import app.dionisio.docs.DocFormat
import app.dionisio.docs.DocOptions
import app.dionisio.docs.PageSetup
import app.dionisio.docs.PdfImport
import app.dionisio.docs.Printing
import app.dionisio.docs.Scaling
import app.dionisio.docs.TextMode
import app.dionisio.engine.Depth
import app.dionisio.engine.Document
import app.dionisio.engine.Layer
import app.dionisio.engine.LayerBlend
import app.dionisio.engine.Tiles
import app.dionisio.engine.imageFromArgb
import app.dionisio.engine.irect
import app.dionisio.engine.readArgb
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Paint

/** Fotografia sintética: degradês, ruído leve e transparência opcional. */
fun sample(w: Int, h: Int, depth: Depth, alpha: Boolean = false): Document {
    val px = IntArray(w * h) {
        val x = it % w
        val y = it / w
        val a = if (alpha && x < w / 4) 0 else 255
        (a shl 24) or ((x * 255 / w) shl 16) or ((y * 255 / h) shl 8) or ((x + y) * 255 / (w + h))
    }
    if (alpha) for (i in px.indices) if (px[i] ushr 24 == 0) px[i] = 0
    return Document.fromImage(imageFromArgb(w, h, px), depth, "amostra", !alpha)
}

fun Document.argb(): IntArray = state.flatten(Depth.EIGHT).use { it.readArgb() }

fun meanError(a: IntArray, b: IntArray): Double {
    assertEquals(a.size, b.size)
    var sum = 0L
    for (i in a.indices) for (s in intArrayOf(0, 8, 16)) sum += abs((a[i] shr s and 255) - (b[i] shr s and 255))
    return sum.toDouble() / a.size / 3
}

class FormatTest {
    private val dir = Files.createTempDirectory("dionisio test ção").toFile()

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    @Test
    fun everyFormatRoundTrips() {
        val d = sample(301, 203, Depth.EIGHT)
        val expected = d.argb()
        val report = StringBuilder()
        for (f in ImageFormat.entries) {
            val file = File(dir, "imagem ã.${f.ext}")
            Codecs.save(d.state, d.depth, d.dpi, file, f, SaveOptions(95))
            val back = Codecs.open(file).document
            if (f == ImageFormat.ICO) {
                assertTrue(back.state.width <= 256, "ICO")
                continue
            }
            assertEquals(301 to 203, back.state.width to back.state.height, f.label)
            val e = meanError(expected, back.argb())
            report.append("${f.label}: ${file.length()} B, erro médio %.3f\n".format(e))
            val limit = if (f.quality || f == ImageFormat.GIF) 6.0 else 0.01
            assertTrue(e <= limit, "${f.label}: erro $e")
        }
        println(report)
    }

    @Test
    fun losslessModesKeepEveryPixel() {
        val d = sample(260, 180, Depth.EIGHT, alpha = true)
        val expected = d.argb()
        for (f in ImageFormat.entries.filter { it.lossless }) {
            val file = File(dir, "a.${f.ext}")
            Codecs.save(d.state, d.depth, d.dpi, file, f, SaveOptions(100, lossless = true))
            val back = Codecs.open(file).document.argb()
            for (i in expected.indices) if (expected[i] ushr 24 != back[i] ushr 24 || (expected[i] ushr 24 != 0 && meanError(intArrayOf(expected[i]), intArrayOf(back[i])) > 0.0)) error("${f.label}: pixel $i ${Integer.toHexString(expected[i])} virou ${Integer.toHexString(back[i])}")
        }
    }

    @Test
    fun sixteenBitsSurvive() {
        val d = sample(200, 120, Depth.SIXTEEN)
        for (f in listOf(ImageFormat.JXL, ImageFormat.PNG, ImageFormat.TIFF, ImageFormat.PSD, ImageFormat.EXR, ImageFormat.JP2)) {
            val file = File(dir, "a.${f.ext}")
            Codecs.save(d.state, d.depth, d.dpi, file, f, SaveOptions(100, lossless = f.lossless, sixteenBit = true))
            val back = Codecs.open(file).document
            assertEquals(Depth.SIXTEEN, back.depth, f.label)
            val (x, y) = d.argb() to back.argb()
            assertTrue(meanError(x, y) < 0.6, "${f.label}: ${meanError(x, y)}; ${listOf(0, 5000, 12000).map { Integer.toHexString(x[it]) + "→" + Integer.toHexString(y[it]) }}")
        }
    }

    /** Uma foto com perfil embutido precisa abrir com as mesmas cores que os navegadores mostram. */
    @Test
    fun colorProfilesAreRespected() {
        fun tool(vararg a: String) = assertEquals(0, ProcessBuilder(File(Codecs.root, "imagemagick/magick.exe").path, *a).directory(dir).redirectErrorStream(true).start().also { it.inputStream.readAllBytes() }.waitFor())
        val color = File("C:/Windows/System32/spool/drivers/color")
        fun mean(f: String) = Codecs.open(File(dir, f)).document.argb()[0]
        fun near(c: Int, r: Int, g: Int, b: Int) = listOf(c shr 16 and 255 to r, c shr 8 and 255 to g, c and 255 to b).all { abs(it.first - it.second) <= 3 }
        tool("-size", "40x30", "xc:rgb(117,53,91)", "-profile", File(color, "sRGB Color Space Profile.icm").path, "srgb.png")
        assertTrue(near(mean("srgb.png"), 117, 53, 91))
        tool("-size", "40x30", "xc:rgb(60,120,40)", "puro.png")
        assertTrue(near(mean("puro.png"), 60, 120, 40))
        tool("-size", "40x30", "xc:rgb(200,30,60)", "-colorspace", "CMYK", "cmyk.jpg")
        assertTrue(near(mean("cmyk.jpg"), 200, 30, 60), Integer.toHexString(mean("cmyk.jpg")))
        tool("-size", "40x30", "xc:gray50", "-colorspace", "Gray", "cinza.png")
        assertTrue(near(mean("cinza.png"), 127, 127, 127))
        // RGB linear do Java: 64/255 de luz equivale a 137 em sRGB.
        File(dir, "linear.icc").writeBytes(java.awt.color.ICC_Profile.getInstance(java.awt.color.ColorSpace.CS_LINEAR_RGB).data)
        tool("-size", "40x30", "xc:rgb(64,120,30)", "-profile", "linear.icc", "linear.png")
        assertTrue(near(mean("linear.png"), 137, 182, 96), Integer.toHexString(mean("linear.png")))
    }

    @Test
    fun jpegRepackIsReversible() {
        val d = sample(640, 480, Depth.EIGHT)
        val jpg = File(dir, "foto.jpg")
        Codecs.save(d.state, d.depth, d.dpi, jpg, ImageFormat.JPEG, SaveOptions(90))
        val out = File(dir, "saida").apply { mkdirs() }
        val jxl = Codecs.convert(jpg, out, ImageFormat.JXL, SaveOptions(), repackJpeg = true)
        assertTrue(jxl.length() < jpg.length())
        val back = Codecs.convert(jxl, out, ImageFormat.JPEG, SaveOptions(), repackJpeg = true)
        assertContentEquals(jpg.readBytes(), back.readBytes())
        assertEquals("foto (2).jpg", Codecs.convert(jxl, out, ImageFormat.JPEG, SaveOptions(), repackJpeg = true).name)
    }

    @Test
    fun projectKeepsLayers() {
        for (depth in Depth.entries) {
            val d = sample(700, 560, depth)
            val top = Layer(Layer.newId(), "Título ção", Tiles.empty(700, 560, depth).edit(irect(10, 10, 300, 200)) { it.drawCircle(150f, 100f, 60f, Paint().apply { color = 0xFFC8412F.toInt() }) }, visible = true, opacity = 0.5f, blend = LayerBlend.MULTIPLY)
            val s = d.state.copy(layers = d.state.layers + top, active = 1)
            val f = File(dir, "p-$depth.${Project.EXT}")
            Project.save(d, s, f)
            val back = Project.open(f)
            assertEquals(depth, back.depth)
            assertEquals(s.layers.map { listOf(it.name, it.visible, it.blend, it.background) }, back.state.layers.map { listOf(it.name, it.visible, it.blend, it.background) })
            assertEquals(1, back.state.active)
            assertTrue(meanError(s.flatten(Depth.EIGHT).readArgb(), back.argb()) < 0.02)
        }
    }

    @Test
    fun brokenFilesGiveClearErrors() {
        for (ext in listOf("jxl", "png", "avif", "dionisio", "pdf")) {
            val f = File(dir, "ruim.$ext").apply { writeBytes(ByteArray(300) { 7 }) }
            val e = runCatching { when (ext) { "dionisio" -> Project.open(f); "pdf" -> PdfImport.pageCount(f); else -> Codecs.open(f) } }.exceptionOrNull()
            assertTrue(!e?.message.isNullOrBlank(), ext)
        }
    }

    private fun textPage(): Document {
        val d = Document.blank(1240, 900, Depth.EIGHT, 0xFFFFFFFF.toInt(), "Recibo", 150f)
        val font = Font(FontMgr.default.matchFamilyStyle("Segoe UI", FontStyle.NORMAL), 44f)
        val lines = listOf("Recibo de prestação de serviço", "Recebi de Maria da Conceição a quantia", "de trezentos reais pela revisão elétrica.", "Juazeiro, 17 de dezembro de 2026")
        val t = d.state.layer.tiles.edit(d.state.bounds) { c -> lines.forEachIndexed { i, l -> c.drawString(l, 90f, 160f + i * 110f, font, Paint().apply { color = 0xFF1F2A33.toInt() }) } }
        d.commit("Texto", d.state.withTiles(t))
        return d
    }

    /** Os arquivos ficam em build/docs para serem abertos no Word e no PowerPoint. */
    @Test
    fun documentsAreWritten() {
        val out = File("build/docs").apply { deleteRecursively(); mkdirs() }
        val docs = listOf(textPage(), sample(900, 1400, Depth.EIGHT))
        for (f in DocFormat.entries) for (m in TextMode.entries) {
            if (m != TextMode.IMAGE && !f.editableText && f != DocFormat.PDF) continue
            if (f == DocFormat.TXT && m != TextMode.TEXT) continue
            val file = File(out, "${f.name}-${m.name}.${f.ext}")
            DocExport.export(if (m == TextMode.TEXT) docs.take(1) else docs, file, DocOptions(f, PageSetup(), m, title = "Documento de teste"))
            assertTrue(file.length() > 100, file.name)
        }
        assertEquals(2, PdfImport.pageCount(File(out, "PDF-IMAGE.pdf")))
        val text = org.apache.pdfbox.Loader.loadPDF(File(out, "PDF-IMAGE_TEXT.pdf")).use { org.apache.pdfbox.text.PDFTextStripper().getText(it) }
        assertTrue("Conceição" in text && "trezentos reais" in text, text)
        assertTrue("Conceição" in File(out, "TXT-TEXT.txt").readText())
        val poster = File(out, "poster.pdf")
        DocExport.export(docs.drop(1), poster, DocOptions(DocFormat.PDF, PageSetup(scaling = Scaling.POSTER, posterCols = 2, posterRows = 2)))
        assertEquals(4, PdfImport.pageCount(poster))
        val page = PdfImport.render(File(out, "PDF-IMAGE.pdf"), 0, 100f)
        assertTrue(page.state.width in 820..835 || page.state.height in 820..835, "${page.state.width} × ${page.state.height}")
    }

    @Test
    fun printsToFile() {
        val service = Printing.printers().firstOrNull { "Print to PDF" in it.name } ?: return println("Sem Microsoft Print to PDF")
        val f = File("build/docs").apply { mkdirs() }.resolve("impresso.pdf").also { it.delete() }
        Printing.print(listOf(sample(800, 500, Depth.EIGHT), textPage()), PageSetup(), service, 1, false, "Teste", f)
        repeat(60) { if (f.length() == 0L) Thread.sleep(250) }
        Thread.sleep(800)
        assertEquals(2, PdfImport.pageCount(f))
    }
}
