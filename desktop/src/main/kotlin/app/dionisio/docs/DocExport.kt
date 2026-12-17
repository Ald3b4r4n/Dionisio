package app.dionisio.docs

import app.dionisio.codec.CodecException
import app.dionisio.codec.Codecs
import app.dionisio.codec.OcrLine
import app.dionisio.codec.WinBridge
import app.dionisio.engine.Depth
import app.dionisio.engine.Document
import app.dionisio.engine.Geometry
import app.dionisio.engine.Resample
import app.dionisio.engine.Tiles
import app.dionisio.engine.imageFromArgb
import app.dionisio.engine.irect
import app.dionisio.engine.readArgb
import java.awt.image.BufferedImage
import java.io.File
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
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

enum class DocFormat(val label: String, val ext: String, val about: String, val paged: Boolean, val editableText: Boolean) {
    PDF("PDF", "pdf", "Para imprimir, enviar e arquivar", true, false),
    DOCX("Word", "docx", "Documento do Microsoft Word", true, true),
    ODT("LibreOffice", "odt", "OpenDocument, abre no Google Docs", true, true),
    PPTX("PowerPoint", "pptx", "Um slide por imagem", false, false),
    RTF("Rich Text", "rtf", "Abre em qualquer editor de texto", true, true),
    HTML("Página web", "html", "Um arquivo só, com a imagem embutida", false, true),
    TXT("Texto puro", "txt", "Somente o texto reconhecido", false, true),
}

enum class TextMode(val label: String, val about: String) {
    IMAGE("Só a imagem", "A imagem ocupa a página"),
    IMAGE_TEXT("Imagem e texto", "Reconhece o texto (OCR) e mantém a imagem"),
    TEXT("Só o texto editável", "Transforma a imagem em texto que você pode corrigir"),
}

data class DocOptions(
    val format: DocFormat = DocFormat.PDF,
    val setup: PageSetup = PageSetup(),
    val text: TextMode = TextMode.IMAGE,
    val language: String = "",
    /** 0 = sem perda (PNG); senão, qualidade JPEG. */
    val jpegQuality: Int = 0,
    val title: String = "Documento",
)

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

/** Exporta as imagens abertas para documentos. Cada imagem vira uma página ou seção. */
object DocExport {
    private class Item(val image: Image, val dpi: Float, val ocr: List<OcrLine>) {
        val w get() = image.width
        val h get() = image.height
    }

    fun export(docs: List<Document>, target: File, o: DocOptions, progress: (String) -> Unit = {}) {
        require(docs.isNotEmpty())
        val needText = o.text != TextMode.IMAGE || o.format == DocFormat.TXT
        val items = ArrayList<Item>()
        try {
            docs.forEachIndexed { i, d ->
                if (needText) progress("Reconhecendo o texto (${i + 1} de ${docs.size})…")
                val img = d.state.flatten(Depth.EIGHT, 0xFFFFFFFF.toInt())
                items += Item(img, d.dpi, if (needText) recognize(img, o.language) else emptyList())
            }
            if (needText && items.all { it.ocr.isEmpty() } && (o.text == TextMode.TEXT || o.format == DocFormat.TXT)) {
                throw CodecException("Nenhum texto foi reconhecido na imagem.")
            }
            progress("Gravando ${o.format.label}…")
            Codecs.atomicWrite(target) { f ->
                when (o.format) {
                    DocFormat.PDF -> pdf(items, f, o)
                    DocFormat.DOCX -> docx(items, f, o)
                    DocFormat.ODT -> odt(items, f, o)
                    DocFormat.PPTX -> pptx(items, f, o)
                    DocFormat.RTF -> rtf(items, f, o)
                    DocFormat.HTML -> html(items, f, o)
                    DocFormat.TXT -> f.writeText(items.joinToString("\r\n\r\n") { paragraphs(it).joinToString("\r\n\r\n") { p -> p.text } })
                }
            }
        } finally {
            items.forEach { it.image.close() }
        }
    }

