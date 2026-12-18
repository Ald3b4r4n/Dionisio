package app.dionisio.android

import android.util.Log
import app.dionisio.codec.Codecs
import app.dionisio.codec.Cutout
import app.dionisio.codec.ImageFormat
import app.dionisio.codec.SaveOptions
import app.dionisio.docs.DocExport
import app.dionisio.docs.DocFormat
import app.dionisio.docs.DocOptions
import app.dionisio.docs.Ocr
import app.dionisio.docs.PdfImport
import app.dionisio.docs.TextMode
import app.dionisio.engine.Depth
import app.dionisio.engine.Document
import app.dionisio.engine.Effect
import app.dionisio.engine.Filters
import app.dionisio.engine.Look
import app.dionisio.engine.readArgb
import java.io.File
import kotlin.math.abs
import org.jetbrains.skia.Color
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Surface

/** Só na versão de teste: grava e reabre cada formato e registra no logcat (marca DIONISIO_TESTE). */
@Suppress("unused")
object SelfTest {
    private fun log(s: String) = Log.i("DIONISIO_TESTE", s)

    private fun sample(w: Int, h: Int, alpha: Boolean) = Surface.makeRasterN32Premul(w, h).use { s ->
        val c = s.canvas
        c.clear(if (alpha) 0 else Color.WHITE)
        val cols = intArrayOf(0xFF2F5D78.toInt(), 0xFF5E94B0.toInt(), 0xFFF3EDE0.toInt(), 0xFFB0413E.toInt(), 0xFF7A9A3B.toInt())
        for (k in 0 until 40) c.drawRect(org.jetbrains.skia.Rect.makeXYWH(w * k / 40f, 0f, w / 40f + 1, h * 0.6f), Paint().apply { color = cols[k * cols.size / 40] })
        c.drawCircle(w * 0.7f, h * 0.7f, h * 0.25f, Paint().apply { color = 0xC81F4459.toInt() })
        val tf = FontMgr.default.matchFamilyStyle("sans-serif", FontStyle.BOLD)
        c.drawString("Dionisio teste 123", w * 0.05f, h * 0.9f, Font(tf, h * 0.11f), Paint().apply { color = Color.BLACK })
        s.makeImageSnapshot()
    }

    private fun diff(a: Document, b: Document): Float {
        if (a.state.width != b.state.width || a.state.height != b.state.height) return -1f
        val pa = a.state.flatten(Depth.EIGHT, 0xFFFFFFFF.toInt()).use { it.readArgb() }
        val pb = b.state.flatten(Depth.EIGHT, 0xFFFFFFFF.toInt()).use { it.readArgb() }
        var sum = 0L
        for (i in pa.indices) for (s in intArrayOf(16, 8, 0)) sum += abs((pa[i] shr s and 255) - (pb[i] shr s and 255))
        return sum.toFloat() / (pa.size * 3)
    }

