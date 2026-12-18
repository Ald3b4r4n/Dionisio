package app.dionisio.codec

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.ColorSpace as AColorSpace
import android.graphics.ImageDecoder
import android.os.Build
import app.dionisio.android.AppContext
import app.dionisio.engine.Depth
import app.dionisio.engine.DocState
import app.dionisio.engine.Document
import app.dionisio.engine.FileRef
import app.dionisio.engine.Geometry
import app.dionisio.engine.Layer
import app.dionisio.engine.Resample
import app.dionisio.engine.Tiles
import app.dionisio.engine.irect
import com.awxkee.jxlcoder.JxlChannelsConfiguration
import com.awxkee.jxlcoder.JxlCoder
import com.awxkee.jxlcoder.JxlCompressionOption
import com.awxkee.jxlcoder.JxlEffort
import com.radzivon.bartoshyk.avif.coder.AvifEncodingOptions
import com.radzivon.bartoshyk.avif.coder.Coder
import com.radzivon.bartoshyk.avif.coder.HeifQualityArg
import com.radzivon.bartoshyk.avif.coder.HevcEncodingOptions
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.min
import org.jetbrains.skia.Bitmap as SkBitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/**
 * Formatos de imagem no Android, sem programas externos: o decodificador do sistema, o Skia,
 * libjxl e libavif/libheif empacotados, e leitores e gravadores próprios para os formatos simples.
 */
object Codecs {
    /** JPEG 2000 e OpenEXR ficam só no Windows: não há codificador leve para celular. */
    val writable: Set<ImageFormat> = ImageFormat.entries.toSet() - ImageFormat.JP2 - ImageFormat.EXR
    val openable: Set<String> = (writable.flatMap { it.exts } + listOf("dng", "wbmp", "cur", "jfif")).toSet()
    val filterPatterns: List<String> get() = openable.map { "*.$it" }

    val root: File get() = File(AppContext.app.filesDir, "codecs")

    class Opened(val document: Document, val notice: String?)

    /** Maior imagem aberta sem reduzir: acima disso a memória do celular acaba. */
    private const val MAX_PIXELS = 50_000_000L

    fun open(file: File): Opened {
        if (!file.isFile) throw CodecException("O arquivo não existe mais:\n${file.name}")
        if (file.length() == 0L) throw CodecException("O arquivo ${file.name} está vazio.")
        var notice: String? = null
        val doc = try {
            val bytes = file.readBytes()
            val ext = file.extension.lowercase()
            when {
                JxlCoder.isJXL(bytes) -> fromBitmap(JxlCoder.decode(bytes, com.awxkee.jxlcoder.PreferredColorConfig.DEFAULT), file.name)
                Raster.isTiff(bytes) && ext != "dng" -> Raster.readTiff(bytes).toDocument(file.name)
                Raster.isPsd(bytes) -> Raster.readPsd(bytes).toDocument(file.name)
                Raster.isQoi(bytes) -> Raster.readQoi(bytes).toDocument(file.name)
                ext == "tga" -> Raster.readTga(bytes).toDocument(file.name)
                isPng16(bytes) -> Image.makeFromEncoded(bytes).use { Document.fromImage(it, Depth.SIXTEEN, file.name, false) }
                isHeif(bytes) -> fromBitmap(Coder().decode(bytes, com.radzivon.bartoshyk.avif.coder.PreferredColorConfig.RGBA_8888), file.name)
                else -> system(bytes, file.name) { notice = it }
            }
        } catch (e: CodecException) {
            throw e
        } catch (e: OutOfMemoryError) {
            throw CodecException("A imagem ${file.name} é grande demais para a memória deste aparelho.", e)
        } catch (e: Exception) {
            throw CodecException("Não foi possível abrir ${file.name}: o arquivo está corrompido ou o formato não é suportado.", e)
        }
        ImageFormat.byFile(file)?.let { doc.fileRef = FileRef(file, it.id) }
        return Opened(doc, notice)
    }

    private fun isPng16(b: ByteArray) = b.size > 25 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[24].toInt() == 16

    private fun isHeif(b: ByteArray): Boolean {
        if (b.size < 12 || String(b, 4, 4, Charsets.ISO_8859_1) != "ftyp") return false
        return String(b, 8, 4, Charsets.ISO_8859_1) in setOf("avif", "avis", "heic", "heix", "hevc", "hevx", "mif1", "msf1", "heim", "heis")
    }