    /** OCR do Windows. Imagens pequenas são ampliadas: o reconhecimento melhora muito acima de ~30 px por letra. */
    fun recognize(img: Image, language: String): List<OcrLine> {
        val side = max(img.width, img.height)
        val k = when {
            side > 9000 -> 9000f / side
            side < 1600 -> min(2.5f, 2400f / side)
            else -> 1f
        }
        val scaled = if (k == 1f) img else Geometry.scale(img, max(1, (img.width * k).roundToInt()), max(1, (img.height * k).roundToInt()), Resample.BEST, Depth.EIGHT)
        val png = File.createTempFile("dionisio-ocr", ".png")
        try {
            png.writeBytes(scaled.encodeToData(EncodedImageFormat.PNG, 100, 3)!!.bytes)
            return WinBridge.ocr(png, language).map { l -> OcrLine(l.words.map { it.copy(x = it.x / k, y = it.y / k, w = it.w / k, h = it.h / k) }) }
        } finally {
            png.delete()
            if (scaled !== img) scaled.close()
        }
    }

    class Paragraph(val text: String, val heightPx: Float)

    /** Junta linhas vizinhas de mesmo tamanho em parágrafos. */
    private fun paragraphs(item: Item): List<Paragraph> {
        val out = ArrayList<Paragraph>()
        var cur = ArrayList<OcrLine>()
        fun flush() {
            if (cur.isNotEmpty()) out += Paragraph(cur.joinToString(" ") { it.text }.replace(Regex("(\\p{L})- (\\p{Ll})"), "$1$2"), cur.map { it.height }.average().toFloat())
            cur = ArrayList()
        }
        for (l in item.ocr) {
            val prev = cur.lastOrNull()
            if (prev != null) {
                val gap = l.top - prev.bottom
                val h = max(prev.height, l.height)
                val sameSize = abs(prev.height - l.height) < h * 0.35f
                val sameColumn = abs(prev.x - l.x) < h * 2.5f
                if (gap > h * 0.9f || gap < -h || !sameSize || !sameColumn) flush()
            }
            cur += l
        }
        flush()
        return out
    }

    /** Altura da linha em pixels → corpo em pontos, no DPI do documento. */
    private fun points(p: Paragraph, item: Item): Int = (p.heightPx * 72f / max(item.dpi, 96f) * 0.95f).roundToInt().coerceIn(9, 36)

    private class Picture(val bytes: ByteArray, val ext: String, val mime: String)

    private fun picture(img: Image, quality: Int): Picture =
        if (quality > 0) Picture(img.encodeToData(EncodedImageFormat.JPEG, quality, 0)!!.bytes, "jpg", "image/jpeg")
        else Picture(img.encodeToData(EncodedImageFormat.PNG, 100, 6)!!.bytes, "png", "image/png")

    private fun crop(img: Image, s: RectF): Image {
        val r = irect(s.x.toInt(), s.y.toInt(), min(img.width, kotlin.math.ceil(s.x + s.w).toInt()), min(img.height, kotlin.math.ceil(s.y + s.h).toInt()))
        return Depth.EIGHT.surface(r.width, r.height).use { c ->
            c.canvas.drawImage(img, -r.left.toFloat(), -r.top.toFloat())
            c.makeImageSnapshot()
        }
    }

    // ---- PDF