    fun run() {
        val dir = File(AppContext.app.cacheDir, "autoteste").apply { deleteRecursively(); mkdirs() }
        log("inicio; fontes do Skia: ${FontMgr.default.familiesCount}")
        val doc = sample(640, 400, true).use { Document.fromImage(it, Depth.EIGHT, "teste", false) }
        val doc16 = sample(640, 400, false).use { Document.fromImage(it, Depth.SIXTEEN, "teste16", true) }
        for (f in Codecs.writable) {
            val t = System.currentTimeMillis()
            runCatching {
                val file = File(dir, "teste.${f.ext}")
                Codecs.save(doc.state, doc.depth, doc.dpi, file, f, SaveOptions(quality = 90))
                val back = Codecs.open(file).document
                "${f.label}: ok ${file.length()} bytes, ${back.state.width}x${back.state.height}, diferença média ${"%.2f".format(diff(doc, back))}, ${System.currentTimeMillis() - t} ms"
            }.onSuccess(::log).onFailure { log("${f.label}: FALHOU ${it.message} / ${it.cause?.message}") }
        }
        for (f in listOf(ImageFormat.PNG, ImageFormat.TIFF, ImageFormat.PSD, ImageFormat.JXL)) {
            runCatching {
                val file = File(dir, "teste16.${f.ext}")
                Codecs.save(doc16.state, doc16.depth, doc16.dpi, file, f, SaveOptions(quality = 90, lossless = true, sixteenBit = true))
                val back = Codecs.open(file).document
                "${f.label} 16 bits: reaberto com ${back.depth.bits} bits, ${file.length()} bytes, diferença ${"%.2f".format(diff(doc16, back))}"
            }.onSuccess(::log).onFailure { log("${f.label} 16 bits: FALHOU ${it.message} / ${it.cause?.message}") }
        }
        runCatching {
            val jpg = File(dir, "original.jpg")
            Codecs.save(doc.state, doc.depth, doc.dpi, jpg, ImageFormat.JPEG, SaveOptions(quality = 85))
            val out = File(dir, "lote").apply { mkdirs() }
            val jxl = Codecs.convert(jpg, out, ImageFormat.JXL, SaveOptions(), true)
            val back = Codecs.convert(jxl, out, ImageFormat.JPEG, SaveOptions(), true)
            "JPEG para JPEG XL sem perda: ${jpg.length()} -> ${jxl.length()} bytes; volta idêntica: ${back.readBytes().contentEquals(jpg.readBytes())}"
        }.onSuccess(::log).onFailure { log("JPEG <-> JXL: FALHOU ${it.message} / ${it.cause?.message}") }
        runCatching {
            val words = sample(1280, 800, false).use { Ocr.read(it, "") }
            "OCR: ${words.joinToString(" | ") { it.text }}"
        }.onSuccess(::log).onFailure { log("OCR: FALHOU ${it.message} / ${it.cause?.message}") }
        for (fmt in DocFormat.entries) {
            runCatching {
                val f = File(dir, "doc.${fmt.ext}")
                DocExport.export(listOf(doc16), f, DocOptions(fmt, text = if (fmt == DocFormat.TXT) TextMode.TEXT else TextMode.IMAGE_TEXT, title = "Teste"))
                val extra = if (fmt == DocFormat.PDF) {
                    val n = PdfImport.pageCount(f)
                    val page = PdfImport.render(f, 0, 150f)
                    ", $n página(s), página aberta com ${page.state.width}x${page.state.height}"
                } else ""
                "${fmt.label}: ok ${f.length()} bytes$extra"
            }.onSuccess(::log).onFailure { log("${fmt.label}: FALHOU ${it.message} / ${it.cause?.message}") }
        }
        runCatching {
            val t = System.currentTimeMillis()
            val r = Cutout.remove(doc16.state.layers[0].tiles)
            "Remover fundo: modelo ${Cutout.available}, resultado ${if (r != null) "ok" else "vazio"} em ${System.currentTimeMillis() - t} ms"
        }.onSuccess(::log).onFailure { log("Remover fundo: FALHOU ${it.message} / ${it.cause?.message}") }
        runCatching {
            sample(1600, 1200, false).use { src ->
                val before = src.readArgb()
                val t = System.currentTimeMillis()
                val same = Look.entries.filter { l -> Filters.look(src, Depth.EIGHT, l).use { it.readArgb() }.contentEquals(before) } +
                    Effect.entries.filter { e -> Filters.apply(src, e, e.default, Depth.EIGHT).use { it.readArgb() }.contentEquals(before) }
                "Filtros e efeitos: ${Look.entries.size + Effect.entries.size} aplicados em ${System.currentTimeMillis() - t} ms; sem mudança: ${same.ifEmpty { "nenhum" }}"
            }
        }.onSuccess(::log).onFailure { log("Filtros: FALHOU ${it.message} / ${it.cause?.message}") }
        log("fim")
    }
}
