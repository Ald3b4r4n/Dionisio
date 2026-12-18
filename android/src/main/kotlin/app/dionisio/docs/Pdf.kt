package app.dionisio.docs

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.dionisio.codec.CodecException
import app.dionisio.codec.Codecs
import app.dionisio.codec.OcrLine
import app.dionisio.codec.OcrWord
import app.dionisio.engine.Document
import app.dionisio.engine.Tiles
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.FilterOutputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.text.Normalizer
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.max
import kotlin.math.min
import org.jetbrains.skia.Bitmap as SkBitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/** Leitura de texto com o ML Kit, que vem dentro do APK e funciona sem internet. */
object Ocr {
    /** O modelo reconhece todas as línguas de alfabeto latino ao mesmo tempo. */
    fun languages(): List<Pair<String, String>> = emptyList()

    fun read(img: Image, language: String): List<OcrLine> {
        val bmp = Codecs.toBitmap(img)
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = Tasks.await(rec.process(InputImage.fromBitmap(bmp, 0)))
            return text.textBlocks.flatMap { b -> b.lines }.mapNotNull { line ->
                val words = line.elements.mapNotNull { e ->
                    val r = e.boundingBox ?: return@mapNotNull null
                    OcrWord(e.text, r.left.toFloat(), r.top.toFloat(), r.width().toFloat(), r.height().toFloat())
                }
                words.takeIf { it.isNotEmpty() }?.let(::OcrLine)
            }.sortedWith(compareBy({ (it.top / max(1f, it.height)).toInt() }, { it.x }))
        } catch (e: Exception) {
            throw CodecException("O reconhecimento de texto falhou neste aparelho.", e)
        } finally {
            rec.close()
            bmp.recycle()
        }
    }
}

/** Gravador de PDF próprio: imagens em JPEG ou sem perda, e o texto reconhecido invisível por cima. */
object PdfOut {
    private class Counting(out: OutputStream) : FilterOutputStream(out) {
        var count = 0L
        override fun write(b: Int) { out.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
    }

    private val ansi: Charset = Charset.forName("windows-1252")

    /** Larguras da Helvetica (1/1000 do corpo) para os caracteres de 32 a 126. */
    private val widths = intArrayOf(
        278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
        556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
        1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
        667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
        333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
        556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584,
    )

    private fun width(c: Char): Int {
        val base = Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull() ?: c
        return if (base.code in 32..126) widths[base.code - 32] else 556
    }

