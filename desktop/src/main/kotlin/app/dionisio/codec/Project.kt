package app.dionisio.codec

import app.dionisio.engine.Adjust
import app.dionisio.engine.Depth
import app.dionisio.engine.DocState
import app.dionisio.engine.Document
import app.dionisio.engine.FileRef
import app.dionisio.engine.Layer
import app.dionisio.engine.LayerBlend
import app.dionisio.engine.Look
import app.dionisio.engine.TextBlock
import app.dionisio.engine.Tiles
import app.dionisio.engine.Tune
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/**
 * Projeto .dionisio: um ZIP com projeto.properties, previa.png e os blocos de cada camada.
 * Guarda camadas, mistura, opacidade e os 16 bits, sem perda.
 */
object Project {
    const val EXT = "dionisio"
    private const val VERSION = 2

    /** Escrita nas camadas de texto e de ajuste: versões antigas recusam o arquivo em vez de perdê-las. */
    private fun versionFor(s: DocState) = if (s.layers.all { it.plain }) 1 else VERSION

    private fun f16(w: Int, h: Int) = ImageInfo(w, h, ColorType.RGBA_F16, ColorAlphaType.PREMUL, ColorSpace.sRGB)

    private fun encode(img: Image, depth: Depth): ByteArray =
        if (depth == Depth.EIGHT) {
            img.encodeToData(EncodedImageFormat.PNG, 100, 3)!!.bytes
        } else {
            val info = f16(img.width, img.height)
            Bitmap().use { b ->
                check(b.allocPixels(info) && img.readPixels(b)) { "Não foi possível ler a camada" }
                b.readPixels(info, info.minRowBytes, 0, 0)!!
            }
        }

