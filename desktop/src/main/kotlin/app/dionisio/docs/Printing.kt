package app.dionisio.docs

import app.dionisio.codec.CodecException
import app.dionisio.engine.Depth
import app.dionisio.engine.Document
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.awt.print.PageFormat
import java.awt.print.Pageable
import java.awt.print.Paper as AwtPaper
import java.awt.print.Printable
import java.awt.print.PrinterException
import java.awt.print.PrinterJob
import java.io.File
import javax.print.PrintService
import javax.print.PrintServiceLookup
import javax.print.attribute.HashPrintRequestAttributeSet
import javax.print.attribute.standard.Chromaticity
import javax.print.attribute.standard.Copies
import javax.print.attribute.standard.Destination
import kotlin.math.max
import kotlin.math.min

/** Impressão pelo Windows com a mesma diagramação da prévia. */
object Printing {
    fun printers(): List<PrintService> {
        val all = PrintServiceLookup.lookupPrintServices(null, null).toList()
        val def = PrintServiceLookup.lookupDefaultPrintService() ?: return all
        return listOfNotNull(all.firstOrNull { it.name == def.name }) + all.filter { it.name != def.name }
    }

    /** [toFile] existe para impressoras virtuais e testes: grava a saída no arquivo. */
    fun print(docs: List<Document>, setup: PageSetup, service: PrintService, copies: Int, gray: Boolean, title: String, toFile: File? = null) {
        class Sheet(val page: Page, val image: () -> BufferedImage)
        val sheets = ArrayList<Sheet>()
        for (d in docs) {
            val img by lazy(LazyThreadSafetyMode.NONE) {
                d.state.flatten(Depth.EIGHT, 0xFFFFFFFF.toInt()).use { it.toBuffered() }.let { b ->
                    if (!gray) b else BufferedImage(b.width, b.height, BufferedImage.TYPE_BYTE_GRAY).also { g -> g.createGraphics().apply { drawImage(b, 0, 0, null); dispose() } }
                }
            }
            PageLayout.pages(setup, d.state.width, d.state.height, d.dpi).forEach { p -> sheets += Sheet(p) { img } }
        }
        val job = PrinterJob.getPrinterJob()
        job.jobName = title
        try {
            job.printService = service
        } catch (e: PrinterException) {
            throw CodecException("A impressora ${service.name} não está disponível.", e)
        }
        job.setPageable(object : Pageable {
            override fun getNumberOfPages() = sheets.size
            override fun getPageFormat(i: Int) = sheets[i].page.let { p ->
                PageFormat().apply {
                    paper = AwtPaper().apply {
                        val w = min(p.width, p.height).toDouble()
                        val h = max(p.width, p.height).toDouble()
                        setSize(w, h)
                        setImageableArea(0.0, 0.0, w, h)
                    }
                    orientation = if (p.width > p.height) PageFormat.LANDSCAPE else PageFormat.PORTRAIT
                }
            }
            override fun getPrintable(i: Int) = Printable { g: Graphics, _, _ ->
                draw(g as Graphics2D, sheets[i].page, sheets[i].image())
                Printable.PAGE_EXISTS
            }
        })
        val attrs = HashPrintRequestAttributeSet().apply {
            add(Copies(copies.coerceIn(1, 99)))
            add(if (gray) Chromaticity.MONOCHROME else Chromaticity.COLOR)
            toFile?.let { add(Destination(it.toURI())) }
        }
        try {
            job.print(attrs)
        } catch (e: PrinterException) {
            throw CodecException("A impressão falhou: ${e.message ?: "sem detalhes do Windows"}", e)
        }
    }

    private fun draw(g: Graphics2D, p: Page, img: BufferedImage) {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        val s = p.slice
        val old = g.clip
        g.clip(java.awt.geom.Rectangle2D.Float(s.dst.x, s.dst.y, s.dst.w, s.dst.h))
        val t = java.awt.geom.AffineTransform()
        t.translate(s.dst.x.toDouble(), s.dst.y.toDouble())
        t.scale((s.dst.w / s.src.w).toDouble(), (s.dst.h / s.src.h).toDouble())
        t.translate(-s.src.x.toDouble(), -s.src.y.toDouble())
        g.drawImage(img, t, null)
        g.clip = old
    }
}