    fun write(items: List<DocItem>, f: File, o: DocOptions) {
        f.outputStream().buffered(1 shl 16).use { raw ->
            val out = Counting(raw)
            val offsets = ArrayList<Long>()
            fun obj(n: Int, body: () -> Unit) {
                while (offsets.size < n) offsets += 0L
                offsets[n - 1] = out.count
                out.write("$n 0 obj\n".toByteArray())
                body()
                out.write("\nendobj\n".toByteArray())
            }
            fun text(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
            text("%PDF-1.4\n%âãÏÓ\n")
            // 1 catálogo, 2 páginas, 3 fonte, 4 informações; depois, três objetos por página.
            val pages = ArrayList<Int>()
            var next = 5
            for (item in items) {
                for (p in PageLayout.pages(o.setup, item.w, item.h, item.dpi)) {
                    val k = min(1f, 14_400f / max(p.width, p.height))
                    val pageObj = next++
                    val contentObj = next++
                    val imageObj = next++
                    pages += pageObj
                    val s = p.slice
                    val whole = s.src.w >= item.w - 0.5f && s.src.h >= item.h - 0.5f
                    val part = if (whole) item.image else DocExport.crop(item.image, s.src)
                    try {
                        obj(imageObj) { image(out, part, o.jpegQuality) }
                    } finally {
                        if (!whole) part.close()
                    }
                    val content = buildString {
                        append("q ${n(k)} 0 0 ${n(k)} 0 0 cm\n")
                        append("q ${n(s.dst.w)} 0 0 ${n(s.dst.h)} ${n(s.dst.x)} ${n(p.height - s.dst.y - s.dst.h)} cm /Im0 Do Q\n")
                        if (item.ocr.isNotEmpty()) append(textLayer(item, p))
                        append("Q\n")
                    }.toByteArray(Charsets.ISO_8859_1)
                    obj(contentObj) {
                        text("<< /Length ${content.size} >>\nstream\n")
                        out.write(content)
                        text("\nendstream")
                    }
                    obj(pageObj) {
                        text("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${n(p.width * k)} ${n(p.height * k)}] /Contents $contentObj 0 R ")
                        text("/Resources << /XObject << /Im0 $imageObj 0 R >> /Font << /F1 3 0 R >> >> >>")
                    }
                }
            }
            obj(1) { text("<< /Type /Catalog /Pages 2 0 R >>") }
            obj(2) { text("<< /Type /Pages /Count ${pages.size} /Kids [${pages.joinToString(" ") { "$it 0 R" }}] >>") }
            obj(3) { text("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>") }
            obj(4) { text("<< /Title ${utf16(o.title)} /Creator (Dionisio) /Producer (Dionisio para Android) >>") }
            val xref = out.count
            text("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
            offsets.forEach { text("%010d 00000 n \n".format(it)) }
            text("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R /Info 4 0 R >>\nstartxref\n$xref\n%%EOF\n")
        }
    }

    private fun n(v: Float) = "%.3f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')

    private fun utf16(s: String) = "<FEFF" + s.toByteArray(Charsets.UTF_16BE).joinToString("") { "%02X".format(it) } + ">"

    /** Imagem RGB: JPEG pronto, ou pixels comprimidos sem perda. */
    private fun image(out: OutputStream, img: Image, jpeg: Int) {
        val w = img.width
        val h = img.height
        if (jpeg > 0) {
            val bytes = img.encodeToData(EncodedImageFormat.JPEG, jpeg)!!.bytes
            out.write("<< /Type /XObject /Subtype /Image /Width $w /Height $h /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${bytes.size} >>\nstream\n".toByteArray())
            out.write(bytes)
            out.write("\nendstream".toByteArray())
            return
        }
        val packed = java.io.ByteArrayOutputStream()
        DeflaterOutputStream(packed, Deflater(6), 1 shl 16).use { z ->
            val info = ImageInfo(w, Tiles.SIZE, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL, ColorSpace.sRGB)
            var y = 0
            val row = ByteArray(w * 3)
            while (y < h) {
                val rows = min(Tiles.SIZE, h - y)
                val stripInfo = ImageInfo(w, rows, info.colorType, info.colorAlphaType, info.colorSpace)
                SkBitmap().use { b ->
                    check(b.allocPixels(stripInfo)) { "Memória insuficiente" }
                    check(img.readPixels(b, 0, y)) { "Não foi possível ler os pixels" }
                    val px = b.readPixels(stripInfo, stripInfo.minRowBytes, 0, 0)!!
                    for (r in 0 until rows) {
                        for (x in 0 until w) {
                            val s = (r * w + x) * 4
                            val a = px[s + 3].toInt() and 255
                            // Pontos transparentes viram papel branco.
                            for (c in 0 until 3) row[x * 3 + c] = ((px[s + c].toInt() and 255) * a / 255 + 255 - a).toByte()
                        }
                        z.write(row)
                    }
                }
                y += rows
            }
        }
        val bytes = packed.toByteArray()
        out.write("<< /Type /XObject /Subtype /Image /Width $w /Height $h /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /FlateDecode /Length ${bytes.size} >>\nstream\n".toByteArray())
        out.write(bytes)
        out.write("\nendstream".toByteArray())
    }

    /** Texto invisível sobre a imagem: o PDF fica pesquisável e copiável. */
    private fun textLayer(item: DocItem, p: Page): String = buildString {
        val s = p.slice
        val k = s.dst.w / s.src.w
        val enc = ansi.newEncoder()
        append("BT 3 Tr\n")
        for (line in item.ocr) for (w in line.words) {
            val cx = w.x + w.w / 2
            val cy = w.y + w.h / 2
            if (cx < s.src.x || cy < s.src.y || cx > s.src.x + s.src.w || cy > s.src.y + s.src.h) continue
            val text = w.text.filter { enc.canEncode(it) }
            if (text.isEmpty()) continue
            val size = max(1f, line.height * k * 0.9f)
            val natural = ("$text ").sumOf { width(it) } / 1000f * size
            val scale = if (natural > 0) (w.w * k * (text.length + 1) / text.length / natural * 100f).coerceIn(10f, 400f) else 100f
            append("/F1 ${n(size)} Tf ${n(scale)} Tz 1 0 0 1 ${n(s.dst.x + (w.x - s.src.x) * k)} ${n(p.height - (s.dst.y + (line.bottom - s.src.y) * k) + size * 0.2f)} Tm (")
            for (b in "$text ".toByteArray(ansi)) {
                val c = b.toInt() and 255
                when {
                    c == '('.code || c == ')'.code || c == '\\'.code -> append('\\').append(c.toChar())
                    c < 32 || c > 126 -> append("\\%03o".format(c))
                    else -> append(c.toChar())
                }
            }
            append(") Tj\n")
        }
        append("ET\n")
    }
}

/** Abre páginas de PDF como imagens, pelo leitor do próprio Android. */
object PdfImport {
    fun pageCount(f: File): Int = wrap(f) { it.pageCount }

    fun render(f: File, page: Int, dpi: Float): Document = wrap(f) { pdf ->
        val count = pdf.pageCount
        pdf.openPage(page).use { pg ->
            // Páginas enormes ficam no limite de memória do aparelho.
            var k = dpi / 72f
            val limit = 60_000_000f
            if (pg.width * k * pg.height * k > limit) k = kotlin.math.sqrt(limit / (pg.width.toFloat() * pg.height))
            val bmp = Bitmap.createBitmap(max(1, (pg.width * k).toInt()), max(1, (pg.height * k).toInt()), Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            bmp.setHasAlpha(false)
            val name = f.nameWithoutExtension + if (count > 1) " (pág. ${page + 1})" else ""
            Codecs.fromBitmap(bmp, name, k * 72f)
        }
    }

    private fun <T> wrap(f: File, block: (PdfRenderer) -> T): T = try {
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use(block) }
    } catch (e: SecurityException) {
        throw CodecException("O PDF ${f.name} é protegido por senha.", e)
    } catch (e: java.io.IOException) {
        throw CodecException("Não foi possível abrir o PDF ${f.name}.", e)
    }
}