    private fun pdf(items: List<Item>, f: File, o: DocOptions) {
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
                    val part = if (whole) item.image else crop(item.image, s.src)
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
    private fun textLayer(cs: PDPageContentStream, font: PDType1Font, item: Item, p: Page) {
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

    // ---- Formatos em ZIP (DOCX, PPTX, ODT)

    private fun esc(s: String) = buildString {
        for (c in s) when {
            c == '&' -> append("&amp;")
            c == '<' -> append("&lt;")
            c == '>' -> append("&gt;")
            c == '"' -> append("&quot;")
            c < ' ' && c != '\t' && c != '\n' -> {}
            else -> append(c)
        }
    }

    private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"

    private class Zip(f: File) : AutoCloseable {
        private val z = ZipOutputStream(f.outputStream().buffered())

        fun put(name: String, bytes: ByteArray, stored: Boolean = false) {
            val e = ZipEntry(name)
            if (stored) {
                e.method = ZipEntry.STORED
                e.size = bytes.size.toLong()
                e.crc = CRC32().also { it.update(bytes) }.value
            }
            z.putNextEntry(e)
            z.write(bytes)
            z.closeEntry()
        }

        fun put(name: String, text: String) = put(name, text.toByteArray())
        override fun close() = z.close()
    }

    private fun emu(pt: Float) = (pt * 12700).roundToLong()
    private fun twips(pt: Float) = (pt * 20).roundToInt()

    private fun core(title: String): String {
        val now = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
        return XML + """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><dc:title>${esc(title)}</dc:title><dcterms:created xsi:type="dcterms:W3CDTF">$now</dcterms:created><dcterms:modified xsi:type="dcterms:W3CDTF">$now</dcterms:modified></cp:coreProperties>"""
    }

    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PKG = "http://schemas.openxmlformats.org/package/2006"
    private const val ROOT_RELS_CORE = """<Relationship Id="rId2" Type="$PKG/relationships/metadata/core-properties" Target="docProps/core.xml"/>"""

    /** Uma página de conteúdo: trecho da imagem já diagramado, ou parágrafos. */
    private fun layoutOf(item: Item, o: DocOptions) = PageLayout.pages(o.setup, item.w, item.h, item.dpi).map { p ->
        // O Word aceita páginas de até 22 polegadas.
        val k = min(1f, 1584f / max(p.width, p.height))
        if (k == 1f) p else Page(p.width * k, p.height * k, p.margin * k, Slice(p.slice.src, RectF(p.slice.dst.x * k, p.slice.dst.y * k, p.slice.dst.w * k, p.slice.dst.h * k)))
    }

    private fun docx(items: List<Item>, f: File, o: DocOptions) = Zip(f).use { z ->
        val body = StringBuilder()
        val rels = StringBuilder()
        var n = 0
        class Sect(val w: Float, val h: Float, val m: Float, val xml: String)
        val sections = ArrayList<Sect>()

        fun text(item: Item) = paragraphs(item).joinToString("") { p ->
            val sz = points(p, item) * 2
            """<w:p><w:r><w:rPr><w:sz w:val="$sz"/><w:szCs w:val="$sz"/></w:rPr><w:t xml:space="preserve">${esc(p.text)}</w:t></w:r></w:p>"""
        }

        for (item in items) {
            val pages = layoutOf(item, o)
            if (o.text != TextMode.TEXT) for (p in pages) {
                n++
                val s = p.slice
                val whole = s.src.w >= item.w - 0.5f && s.src.h >= item.h - 0.5f
                val part = if (whole) item.image else crop(item.image, s.src)
                val pic = picture(part, o.jpegQuality)
                if (!whole) part.close()
                z.put("word/media/imagem$n.${pic.ext}", pic.bytes)
                rels.append("""<Relationship Id="img$n" Type="$REL/image" Target="media/imagem$n.${pic.ext}"/>""")
                // Ancorada à página: posição exata, sem empurrar uma segunda página em branco.
                val cx = emu(s.dst.w)
                val cy = emu(s.dst.h)
                sections += Sect(p.width, p.height, p.margin, """<w:p><w:pPr><w:spacing w:after="0" w:line="240" w:lineRule="auto"/></w:pPr><w:r><w:drawing><wp:anchor distT="0" distB="0" distL="0" distR="0" simplePos="0" relativeHeight="$n" behindDoc="0" locked="0" layoutInCell="1" allowOverlap="1"><wp:simplePos x="0" y="0"/><wp:positionH relativeFrom="page"><wp:posOffset>${emu(s.dst.x)}</wp:posOffset></wp:positionH><wp:positionV relativeFrom="page"><wp:posOffset>${emu(s.dst.y)}</wp:posOffset></wp:positionV><wp:extent cx="$cx" cy="$cy"/><wp:effectExtent l="0" t="0" r="0" b="0"/><wp:wrapTopAndBottom/><wp:docPr id="$n" name="Imagem $n"/><wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect="1"/></wp:cNvGraphicFramePr><a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic><pic:nvPicPr><pic:cNvPr id="$n" name="Imagem $n"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed="img$n"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:anchor></w:drawing></w:r></w:p>""")
            }
            if (item.ocr.isNotEmpty()) pages.first().let { p -> sections += Sect(p.width, p.height, max(p.margin, 42f), text(item)) }
        }
        sections.forEachIndexed { i, s ->
            val land = if (s.w > s.h) " w:orient=\"landscape\"" else ""
            val m = twips(s.m)
            val pr = """<w:sectPr><w:pgSz w:w="${twips(s.w)}" w:h="${twips(s.h)}"$land/><w:pgMar w:top="$m" w:right="$m" w:bottom="$m" w:left="$m" w:header="0" w:footer="0" w:gutter="0"/></w:sectPr>"""
            body.append(s.xml)
            body.append(if (i == sections.lastIndex) pr else """<w:p><w:pPr><w:spacing w:before="0" w:after="0" w:line="20" w:lineRule="exact"/>$pr</w:pPr></w:p>""")
        }
        z.put("[Content_Types].xml", XML + """<Types xmlns="$PKG/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Default Extension="png" ContentType="image/png"/><Default Extension="jpg" ContentType="image/jpeg"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/><Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>""")
        z.put("_rels/.rels", XML + """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/officeDocument" Target="word/document.xml"/>$ROOT_RELS_CORE</Relationships>""")
        z.put("docProps/core.xml", core(o.title))
        z.put("word/styles.xml", XML + """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Calibri" w:cs="Calibri"/><w:sz w:val="22"/><w:szCs w:val="22"/><w:lang w:val="${o.language.ifEmpty { "pt-BR" }}"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after="160" w:line="259" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults><w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style></w:styles>""")
        z.put("word/_rels/document.xml.rels", XML + """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/styles" Target="styles.xml"/>$rels</Relationships>""")
        z.put("word/document.xml", XML + """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="$REL" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><w:body>$body</w:body></w:document>""")
    }

    private fun odt(items: List<Item>, f: File, o: DocOptions) = Zip(f).use { z ->
        z.put("mimetype", "application/vnd.oasis.opendocument.text".toByteArray(), stored = true)
        val body = StringBuilder()
        val auto = StringBuilder()
        val layouts = StringBuilder()
        val masters = StringBuilder()
        val manifest = StringBuilder()
        var n = 0
        var sec = 0
        fun pt(v: Float) = "%.2fpt".format(java.util.Locale.ROOT, v)

        fun section(w: Float, h: Float, m: Float) {
            sec++
            layouts.append("""<style:page-layout style:name="L$sec"><style:page-layout-properties fo:page-width="${pt(w)}" fo:page-height="${pt(h)}" style:print-orientation="${if (w > h) "landscape" else "portrait"}" fo:margin="${pt(m)}"/></style:page-layout>""")
            masters.append("""<style:master-page style:name="${if (sec == 1) "Standard" else "M$sec"}" style:page-layout-name="L$sec"/>""")
            auto.append("""<style:style style:name="B$sec" style:family="paragraph" style:parent-style-name="Standard" style:master-page-name="${if (sec == 1) "Standard" else "M$sec"}"><style:paragraph-properties style:page-number="auto"/></style:style>""")
        }
        for (item in items) {
            val pages = layoutOf(item, o)
            if (o.text != TextMode.TEXT) for (p in pages) {
                n++
                val s = p.slice
                val whole = s.src.w >= item.w - 0.5f && s.src.h >= item.h - 0.5f
                val part = if (whole) item.image else crop(item.image, s.src)
                val pic = picture(part, o.jpegQuality)
                if (!whole) part.close()
                z.put("Pictures/imagem$n.${pic.ext}", pic.bytes)
                manifest.append("""<manifest:file-entry manifest:full-path="Pictures/imagem$n.${pic.ext}" manifest:media-type="${pic.mime}"/>""")
                section(p.width, p.height, p.margin)
                body.append("""<text:p text:style-name="B$sec"><draw:frame draw:style-name="G" draw:name="Imagem $n" text:anchor-type="paragraph" svg:x="${pt(s.dst.x - p.margin)}" svg:y="${pt(s.dst.y - p.margin)}" svg:width="${pt(s.dst.w)}" svg:height="${pt(s.dst.h)}"><draw:image xlink:href="Pictures/imagem$n.${pic.ext}" xlink:type="simple" xlink:show="embed" xlink:actuate="onLoad"/></draw:frame></text:p>""")
            }
            if (item.ocr.isNotEmpty()) {
                pages.first().let { section(it.width, it.height, max(it.margin, 42f)) }
                paragraphs(item).forEachIndexed { i, p ->
                    val sz = points(p, item)
                    val st = "T${sec}_$i"
                    auto.append("""<style:style style:name="$st" style:family="text"><style:text-properties fo:font-size="${sz}pt"/></style:style>""")
                    body.append("""<text:p text:style-name="${if (i == 0) "B$sec" else "Standard"}"><text:span text:style-name="$st">${esc(p.text)}</text:span></text:p>""")
                }
            }
        }
        val ns = """xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:style="urn:oasis:names:tc:opendocument:xmlns:style:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:draw="urn:oasis:names:tc:opendocument:xmlns:drawing:1.0" xmlns:fo="urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0" xmlns:svg="urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0" xmlns:xlink="http://www.w3.org/1999/xlink" xmlns:dc="http://purl.org/dc/elements/1.1/" office:version="1.2""""
        z.put("content.xml", XML + """<office:document-content $ns><office:automatic-styles><style:style style:name="G" style:family="graphic"><style:graphic-properties style:wrap="none" style:vertical-pos="from-top" style:vertical-rel="paragraph" style:horizontal-pos="from-left" style:horizontal-rel="paragraph"/></style:style>$auto</office:automatic-styles><office:body><office:text>$body</office:text></office:body></office:document-content>""")
        z.put("styles.xml", XML + """<office:document-styles $ns><office:styles><style:style style:name="Standard" style:family="paragraph"><style:paragraph-properties fo:margin-bottom="8pt"/><style:text-properties fo:font-family="Calibri" fo:font-size="11pt"/></style:style></office:styles><office:automatic-styles>$layouts</office:automatic-styles><office:master-styles>$masters</office:master-styles></office:document-styles>""")
        z.put("meta.xml", XML + """<office:document-meta $ns><office:meta><dc:title>${esc(o.title)}</dc:title></office:meta></office:document-meta>""")
        z.put("META-INF/manifest.xml", XML + """<manifest:manifest xmlns:manifest="urn:oasis:names:tc:opendocument:xmlns:manifest:1.0" manifest:version="1.2"><manifest:file-entry manifest:full-path="/" manifest:version="1.2" manifest:media-type="application/vnd.oasis.opendocument.text"/><manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/><manifest:file-entry manifest:full-path="styles.xml" manifest:media-type="text/xml"/><manifest:file-entry manifest:full-path="meta.xml" manifest:media-type="text/xml"/>$manifest</manifest:manifest>""")
    }

    private fun pptx(items: List<Item>, f: File, o: DocOptions) = Zip(f).use { z ->
        val ns = """xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="$REL" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main""""
        val tree = """<p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>"""
        // O slide segue a proporção da primeira imagem, com 13,33" no lado maior.
        val first = items.first()
        val k = 12_192_000f / max(first.w, first.h)
        val sw = max(914_400L, (first.w * k).roundToLong())
        val sh = max(914_400L, (first.h * k).roundToLong())
        val types = StringBuilder()
        val ids = StringBuilder()
        val rels = StringBuilder()
        items.forEachIndexed { i, item ->
            val n = i + 1
            val pic = picture(item.image, o.jpegQuality)
            z.put("ppt/media/imagem$n.${pic.ext}", pic.bytes)
            val s = min(sw.toFloat() / item.w, sh.toFloat() / item.h)
            val cx = (item.w * s).roundToLong()
            val cy = (item.h * s).roundToLong()
            val alt = esc(item.ocr.joinToString(" ") { it.text }.take(900))
            z.put("ppt/slides/slide$n.xml", XML + """<p:sld $ns><p:cSld><p:spTree>$tree<p:pic><p:nvPicPr><p:cNvPr id="2" name="Imagem $n" descr="$alt"/><p:cNvPicPr><a:picLocks noChangeAspect="1"/></p:cNvPicPr><p:nvPr/></p:nvPicPr><p:blipFill><a:blip r:embed="rId2"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x="${(sw - cx) / 2}" y="${(sh - cy) / 2}"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr></p:pic></p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>""")
            z.put("ppt/slides/_rels/slide$n.xml.rels", XML + """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/slideLayout" Target="../slideLayouts/slideLayout1.xml"/><Relationship Id="rId2" Type="$REL/image" Target="../media/imagem$n.${pic.ext}"/></Relationships>""")
            types.append("""<Override PartName="/ppt/slides/slide$n.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
            ids.append("""<p:sldId id="${255 + n}" r:id="rId${n + 2}"/>""")
            rels.append("""<Relationship Id="rId${n + 2}" Type="$REL/slide" Target="slides/slide$n.xml"/>""")
        }
        z.put("[Content_Types].xml", XML + """<Types xmlns="$PKG/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Default Extension="png" ContentType="image/png"/><Default Extension="jpg" ContentType="image/jpeg"/><Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/><Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/><Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/><Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/><Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>$types</Types>""")
        z.put("_rels/.rels", XML + """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/officeDocument" Target="ppt/presentation.xml"/>$ROOT_RELS_CORE</Relationships>""")
        z.put("docProps/core.xml", core(o.title))
        z.put("ppt/presentation.xml", XML + """<p:presentation $ns><p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst><p:sldIdLst>$ids</p:sldIdLst><p:sldSz cx="$sw" cy="$sh"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>""")
        z.put("ppt/_rels/presentation.xml.rels", XML + """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/slideMaster" Target="slideMasters/slideMaster1.xml"/><Relationship Id="rId2" Type="$REL/theme" Target="theme/theme1.xml"/>$rels</Relationships>""")
        z.put("ppt/slideMasters/slideMaster1.xml", XML + """<p:sldMaster $ns><p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val="FFFFFF"/></a:solidFill><a:effectLst/></p:bgPr></p:bg><p:spTree>$tree</p:spTree></p:cSld><p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/><p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst></p:sldMaster>""")
        z.put("ppt/slideMasters/_rels/slideMaster1.xml.rels", XML + """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/slideLayout" Target="../slideLayouts/slideLayout1.xml"/><Relationship Id="rId2" Type="$REL/theme" Target="../theme/theme1.xml"/></Relationships>""")
        z.put("ppt/slideLayouts/slideLayout1.xml", XML + """<p:sldLayout $ns type="blank"><p:cSld name="Em branco"><p:spTree>$tree</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>""")
        z.put("ppt/slideLayouts/_rels/slideLayout1.xml.rels", XML + """<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/slideMaster" Target="../slideMasters/slideMaster1.xml"/></Relationships>""")
        fun c(name: String, v: String) = "<a:$name><a:srgbClr val=\"$v\"/></a:$name>"
        val line = """<a:ln w="6350"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>"""
        val fill = """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill>"""
        val fx = "<a:effectStyle><a:effectLst/></a:effectStyle>"
        z.put("ppt/theme/theme1.xml", XML + """<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Dionisio"><a:themeElements><a:clrScheme name="Dionisio">${c("dk1", "1F2A33")}${c("lt1", "FFFFFF")}${c("dk2", "2F5D78")}${c("lt2", "F6F1E6")}${c("accent1", "3A7593")}${c("accent2", "A9CBDD")}${c("accent3", "D9D0BF")}${c("accent4", "6B8E7F")}${c("accent5", "B08968")}${c("accent6", "7A8B99")}${c("hlink", "2F5D78")}${c("folHlink", "7A8B99")}</a:clrScheme><a:fontScheme name="Dionisio"><a:majorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont><a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont></a:fontScheme><a:fmtScheme name="Dionisio"><a:fillStyleLst>$fill$fill$fill</a:fillStyleLst><a:lnStyleLst>$line$line$line</a:lnStyleLst><a:effectStyleLst>$fx$fx$fx</a:effectStyleLst><a:bgFillStyleLst>$fill$fill$fill</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>""")
    }

    // ---- RTF e HTML

    private fun rtfText(s: String) = buildString {
        for (c in s) when {
            c == '\\' || c == '{' || c == '}' -> append('\\').append(c)
            c.code < 128 -> append(c)
            else -> append("\\u").append(c.code.toShort()).append('?')
        }
    }

    private fun rtf(items: List<Item>, f: File, o: DocOptions) = f.bufferedWriter(Charsets.US_ASCII).use { out ->
        out.write("{\\rtf1\\ansi\\ansicpg1252\\deff0\\uc1{\\fonttbl{\\f0 Calibri;}}{\\info{\\title ${rtfText(o.title)}}}\n")
        var firstSection = true
        fun section(p: Page, m: Float) {
            if (!firstSection) out.write("\\sect\n")
            firstSection = false
            out.write("\\sectd\\sbkpage\\pgwsxn${twips(p.width)}\\pghsxn${twips(p.height)}${if (p.width > p.height) "\\lndscpsxn" else ""}\\marglsxn${twips(m)}\\margrsxn${twips(m)}\\margtsxn${twips(m)}\\margbsxn${twips(m)}\\headery0\\footery0\n")
        }
        val hex = "0123456789abcdef".toCharArray()
        for (item in items) {
            val pages = layoutOf(item, o)
            if (o.text != TextMode.TEXT) for (p in pages) {
                section(p, p.margin)
                val s = p.slice
                val whole = s.src.w >= item.w - 0.5f && s.src.h >= item.h - 0.5f
                val part = if (whole) item.image else crop(item.image, s.src)
                val pic = picture(part, o.jpegQuality)
                // 2% menor que a área útil: no fluxo do texto a linha precisa caber inteira na página.
                val k = 0.98f
                out.write("\\pard\\plain\\f0\\fs2\\${if (o.setup.center) "qc" else "ql"}\\sb${max(0, twips(s.dst.y - p.margin))}{\\pict\\${if (pic.ext == "png") "pngblip" else "jpegblip"}\\picw${part.width}\\pich${part.height}\\picwgoal${twips(s.dst.w * k)}\\pichgoal${twips(s.dst.h * k)}\n")
                if (!whole) part.close()
                val sb = StringBuilder(pic.bytes.size * 2 + pic.bytes.size / 32)
                pic.bytes.forEachIndexed { i, b ->
                    sb.append(hex[b.toInt() shr 4 and 15]).append(hex[b.toInt() and 15])
                    if (i % 64 == 63) sb.append('\n')
                }
                out.write(sb.toString())
                out.write("}\n")
            }
            if (item.ocr.isNotEmpty()) {
                section(pages.first(), max(pages.first().margin, 42f))
                for (p in paragraphs(item)) out.write("\\pard\\plain\\f0\\fs${points(p, item) * 2}\\sa160 ${rtfText(p.text)}\\par\n")
            }
        }
        out.write("}")
    }

    private fun html(items: List<Item>, f: File, o: DocOptions) {
        val body = StringBuilder()
        for (item in items) {
            body.append("<section>\n")
            if (o.text != TextMode.TEXT) {
                val pic = picture(item.image, o.jpegQuality)
                body.append("<img width=\"${item.w}\" height=\"${item.h}\" alt=\"${esc(item.ocr.joinToString(" ") { it.text })}\" src=\"data:${pic.mime};base64,${Base64.getEncoder().encodeToString(pic.bytes)}\">\n")
            }
            paragraphs(item).forEach { body.append("<p style=\"font-size:${points(it, item)}pt\">${esc(it.text)}</p>\n") }
            body.append("</section>\n")
        }
        f.writeText(
            """
            |<!DOCTYPE html>
            |<html lang="pt-BR">
            |<head>
            |<meta charset="utf-8">
            |<meta name="viewport" content="width=device-width, initial-scale=1">
            |<title>${esc(o.title)}</title>
            |<style>body{margin:0;padding:24px;background:#f6f1e6;color:#1f2a33;font-family:Calibri,"Segoe UI",sans-serif}section{max-width:1200px;margin:0 auto 32px}img{display:block;max-width:100%;height:auto;margin:0 auto}p{line-height:1.45}</style>
            |</head>
            |<body>
            |$body</body>
            |</html>
            |
            """.trimMargin(),
        )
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

/** Resultado do OCR como texto corrido, para a área de transferência. */
fun ocrText(lines: List<OcrLine>): String = lines.joinToString("\n") { it.text }
