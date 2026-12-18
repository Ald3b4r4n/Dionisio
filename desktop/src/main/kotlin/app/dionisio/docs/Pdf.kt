package app.dionisio.docs

import app.dionisio.codec.CodecException
import app.dionisio.codec.OcrLine
import app.dionisio.codec.WinBridge
import app.dionisio.engine.Depth
import app.dionisio.engine.Document
import app.dionisio.engine.Tiles
import app.dionisio.engine.imageFromArgb
import app.dionisio.engine.readArgb
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.max
import kotlin.math.min
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.util.Matrix
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

fun Image.toBuffered(): BufferedImage {
    val out = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val row = Tiles.SIZE
    var y = 0
    while (y < height) {
        val rows = min(row, height - y)
        val strip = Depth.EIGHT.surface(width, rows).use { s ->
            s.canvas.clear(0xFFFFFFFF.toInt())
            s.canvas.drawImage(this, 0f, -y.toFloat())
            s.makeImageSnapshot()
        }
        strip.use { it.readArgb() }.let { out.setRGB(0, y, width, rows, it, 0, width) }
        y += rows
    }
    return out
}

/** OCR do Windows. */
object Ocr {
    fun languages(): List<Pair<String, String>> = WinBridge.ocrLanguages()

    fun read(img: Image, language: String): List<OcrLine> {
        val png = File.createTempFile("dionisio-ocr", ".png")
        try {
            png.writeBytes(img.encodeToData(EncodedImageFormat.PNG, 100, 3)!!.bytes)
            return WinBridge.ocr(png, language)
        } finally {
            png.delete()
        }
    }
}

/** PDF com o Apache PDFBox. */
object PdfOut {
    fun write(items: List<DocItem>, f: File, o: DocOptions) {
        PDDocument().use { doc ->
            doc.documentInformation.apply {
                title = o.title
                creator = "Dionisio"
                producer = "Dionisio (Apache PDFBox)"
            }
            val font = PDType1Font(Standard14Fonts.FontName.HELVETICA)
            for (item in items) {
                for (p in PageLayout.pages(o.setup, item.w, item.h, item.dpi)) {
                    // Limite do formato: 200 polegadas. Imagens gigantes são reduzidas na página, não nos pixels.
                    val k = min(1f, 14_400f / max(p.width, p.height))
                    val page = PDPage(PDRectangle(p.width * k, p.height * k))
                    doc.addPage(page)
                    val s = p.slice
                    val whole = s.src.w >= item.w - 0.5f && s.src.h >= item.h - 0.5f
                    val part = if (whole) item.image else DocExport.crop(item.image, s.src)
                    val x = if (o.jpegQuality > 0) JPEGFactory.createFromByteArray(doc, part.encodeToData(EncodedImageFormat.JPEG, o.jpegQuality, 0)!!.bytes)
                    else LosslessFactory.createFromImage(doc, part.toBuffered())
                    if (!whole) part.close()
                    PDPageContentStream(doc, page).use { cs ->
                        cs.transform(Matrix.getScaleInstance(k, k))
                        cs.drawImage(x, s.dst.x, p.height - s.dst.y - s.dst.h, s.dst.w, s.dst.h)
                        if (item.ocr.isNotEmpty()) textLayer(cs, font, item, p)
                    }
                }
            }
            doc.save(f)
        }
    }

    /** Texto invisível sobre a imagem: o PDF fica pesquisável e copiável. */
    private fun textLayer(cs: PDPageContentStream, font: PDType1Font, item: DocItem, p: Page) {
        val s = p.slice
        val k = s.dst.w / s.src.w
        cs.beginText()
        cs.setRenderingMode(RenderingMode.NEITHER)
        for (line in item.ocr) for (w in line.words) {
            val cx = w.x + w.w / 2
            val cy = w.y + w.h / 2
            if (cx < s.src.x || cy < s.src.y || cx > s.src.x + s.src.w || cy > s.src.y + s.src.h) continue
            val text = w.text.filter { runCatching { font.encode(it.toString()) }.isSuccess }
            if (text.isEmpty()) continue
            val size = max(1f, line.height * k * 0.9f)
            val natural = font.getStringWidth("$text ") / 1000f * size
            cs.setFont(font, size)
            cs.setHorizontalScaling(if (natural > 0) (w.w * k * (text.length + 1) / text.length / natural * 100f).coerceIn(10f, 400f) else 100f)
            cs.setTextMatrix(Matrix.getTranslateInstance(s.dst.x + (w.x - s.src.x) * k, p.height - (s.dst.y + (line.bottom - s.src.y) * k) + size * 0.2f))
            cs.showText("$text ")
        }
        cs.endText()
    }

}

/** Abre páginas de PDF como imagens. */
object PdfImport {
    fun pageCount(f: File): Int = wrap(f) { it.numberOfPages }

    fun render(f: File, page: Int, dpi: Float): Document = wrap(f) { pdf ->
        val img = PDFRenderer(pdf).renderImageWithDPI(page, dpi, ImageType.RGB)
        val px = img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
        val name = f.nameWithoutExtension + if (pdf.numberOfPages > 1) " (pág. ${page + 1})" else ""
        imageFromArgb(img.width, img.height, px).use { Document.fromImage(it, Depth.EIGHT, name, true, dpi) }
    }

    private fun <T> wrap(f: File, block: (PDDocument) -> T): T = try {
        Loader.loadPDF(f).use(block)
    } catch (e: org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException) {
        throw CodecException("O PDF ${f.name} é protegido por senha.", e)
    } catch (e: java.io.IOException) {
        throw CodecException("Não foi possível abrir o PDF ${f.name}.", e)
    }
}

