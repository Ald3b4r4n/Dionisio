package app.dionisio.codec

import app.dionisio.engine.Depth
import app.dionisio.engine.DocState
import app.dionisio.engine.Document
import app.dionisio.engine.Geometry
import app.dionisio.engine.Layer
import app.dionisio.engine.Resample
import app.dionisio.engine.Tiles
import app.dionisio.engine.irect
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.min
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/** Erro com mensagem pronta para mostrar ao usuário. */
class CodecException(message: String, cause: Throwable? = null) : IOException(message, cause)

enum class ImageFormat(
    val id: String,
    val label: String,
    val ext: String,
    val about: String,
    val quality: Boolean = false,
    val lossless: Boolean = false,
    val alpha: Boolean = true,
    val maxBits: Int = 8,
    val modern: Boolean = false,
    val otherExts: List<String> = emptyList(),
) {
    JXL("jxl", "JPEG XL", "jxl", "O novo JPG: menor, até 16 bits e com modo sem perda", quality = true, lossless = true, maxBits = 16, modern = true),
    AVIF("avif", "AVIF", "avif", "Arquivos muito pequenos, aceito nos navegadores", quality = true, maxBits = 12, modern = true),
    HEIC("heic", "HEIC", "heic", "O formato das fotos do iPhone (codec do Windows)", quality = true, alpha = false, modern = true, otherExts = listOf("heif", "hif")),
    WEBP("webp", "WebP", "webp", "Leve para a internet, com transparência", quality = true, lossless = true, modern = true),
    PNG("png", "PNG", "png", "Sem perda, com transparência, até 16 bits", maxBits = 16),
    JPEG("jpg", "JPEG", "jpg", "Abre em qualquer lugar", quality = true, alpha = false, otherExts = listOf("jpeg", "jpe", "jfif")),
    TIFF("tiff", "TIFF", "tiff", "Impressão e arquivo, até 16 bits", maxBits = 16, otherExts = listOf("tif")),
    PSD("psd", "Photoshop", "psd", "Imagem achatada para o Photoshop", maxBits = 16),
    BMP("bmp", "Bitmap", "bmp", "Sem compressão, como no Paint", alpha = false, otherExts = listOf("dib")),
    GIF("gif", "GIF", "gif", "Até 256 cores"),
    JP2("jp2", "JPEG 2000", "jp2", "Arquivo e cinema digital", quality = true, lossless = true, maxBits = 16, otherExts = listOf("j2k", "jpf", "jpx")),
    EXR("exr", "OpenEXR", "exr", "Ponto flutuante para efeitos e 3D", maxBits = 16),
    ICO("ico", "Ícone (ICO)", "ico", "De 16 a 256 px no mesmo arquivo"),
    TGA("tga", "Targa", "tga", "Texturas e jogos antigos"),
    QOI("qoi", "QOI", "qoi", "Sem perda e muito rápido");

    val exts: List<String> get() = listOf(ext) + otherExts

    companion object {
        fun byId(id: String?) = entries.firstOrNull { it.id == id }
        fun byFile(f: File) = entries.firstOrNull { f.extension.lowercase() in it.exts }
    }
}

data class SaveOptions(val quality: Int = 90, val lossless: Boolean = false, val sixteenBit: Boolean = false, val matte: Int = 0xFFFFFFFF.toInt())

object Codecs {
    /** Só leitura: RAW de câmera, outros editores e formatos antigos. */
    private val readOnly = listOf(
        "svg", "svgz", "dng", "cr2", "cr3", "nef", "arw", "raf", "orf", "rw2", "pef", "srw", "xcf", "ora", "hdr", "dds",
        "pcx", "cur", "ppm", "pgm", "pbm", "pnm", "apng", "psb", "wbmp", "ff", "jxr", "mpo",
    )
    val openable: Set<String> = (ImageFormat.entries.flatMap { it.exts } + readOnly).toSet()
    val filterPatterns: List<String> get() = openable.map { "*.$it" }

    internal val root: File by lazy {
        val dev = System.getProperty("dionisio.codecs")
        File(dev ?: System.getProperty("compose.application.resources.dir") ?: "codecs/windows")
    }
    private val magick get() = File(root, "imagemagick/magick.exe")
    private val cjxl get() = File(root, "libjxl/cjxl.exe")
    private val djxl get() = File(root, "libjxl/djxl.exe")
    val available: Boolean get() = magick.isFile

    class Info(val format: String, val width: Int, val height: Int, val bits: Int, val frames: Int, val profile: String)