    /** JPEG, PNG, WebP, GIF, BMP, HEIF e DNG pelo Android, que já gira a foto conforme o EXIF. */
    private fun system(bytes: ByteArray, name: String, notice: (String) -> Unit): Document {
        val bmp = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.setTargetColorSpace(AColorSpace.get(AColorSpace.Named.SRGB))
                val w = info.size.width.toLong()
                val h = info.size.height.toLong()
                if (w * h > MAX_PIXELS) {
                    val k = kotlin.math.sqrt(MAX_PIXELS.toDouble() / (w * h))
                    d.setTargetSize((w * k).toInt(), (h * k).toInt())
                    notice("A foto tinha ${w} × ${h} px e foi aberta reduzida para caber na memória do aparelho.")
                }
            }
        } catch (e: Exception) {
            // ICO, CUR e WBMP: o Skia entende.
            return Image.makeFromEncoded(bytes).use { Document.fromImage(it, Depth.EIGHT, name, it.isOpaque) }
        }
        return fromBitmap(bmp, name)
    }

    /** Bitmap do Android para documento, em faixas: nunca duas cópias inteiras na memória Java. */
    fun fromBitmap(src: Bitmap, title: String, dpi: Float = 96f): Document {
        val bmp = if (src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) else src
        val w = bmp.width
        val h = bmp.height
        val f16 = bmp.config == Bitmap.Config.RGBA_F16
        val depth = if (f16) Depth.SIXTEEN else Depth.EIGHT
        val opaque = !bmp.hasAlpha()
        var tiles = Tiles.empty(w, h, depth)
        var y = 0
        while (y < h) {
            val rows = min(Tiles.SIZE, h - y)
            val strip = if (f16) {
                val part = Bitmap.createBitmap(bmp, 0, y, w, rows)
                val buf = ByteBuffer.allocate(part.byteCount)
                part.copyPixelsToBuffer(buf)
                if (part !== bmp) part.recycle()
                Image.makeRaster(ImageInfo(w, rows, ColorType.RGBA_F16, ColorAlphaType.PREMUL, ColorSpace.sRGB), buf.array(), w * 8)
            } else {
                val px = IntArray(w * rows)
                bmp.getPixels(px, 0, w, 0, y, w, rows)
                app.dionisio.engine.imageFromArgb(w, rows, px)
            }
            val top = y
            strip.use { s -> tiles = tiles.edit(irect(0, top, w, top + rows)) { it.drawImage(s, 0f, top.toFloat()) } }
            y += rows
        }
        if (bmp !== src) bmp.recycle()
        src.recycle()
        val layer = Layer(Layer.newId(), if (opaque) "Fundo" else "Camada 1", tiles, background = opaque)
        return Document(DocState(w, h, listOf(layer), 0), depth, title, dpi)
    }

    /** Imagem do Skia para Bitmap do Android (8 bits, ou meio-float para 16 bits). */
    fun toBitmap(img: Image, f16: Boolean = false): Bitmap {
        val ct = if (f16) ColorType.RGBA_F16 else ColorType.RGBA_8888
        val info = ImageInfo(img.width, img.height, ct, ColorAlphaType.PREMUL, ColorSpace.sRGB)
        val out = Bitmap.createBitmap(img.width, img.height, if (f16) Bitmap.Config.RGBA_F16 else Bitmap.Config.ARGB_8888, true, AColorSpace.get(AColorSpace.Named.SRGB))
        SkBitmap().use { b ->
            check(b.allocPixels(info)) { "Memória insuficiente" }
            check(img.readPixels(b)) { "Não foi possível ler os pixels" }
            val px = b.peekPixels() ?: error("Sem pixels")
            out.copyPixelsFromBuffer(org.jetbrains.skia.impl.BufferUtil.getByteBufferFromPointer(px.addr, (info.minRowBytes * img.height).toInt()))
        }
        return out
    }

    // ---- Gravar

    fun save(state: DocState, depth: Depth, dpi: Float, target: File, f: ImageFormat, o: SaveOptions) {
        val bytes = encode(state, depth, dpi, f, o)
        atomicWrite(target) { it.writeBytes(bytes) }
    }

    fun measure(state: DocState, depth: Depth, dpi: Float, f: ImageFormat, o: SaveOptions): Long = encode(state, depth, dpi, f, o).size.toLong()

    fun encode(state: DocState, docDepth: Depth, dpi: Float, f: ImageFormat, o: SaveOptions): ByteArray {
        if (f !in writable) throw CodecException("${f.label} só pode ser gravado na versão para Windows.")
        val sixteen = o.sixteenBit && f.maxBits > 8 && docDepth == Depth.SIXTEEN
        val depth = if (sixteen) Depth.SIXTEEN else Depth.EIGHT
        val matte = if (f.alpha) null else o.matte
        val q = o.quality.coerceIn(1, 100)
        return try {
            when (f) {
                ImageFormat.PNG -> state.flatten(depth).use { it.encodeToData(EncodedImageFormat.PNG)!!.bytes }
                ImageFormat.JPEG -> state.flatten(Depth.EIGHT, matte).use { it.encodeToData(EncodedImageFormat.JPEG, q)!!.bytes }
                ImageFormat.WEBP -> androidCompress(state, o)
                ImageFormat.JXL -> state.flatten(depth).use { img ->
                    val bmp = toBitmap(img, sixteen)
                    try {
                        JxlCoder.encode(
                            bmp, if (img.isOpaque || opaqueBitmap(bmp)) JxlChannelsConfiguration.RGB else JxlChannelsConfiguration.RGBA,
                            if (o.lossless) JxlCompressionOption.LOSSLESS else JxlCompressionOption.LOSSY, JxlEffort.SQUIRREL, if (o.lossless) 100 else min(q, 99),
                        )
                    } finally {
                        bmp.recycle()
                    }
                }
                ImageFormat.AVIF -> state.flatten(Depth.EIGHT).use { img ->
                    val bmp = toBitmap(img)
                    try {
                        Coder().encodeAvif(bmp, options = AvifEncodingOptions(q))
                    } finally {
                        bmp.recycle()
                    }
                }
                ImageFormat.HEIC -> state.flatten(Depth.EIGHT, matte).use { img ->
                    val bmp = toBitmap(img)
                    try {
                        Coder().encodeHeic(bmp, options = HevcEncodingOptions(quality = HeifQualityArg.Quality(q)))
                    } finally {
                        bmp.recycle()
                    }
                }
                ImageFormat.ICO -> state.flatten(Depth.EIGHT).use { Raster.writeIco(it) }
                else -> {
                    val p = Raster.pixels(state, depth, matte, dpi)
                    when (f) {
                        ImageFormat.TIFF -> Raster.writeTiff(p)
                        ImageFormat.PSD -> Raster.writePsd(p)
                        ImageFormat.BMP -> Raster.writeBmp(p)
                        ImageFormat.GIF -> Raster.writeGif(p)
                        ImageFormat.TGA -> Raster.writeTga(p)
                        ImageFormat.QOI -> Raster.writeQoi(p)
                        else -> throw CodecException("${f.label} não pode ser gravado neste aparelho.")
                    }
                }
            }
        } catch (e: CodecException) {
            throw e
        } catch (e: OutOfMemoryError) {
            throw CodecException("Falta memória para gravar em ${f.label}. Feche outras imagens ou reduza esta.", e)
        } catch (e: Throwable) {
            // O codificador de AVIF e HEIC só vem para processadores ARM, como os dos celulares.
            val why = if (f == ImageFormat.AVIF || f == ImageFormat.HEIC) " Este aparelho não tem o codificador de ${f.label}. Escolha JPEG XL ou WebP." else ""
            throw CodecException("Não foi possível gravar em ${f.label}.$why", e)
        }
    }

    private fun opaqueBitmap(b: Bitmap) = !b.hasAlpha()

    private fun androidCompress(state: DocState, o: SaveOptions): ByteArray = state.flatten(Depth.EIGHT).use { img ->
        val bmp = toBitmap(img)
        try {
            val out = java.io.ByteArrayOutputStream()
            @Suppress("DEPRECATION")
            val format = when {
                Build.VERSION.SDK_INT >= 30 -> if (o.lossless) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
                else -> Bitmap.CompressFormat.WEBP
            }
            // No Android 10, qualidade 100 é o modo sem perda.
            bmp.compress(format, if (o.lossless) 100 else o.quality.coerceIn(1, 99), out)
            out.toByteArray()
        } finally {
            bmp.recycle()
        }
    }

    class Fit(val bytes: ByteArray, val quality: Int, val width: Int, val height: Int)

    /** Melhor qualidade que cabe em [max] bytes; reduz as medidas quando nem a mínima cabe. */
    fun fit(state: DocState, depth: Depth, dpi: Float, f: ImageFormat, o: SaveOptions, max: Long): Fit? {
        require(f.quality)
        val whole = state.flatten(depth).use { DocState(state.width, state.height, listOf(Layer(0, "", Tiles.of(it, depth))), 0) }
        fun attempt(s: DocState, q: Int) = encode(s, depth, dpi, f, o.copy(quality = q, lossless = false))
        var s = whole
        var low = attempt(s, FIT_MIN)
        var k = 1f
        while (low.size > max) {
            k *= (kotlin.math.sqrt(max.toFloat() / low.size) * 0.96f).coerceIn(0.2f, 0.92f)
            val w = (whole.width * k).toInt()
            val h = (whole.height * k).toInt()
            if (w < 16 || h < 16) return null
            s = Geometry.resize(whole, w, h, Resample.BEST)
            low = attempt(s, FIT_MIN)
        }
        var best = low
        var lo = FIT_MIN
        var hi = FIT_MAX + 1
        while (hi - lo > 1) {
            val q = if (hi > FIT_MAX && lo == FIT_MIN) FIT_MAX else (lo + hi) / 2
            val b = attempt(s, q)
            if (b.size <= max) {
                lo = q
                best = b
                if (b.size > max * 0.97) break
            } else {
                hi = q
            }
        }
        return Fit(best, lo, s.width, s.height)
    }

    private const val FIT_MIN = 40
    private const val FIT_MAX = 95

    /** Grava ao lado e troca só no fim; depois entrega ao arquivo escolhido no Android, se houver. */
    fun atomicWrite(target: File, write: (File) -> Unit) {
        target.absoluteFile.parentFile?.mkdirs()
        val tmp = File(target.absoluteFile.parentFile, ".${target.name}.dionisio-tmp")
        try {
            write(tmp)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: java.io.IOException) {
            if (e is CodecException) throw e
            throw CodecException("Não foi possível gravar ${target.name}.", e)
        } finally {
            tmp.delete()
        }
        Vault.push(target)
    }

    /** Converte um arquivo; JPEG ⇄ JPEG XL sem recomprimir quando pedido. Devolve o arquivo gerado. */
    fun convert(src: File, outDir: File, f: ImageFormat, o: SaveOptions, repackJpeg: Boolean): File {
        var target = File(outDir, "${src.nameWithoutExtension}.${f.ext}")
        var n = 2
        while (target.exists() || Vault.existsInTree(target)) target = File(outDir, "${src.nameWithoutExtension} (${n++}).${f.ext}")
        if (repackJpeg && f == ImageFormat.JXL && ImageFormat.byFile(src) == ImageFormat.JPEG) {
            val jxl = try { JxlCoder.Convenience.construct(src.readBytes()) } catch (e: Exception) { throw CodecException("Não foi possível reempacotar ${src.name}.", e) }
            atomicWrite(target) { it.writeBytes(jxl) }
            return target
        }
        if (repackJpeg && f == ImageFormat.JPEG && src.extension.equals("jxl", true)) {
            val jpg = try { JxlCoder.Convenience.reconstructJPEG(src.readBytes()) } catch (e: Exception) { throw CodecException("${src.name} não foi criado a partir de um JPG.", e) }
            atomicWrite(target) { it.writeBytes(jpg) }
            return target
        }
        val doc = open(src).document
        save(doc.state, doc.depth, doc.dpi, target, f, o.copy(sixteenBit = doc.depth == Depth.SIXTEEN))
        return target
    }

    // ---- Modelo do recorte

    /** O modelo vem sem compressão no APK e é lido direto de lá: não ocupa espaço duas vezes. */
    val cutoutAvailable: Boolean get() = runCatching { AppContext.app.assets.openFd(MODEL).use { it.length > 0 } }.getOrDefault(false)

    /** No Android o motor de IA vem dentro do app: não há nada a preparar. */
    fun cutoutPrepare() {}

    fun cutoutSession(env: OrtEnvironment, o: OrtSession.SessionOptions): OrtSession {
        AppContext.app.assets.openFd(MODEL).use { fd ->
            FileInputStream(fd.fileDescriptor).channel.use { ch ->
                val map = ch.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length).order(ByteOrder.nativeOrder())
                return env.createSession(map, o)
            }
        }
    }

    private const val MODEL = "recorte.onnx"
}