    fun save(doc: Document, state: DocState, target: File) = Codecs.atomicWrite(target) { tmp ->
        ZipOutputStream(tmp.outputStream().buffered(1 shl 20)).use { zip ->
            fun put(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            val p = Properties()
            p["versao"] = "${versionFor(state)}"
            p["largura"] = "${state.width}"
            p["altura"] = "${state.height}"
            p["bits"] = "${doc.depth.bits}"
            p["dpi"] = "${doc.dpi}"
            p["ativa"] = "${state.active}"
            p["camadas"] = "${state.layers.size}"
            p["bloco"] = "${Tiles.SIZE}"
            state.layers.forEachIndexed { i, l ->
                p["camada.$i.nome"] = l.name
                p["camada.$i.visivel"] = "${l.visible}"
                p["camada.$i.opacidade"] = "${l.opacity}"
                p["camada.$i.mistura"] = l.blend.name
                p["camada.$i.fundo"] = "${l.background}"
                l.text?.let { t ->
                    mapOf(
                        "x" to t.x, "y" to t.y, "w" to t.w, "h" to t.h, "texto" to t.text, "fonte" to t.font, "tamanho" to t.size, "negrito" to t.bold, "italico" to t.italic,
                        "sublinhado" to t.underline, "tachado" to t.strike, "alinhamento" to t.align, "cor" to t.color, "fundo" to (t.back ?: ""),
                    ).forEach { (k, v) -> p["camada.$i.texto.$k"] = "$v" }
                }
                l.tune?.let { t ->
                    val a = t.adjust
                    mapOf(
                        "brilho" to a.brightness, "contraste" to a.contrast, "exposicao" to a.exposure, "saturacao" to a.saturation, "temperatura" to a.temperature,
                        "tonalidade" to a.tint, "matiz" to a.hue, "filtro" to (t.look?.name ?: ""), "intensidade" to t.strength, "recortado" to t.masked,
                    ).forEach { (k, v) -> p["camada.$i.ajuste.$k"] = "$v" }
                }
            }
            put("projeto.properties", ByteArrayOutputStream().also { p.store(it.writer(Charsets.UTF_8), "Dionisio") }.toByteArray())
            zip.setLevel(if (doc.depth == Depth.EIGHT) 1 else 4)
            state.layers.forEachIndexed { i, l ->
                for (t in 0 until l.tiles.count) l.tiles.tile(t)?.let { put("camada-$i/$t.${if (doc.depth == Depth.EIGHT) "png" else "f16"}", encode(it, doc.depth)) }
            }
        }
    }

    private fun textOf(p: Properties, at: String): TextBlock? {
        val text = p.getProperty("${at}texto") ?: return null
        fun v(k: String) = p.getProperty(at + k) ?: error("campo $at$k ausente")
        return TextBlock(
            v("x").toFloat(), v("y").toFloat(), v("w").toFloat(), v("h").toFloat(), text, v("fonte"), v("tamanho").toFloat(), v("negrito").toBoolean(), v("italico").toBoolean(),
            v("sublinhado").toBoolean(), v("tachado").toBoolean(), v("alinhamento").toInt(), v("cor").toInt(), v("fundo").toIntOrNull(),
        )
    }

    private fun tuneOf(p: Properties, at: String): Tune? {
        if (p.getProperty("${at}filtro") == null) return null
        fun v(k: String) = p.getProperty(at + k) ?: error("campo $at$k ausente")
        fun f(k: String) = v(k).toFloat()
        return Tune(
            Adjust(f("brilho"), f("contraste"), f("exposicao"), f("saturacao"), f("temperatura"), f("tonalidade"), f("matiz")),
            Look.entries.firstOrNull { it.name == v("filtro") }, f("intensidade"), v("recortado").toBoolean(),
        )
    }

    fun open(file: File): Document {
        try {
            ZipFile(file).use { zip ->
                fun bytes(name: String) = zip.getEntry(name)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }
                val p = Properties().apply { load(ByteArrayInputStream(bytes("projeto.properties")!!).reader(Charsets.UTF_8)) }
                fun v(k: String) = p.getProperty(k) ?: error("campo $k ausente")
                if (v("versao").toInt() > VERSION) throw CodecException("${file.name} foi criado por uma versão mais nova do Dionisio. Atualize o aplicativo.")
                val w = v("largura").toInt()
                val h = v("altura").toInt()
                require(w in 1..100_000 && h in 1..100_000 && v("bloco").toInt() == Tiles.SIZE)
                val depth = if (v("bits") == "16") Depth.SIXTEEN else Depth.EIGHT
                val layers = List(v("camadas").toInt()) { i ->
                    val empty = Tiles.empty(w, h, depth)
                    val changes = HashMap<Int, Image?>()
                    for (t in 0 until empty.count) {
                        val r = empty.tileRect(t)
                        if (depth == Depth.EIGHT) {
                            val png = bytes("camada-$i/$t.png") ?: continue
                            // Decodifica agora: a imagem preguiçosa do Skia seria relida a cada desenho.
                            changes[t] = depth.surface(r.width, r.height).use { s ->
                                Image.makeFromEncoded(png).use { s.canvas.drawImage(it, 0f, 0f) }
                                s.makeImageSnapshot()
                            }
                        } else {
                            val raw = bytes("camada-$i/$t.f16") ?: continue
                            val info = f16(r.width, r.height)
                            require(raw.size == info.minRowBytes * r.height)
                            changes[t] = Image.makeRaster(info, raw, info.minRowBytes)
                        }
                    }
                    Layer(
                        Layer.newId(), v("camada.$i.nome"), empty.with(changes), v("camada.$i.visivel").toBoolean(),
                        v("camada.$i.opacidade").toFloat().coerceIn(0f, 1f),
                        LayerBlend.entries.firstOrNull { it.name == v("camada.$i.mistura") } ?: LayerBlend.NORMAL,
                        v("camada.$i.fundo").toBoolean(), textOf(p, "camada.$i.texto."), tuneOf(p, "camada.$i.ajuste."),
                    )
                }
                require(layers.isNotEmpty())
                return Document(DocState(w, h, layers, v("ativa").toInt().coerceIn(layers.indices)), depth, file.name, v("dpi").toFloat())
                    .also { it.fileRef = FileRef(file, EXT) }
            }
        } catch (e: CodecException) {
            throw e
        } catch (e: Exception) {
            throw CodecException("O projeto ${file.name} está corrompido ou incompleto.", e)
        }
    }
}