    /** Pasta de trabalho com nomes neutros: o ImageMagick interpreta colchetes, % e : em nomes de arquivo. */
    private inline fun <T> inTemp(block: (File) -> T): T {
        val dir = Files.createTempDirectory("dionisio-").toFile()
        try {
            return block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    internal fun run(cmd: List<String>, dir: File, timeoutSeconds: Long = 600): String {
        val pb = ProcessBuilder(cmd).directory(dir)
        pb.environment()["MAGICK_CONFIGURE_PATH"] = magick.parentFile.absolutePath
        pb.environment()["MAGICK_TEMPORARY_PATH"] = dir.absolutePath
        val p = try {
            pb.start()
        } catch (e: IOException) {
            throw CodecException("Não foi possível iniciar o codec ${File(cmd[0]).name}. Reinstale o Dionisio.", e)
        }
        p.outputStream.close()
        var err = ""
        var out = ""
        val readers = listOf(
            thread(isDaemon = true) { err = p.errorStream.bufferedReader().readText() },
            thread(isDaemon = true) { out = p.inputStream.bufferedReader(Charsets.UTF_8).readText() },
        )
        // Cancelar a corrotina interrompe o waitFor: o processo não pode sobrar.
        try {
            if (!p.waitFor(timeoutSeconds, TimeUnit.SECONDS)) throw CodecException("O codec demorou demais e foi encerrado.")
            readers.forEach { it.join(5000) }
            if (p.exitValue() != 0) throw CodecException(err.lines().firstOrNull { it.isNotBlank() }?.trim() ?: "código ${p.exitValue()}")
            return out
        } finally {
            if (p.isAlive) p.destroyForcibly()
        }
    }

    private fun info(dir: File, name: String): Info {
        val line = run(listOf(magick.path, "identify", "-ping", "-format", "%m|%w|%h|%z|%n|%[icc:description]\\n", name), dir, 120).lines().first { it.isNotBlank() }
        val f = line.trim().split('|', limit = 6)
        return Info(f[0], f[1].toInt(), f[2].toInt(), f[3].toInt(), f[4].toInt(), f.getOrElse(5) { "" })
    }

    /** Nome dos perfis sRGB comuns; o "v4 preference" é perceptual e precisa de conversão. */
    private val SRGB = Regex("^(?!.*(preference|linear)).*(sRGB|IEC ?61966-?2[.-]1)", RegexOption.IGNORE_CASE)

    class Opened(val document: Document, val notice: String?)

    fun open(file: File): Opened {
        if (!file.isFile) throw CodecException("O arquivo não existe mais:\n${file.path}")
        if (file.length() == 0L) throw CodecException("O arquivo ${file.name} está vazio.")
        if (!available) return Opened(openWithSkia(file), null)
        return inTemp { dir ->
            val name = "entrada." + file.extension.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "bin" }
            file.copyTo(File(dir, name))
            val info = try {
                info(dir, name)
            } catch (e: Exception) {
                throw CodecException("Não foi possível abrir ${file.name}: o arquivo está corrompido ou o formato não é suportado.", e)
            }
            if (info.width.toLong() * info.height > 400_000_000L) throw CodecException("Imagem grande demais (${info.width} × ${info.height}).")
            // PSD: o quadro 0 é a composição pronta. Ícones: abre o maior tamanho.
            val ico = info.format == "ICO" || info.format == "CUR"
            val frame = if (ico) largestIcon(dir, name) else 0
            val depth = if (info.bits > 8) Depth.SIXTEEN else Depth.EIGHT
            // Perfil diferente de sRGB (Adobe RGB, Display P3, CMYK…) é convertido; sRGB passa intacto.
            val toSrgb = if (info.profile.isEmpty() || SRGB.containsMatchIn(info.profile)) emptyList() else {
                File(dir, "srgb.icc").outputStream().use { out -> Codecs::class.java.getResourceAsStream("/srgb.icc")!!.use { it.copyTo(out) } }
                listOf("-profile", "srgb.icc")
            }
            val density = if (file.extension.lowercase() in listOf("svg", "svgz")) listOf("-background", "none", "-density", "192") else emptyList()
            val meta = run(
                listOf(magick.path) + density + listOf(
                    "$name[$frame]", "-auto-orient",
                ) + toSrgb + listOf(
                    "-colorspace", "sRGB",
                    "-units", "PixelsPerInch", "-format", "%w|%h|%[opaque]|%x\\n", "-write", "info:-",
                    "-alpha", "on", "-depth", "${depth.bits}", "-endian", "LSB", "rgba:saida.raw",
                ),
                dir,
            ).lines().first { it.isNotBlank() }.trim().split('|')
            val w = meta[0].toInt()
            val h = meta[1].toInt()
            val opaque = meta[2].equals("true", true)
            val dpi = meta[3].takeWhile { it.isDigit() || it == '.' }.toFloatOrNull()?.takeIf { it in 30f..4800f } ?: 96f
            val tiles = readRaw(File(dir, "saida.raw"), w, h, depth)
            val layer = Layer(Layer.newId(), if (opaque) "Fundo" else "Camada 1", tiles, background = opaque)
            val doc = Document(DocState(w, h, listOf(layer), 0), depth, file.name, dpi)
            ImageFormat.byFile(file)?.let { doc.fileRef = app.dionisio.engine.FileRef(file, it.id) }
            val notice = when {
                ico || info.format == "PSD" || info.format == "PSB" || info.frames <= 1 -> null
                else -> "O arquivo tem ${info.frames} quadros ou páginas; foi aberto o primeiro."
            }
            Opened(doc, notice)
        }
    }

    private fun largestIcon(dir: File, name: String): Int =
        run(listOf(magick.path, "identify", "-format", "%w\\n", name), dir).lines().mapNotNull { it.trim().toIntOrNull() }
            .withIndex().maxByOrNull { it.value }?.index ?: 0

    private fun openWithSkia(file: File): Document = try {
        Image.makeFromEncoded(file.readBytes()).use { Document.fromImage(it, Depth.EIGHT, file.name, it.isOpaque) }
    } catch (e: Exception) {
        throw CodecException("Formato não suportado: ${file.name}", e)
    }

    private fun rawInfo(w: Int, h: Int, depth: Depth) = ImageInfo(
        w, h, if (depth == Depth.SIXTEEN) ColorType.RGBA_F16 else ColorType.RGBA_8888, ColorAlphaType.UNPREMUL, ColorSpace.sRGB,
    )

    /** Inteiro de 16 bits para meio-float: o Skia não desenha a partir de UNORM de 16 bits. */
    private val half: ShortArray by lazy {
        ShortArray(65536) { v ->
            if (v == 0) return@ShortArray 0
            val f = v / 65535f
            val e = maxOf(Math.getExponent(f), -14)
            val m = Math.round(Math.scalb(f, 10 - e))
            // Com expoente mínimo, m < 1024 é um subnormal e o expoente gravado é zero.
            (((e + 14) shl 10) + m).toShort()
        }
    }

    /** O caminho inverso, para gravar. Negativos viram 0 e o que passa de 1 satura. */
    private val whole: ShortArray by lazy {
        ShortArray(65536) { h ->
            val e = h shr 10 and 31
            val m = h and 1023
            val f = if (e == 0) Math.scalb(m.toFloat(), -24) else Math.scalb(1024f + m, e - 25)
            (if (h >= 0x8000) 0 else Math.round(min(f, 1f) * 65535f)).toShort()
        }
    }

    private fun remap(bytes: ByteArray, table: ShortArray) {
        val b = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        for (i in 0 until b.limit()) b.put(i, table[b.get(i).toInt() and 0xFFFF])
    }

    /** Lê em faixas de blocos: nunca mantém a imagem inteira descompactada no Java. */
    private fun readRaw(raw: File, w: Int, h: Int, depth: Depth): Tiles {
        val bpp = depth.bits / 2
        var tiles = Tiles.empty(w, h, depth)
        DataInputStream(raw.inputStream().buffered(1 shl 20)).use { input ->
            var y = 0
            while (y < h) {
                val rows = min(Tiles.SIZE, h - y)
                val bytes = ByteArray(w * rows * bpp)
                input.readFully(bytes)
                if (depth == Depth.SIXTEEN) remap(bytes, half)
                val top = y
                Image.makeRaster(rawInfo(w, rows, depth), bytes, w * bpp).use { strip ->
                    tiles = tiles.edit(irect(0, top, w, top + rows)) { it.drawImage(strip, 0f, top.toFloat()) }
                }
                y += rows
            }
        }
        return tiles
    }

    /** Grava as camadas visíveis achatadas. Devolve true se nenhum pixel for transparente. */
    private fun writeRaw(state: DocState, raw: File, depth: Depth, matte: Int?): Boolean {
        var opaque = true
        raw.outputStream().buffered(1 shl 20).use { out ->
            var y = 0
            while (y < state.height) {
                val rows = min(Tiles.SIZE, state.height - y)
                state.flatten(depth, matte, irect(0, y, state.width, y + rows)).use { strip ->
                    val info = rawInfo(state.width, rows, depth)
                    Bitmap().use { bmp ->
                        check(bmp.allocPixels(info)) { "Memória insuficiente" }
                        check(strip.readPixels(bmp)) { "Não foi possível ler os pixels" }
                        val bytes = bmp.readPixels(info, info.minRowBytes, 0, 0)!!
                        if (depth == Depth.SIXTEEN) remap(bytes, whole)
                        if (opaque) {
                            val step = depth.bits / 2
                            var i = step - 1
                            while (i < bytes.size) {
                                if (bytes[i] != (-1).toByte()) { opaque = false; break }
                                i += step
                            }
                        }
                        out.write(bytes)
                    }
                }
                y += rows
            }
        }
        return opaque
    }

    private fun args(f: ImageFormat, o: SaveOptions, bits: Int, opaque: Boolean, w: Int, h: Int): List<String> {
        val a = ArrayList<String>()
        if (!f.alpha || opaque) a += listOf("-alpha", "off")
        val q = o.quality.coerceIn(1, 100)
        a += listOf("-depth", "${if (bits > 8) f.maxBits else 8}")
        when (f) {
            ImageFormat.JPEG -> a += listOf("-quality", "$q", "-sampling-factor", if (q >= 88) "4:4:4" else "4:2:0", "-interlace", "JPEG")
            ImageFormat.JXL -> a += listOf("-quality", if (o.lossless) "100" else "${min(q, 99)}", "-define", "jxl:effort=7")
            ImageFormat.AVIF -> a += listOf("-quality", "$q", "-define", "heic:speed=6", "-define", "heic:chroma=${if (q >= 85) "444" else "420"}")
            ImageFormat.WEBP ->
                if (o.lossless) a += listOf("-define", "webp:lossless=true", "-quality", "100")
                else a += listOf("-quality", "$q", "-define", "webp:method=5", "-define", "webp:use-sharp-yuv=1")
            ImageFormat.JP2 -> a += listOf("-quality", if (o.lossless) "0" else "${25 + q / 4}")
            ImageFormat.PNG -> a += listOf("-define", "png:compression-level=7", "-define", if (bits > 8) "png:bit-depth=16" else "png:bit-depth=8")
            ImageFormat.TIFF -> a += listOf("-compress", "Zip")
            ImageFormat.PSD -> a += listOf("-compress", "RLE")
            ImageFormat.ICO -> {
                // Quadro quadrado e transparente antes de gerar os tamanhos.
                val side = maxOf(w, h)
                a += listOf("-background", "none", "-gravity", "center", "-extent", "${side}x$side", "-define", "icon:auto-resize=" + listOf(256, 128, 64, 48, 32, 24, 16).filter { it <= side }.ifEmpty { listOf(side) }.joinToString(","))
            }
            else -> {}
        }
        return a
    }

    private fun encodeInto(dir: File, state: DocState, docDepth: Depth, dpi: Float, f: ImageFormat, o: SaveOptions): File {
        val bits = if (o.sixteenBit && f.maxBits > 8 && docDepth == Depth.SIXTEEN) 16 else 8
        val depth = if (bits == 16) Depth.SIXTEEN else Depth.EIGHT
        val opaque = writeRaw(state, File(dir, "pixels.raw"), depth, if (f.alpha) null else o.matte)
        val source = listOf("-size", "${state.width}x${state.height}", "-depth", "$bits", "-endian", "LSB", "rgba:pixels.raw", "-density", "$dpi", "-units", "PixelsPerInch")
        val name = "saida.${f.ext}"
        if (f == ImageFormat.HEIC) {
            // O ImageMagick só lê HEIC; a gravação usa o codificador do Windows.
            run(listOf(magick.path) + source + listOf("-alpha", "off", "-depth", "8", "ponte.png"), dir)
            WinBridge.encodeHeic(File(dir, "ponte.png"), File(dir, name), o.quality)
            HeicColor.declare(File(dir, name))
        } else {
            run(listOf(magick.path) + source + args(f, o, bits, opaque, state.width, state.height) + listOf("${if (f == ImageFormat.BMP) "bmp3:" else ""}$name"), dir)
        }
        val out = File(dir, name)
        if (!out.isFile || out.length() == 0L) throw CodecException("O codec não gerou o arquivo ${f.label}.")
        return out
    }

    fun save(state: DocState, depth: Depth, dpi: Float, target: File, f: ImageFormat, o: SaveOptions) {
        if (!available) {
            if (f != ImageFormat.PNG) throw CodecException("Codecs não encontrados. Reinstale o Dionisio.")
            atomicWrite(target) { t -> state.flatten(depth).use { t.writeBytes(it.encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes) } }
            return
        }
        inTemp { dir ->
            val out = encodeInto(dir, state, depth, dpi, f, o)
            atomicWrite(target) { out.copyTo(it, overwrite = true) }
        }
    }

    /** Tamanho do arquivo com estas opções, para a prévia de exportação. */
    fun measure(state: DocState, depth: Depth, dpi: Float, f: ImageFormat, o: SaveOptions): Long = inTemp { encodeInto(it, state, depth, dpi, f, o).length() }

    /** Arquivo pronto que respeita um limite de tamanho, com a qualidade e as medidas a que chegou. */
    class Fit(val bytes: ByteArray, val quality: Int, val width: Int, val height: Int)

    /**
     * Melhor qualidade que cabe em [max] bytes. Quando nem a qualidade mínima aceitável cabe,
     * reduz as medidas da imagem. Null se nem assim.
     */
    fun fit(state: DocState, depth: Depth, dpi: Float, f: ImageFormat, o: SaveOptions, max: Long): Fit? {
        require(f.quality)
        // Achata uma vez só: cada tentativa muda apenas a compressão.
        val whole = state.flatten(depth).use { DocState(state.width, state.height, listOf(Layer(0, "", Tiles.of(it, depth))), 0) }
        fun attempt(s: DocState, q: Int) = inTemp { encodeInto(it, s, depth, dpi, f, o.copy(quality = q, lossless = false)).readBytes() }
        var s = whole
        var low = attempt(s, FIT_MIN)
        var k = 1f
        while (low.size > max) {
            // O tamanho cai quase na proporção da área; a folga evita uma volta a mais.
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
            // A maioria dos casos cabe já no máximo: testa esse primeiro.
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

    /** Só substitui o arquivo do usuário quando o novo estiver completo. */
    fun atomicWrite(target: File, write: (File) -> Unit) {
        target.absoluteFile.parentFile?.mkdirs()
        val tmp = File(target.absoluteFile.parentFile, ".${target.name}.dionisio-tmp")
        try {
            write(tmp)
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: java.nio.file.AccessDeniedException) {
            throw CodecException("Sem permissão para gravar em ${target.path}, ou o arquivo está aberto em outro programa.", e)
        } catch (e: java.io.FileNotFoundException) {
            throw CodecException("Não foi possível gravar em ${target.parent}. Escolha outra pasta.", e)
        } finally {
            tmp.delete()
        }
    }

    // ---- JPEG ⇄ JPEG XL sem recomprimir

    /** Reempacota o JPG como JXL: ~20% menor e reversível bit a bit. */
    fun jpegToJxl(src: File, target: File) = inTemp { dir ->
        src.copyTo(File(dir, "a.jpg"))
        run(listOf(cjxl.path, "a.jpg", "b.jxl", "--lossless_jpeg=1", "--quiet"), dir)
        atomicWrite(target) { File(dir, "b.jxl").copyTo(it, overwrite = true) }
    }

    /** Recupera o JPG original quando o JXL foi criado a partir dele. */
    fun jxlToJpeg(src: File, target: File) = inTemp { dir ->
        src.copyTo(File(dir, "a.jxl"))
        run(listOf(djxl.path, "a.jxl", "b.jpg", "--quiet"), dir)
        atomicWrite(target) { File(dir, "b.jpg").copyTo(it, overwrite = true) }
    }

    /** Converte um arquivo, recompactando sem perda quando possível. Devolve o arquivo gerado. */
    fun convert(src: File, outDir: File, f: ImageFormat, o: SaveOptions, repackJpeg: Boolean): File {
        var target = File(outDir, "${src.nameWithoutExtension}.${f.ext}")
        var n = 2
        while (target.exists()) target = File(outDir, "${src.nameWithoutExtension} (${n++}).${f.ext}")
        if (repackJpeg && f == ImageFormat.JXL && ImageFormat.byFile(src) == ImageFormat.JPEG) {
            jpegToJxl(src, target)
            return target
        }
        if (repackJpeg && f == ImageFormat.JPEG && src.extension.equals("jxl", true)) {
            jxlToJpeg(src, target)
            return target
        }
        val doc = open(src).document
        save(doc.state, doc.depth, doc.dpi, target, f, o.copy(sixteenBit = doc.depth == Depth.SIXTEEN))
        return target
    }
}
