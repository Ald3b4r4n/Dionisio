package app.dionisio.codec

import app.dionisio.engine.Depth
import app.dionisio.engine.DocState
import app.dionisio.engine.Document
import app.dionisio.engine.Layer
import app.dionisio.engine.Tiles
import app.dionisio.engine.irect
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

/** Pixels RGBA sem pré-multiplicar: 8 bits (4 bytes por pixel) ou 16 bits little-endian (8 bytes). */
class Pixels(val w: Int, val h: Int, val sixteen: Boolean, val data: ByteArray, val dpi: Float = 96f) {
    val bpp get() = if (sixteen) 8 else 4

    /** Canal [c] do pixel [i], em 16 bits. */
    fun get16(i: Int, c: Int): Int = if (sixteen) {
        val o = i * 8 + c * 2
        (data[o].toInt() and 255) or (data[o + 1].toInt() and 255 shl 8)
    } else (data[i * 4 + c].toInt() and 255) * 257

    fun get8(i: Int, c: Int): Int = if (sixteen) data[i * 8 + c * 2 + 1].toInt() and 255 else data[i * 4 + c].toInt() and 255

    val opaque: Boolean by lazy { (0 until w * h).all { get8(it, 3) == 255 } }

    fun toDocument(title: String): Document {
        val depth = if (sixteen) Depth.SIXTEEN else Depth.EIGHT
        var tiles = Tiles.empty(w, h, depth)
        var y = 0
        while (y < h) {
            val rows = min(Tiles.SIZE, h - y)
            val bytes = data.copyOfRange(y * w * bpp, (y + rows) * w * bpp)
            if (sixteen) Raster.remap(bytes, Raster.half)
            val top = y
            Image.makeRaster(Raster.rawInfo(w, rows, sixteen), bytes, w * bpp).use { strip ->
                tiles = tiles.edit(irect(0, top, w, top + rows)) { it.drawImage(strip, 0f, top.toFloat()) }
            }
            y += rows
        }
        val o = opaque
        val layer = Layer(Layer.newId(), if (o) "Fundo" else "Camada 1", tiles, background = o)
        return Document(DocState(w, h, listOf(layer), 0), depth, title, dpi)
    }
}

/** Leitores e gravadores dos formatos que o Android não traz. */
object Raster {
    fun rawInfo(w: Int, h: Int, sixteen: Boolean) = ImageInfo(w, h, if (sixteen) ColorType.RGBA_F16 else ColorType.RGBA_8888, ColorAlphaType.UNPREMUL, ColorSpace.sRGB)

    /** Inteiro de 16 bits para meio-float: o Skia não desenha a partir de UNORM de 16 bits. */
    val half: ShortArray by lazy {
        ShortArray(65536) { v ->
            if (v == 0) return@ShortArray 0
            val f = v / 65535f
            val e = maxOf(Math.getExponent(f), -14)
            val m = Math.round(Math.scalb(f, 10 - e))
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

    fun remap(bytes: ByteArray, table: ShortArray) {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        for (i in 0 until b.limit()) b.put(i, table[b.get(i).toInt() and 0xFFFF])
    }

    /** As camadas visíveis achatadas, em pixels soltos. */
    fun pixels(state: DocState, depth: Depth, matte: Int?, dpi: Float): Pixels {
        val sixteen = depth == Depth.SIXTEEN
        val bpp = if (sixteen) 8 else 4
        val w = state.width
        val out = ByteArray(w * state.height * bpp)
        var y = 0
        while (y < state.height) {
            val rows = min(Tiles.SIZE, state.height - y)
            state.flatten(depth, matte, irect(0, y, w, y + rows)).use { strip ->
                val info = rawInfo(w, rows, sixteen)
                Bitmap().use { bmp ->
                    check(bmp.allocPixels(info)) { "Memória insuficiente" }
                    check(strip.readPixels(bmp)) { "Não foi possível ler os pixels" }
                    val bytes = bmp.readPixels(info, info.minRowBytes, 0, 0)!!
                    if (sixteen) remap(bytes, whole)
                    System.arraycopy(bytes, 0, out, y * w * bpp, bytes.size)
                }
            }
            y += rows
        }
        return Pixels(w, state.height, sixteen, out, dpi)
    }

    private fun u16le(b: ByteArray, o: Int) = (b[o].toInt() and 255) or (b[o + 1].toInt() and 255 shl 8)
    private fun u16be(b: ByteArray, o: Int) = (b[o].toInt() and 255 shl 8) or (b[o + 1].toInt() and 255)
    private fun u32le(b: ByteArray, o: Int) = u16le(b, o) or (u16le(b, o + 2) shl 16)
    private fun u32be(b: ByteArray, o: Int) = (u16be(b, o) shl 16) or u16be(b, o + 2)

    /** Monta RGBA a partir de amostras: [sample] devolve o canal c (0..n-1) do pixel i, em 16 bits. */
    private fun assemble(w: Int, h: Int, sixteen: Boolean, channels: Int, dpi: Float, sample: (Int, Int) -> Int): Pixels {
        val bpp = if (sixteen) 8 else 4
        val out = ByteArray(w * h * bpp)
        for (i in 0 until w * h) {
            val gray = channels <= 2
            val r = sample(i, 0)
            val g = if (gray) r else sample(i, 1)
            val b = if (gray) r else sample(i, 2)
            val a = when (channels) { 2 -> sample(i, 1); 4 -> sample(i, 3); else -> 65535 }
            val v = intArrayOf(r, g, b, a)
            for (c in 0 until 4) {
                if (sixteen) {
                    out[i * 8 + c * 2] = v[c].toByte()
                    out[i * 8 + c * 2 + 1] = (v[c] shr 8).toByte()
                } else out[i * 4 + c] = (v[c] shr 8).toByte()
            }
        }
        return Pixels(w, h, sixteen, out, dpi)
    }

    // ---- TIFF

    fun isTiff(b: ByteArray) = b.size > 8 && ((b[0] == 'I'.code.toByte() && b[1] == 'I'.code.toByte() && b[2].toInt() == 42) || (b[0] == 'M'.code.toByte() && b[1] == 'M'.code.toByte() && b[3].toInt() == 42))

    fun readTiff(b: ByteArray): Pixels {
        val le = b[0] == 'I'.code.toByte()
        fun u16(o: Int) = if (le) u16le(b, o) else u16be(b, o)
        fun u32(o: Int) = if (le) u32le(b, o) else u32be(b, o)
        val ifd = u32(4)
        val n = u16(ifd)
        val tags = HashMap<Int, IntArray>()
        for (k in 0 until n) {
            val e = ifd + 2 + k * 12
            val tag = u16(e)
            val type = u16(e + 2)
            val count = u32(e + 4)
            val size = when (type) { 3 -> 2; 4 -> 4; 5 -> 8; else -> 1 }
            val at = if (size * count <= 4) e + 8 else u32(e + 8)
            tags[tag] = IntArray(count.coerceAtMost(1 shl 20)) { i ->
                when (type) {
                    3 -> u16(at + i * 2)
                    4 -> u32(at + i * 4)
                    5 -> { val d = u32(at + i * 8 + 4); if (d == 0) 0 else u32(at + i * 8) / d }
                    else -> b[at + i].toInt() and 255
                }
            }
        }
        fun tag(t: Int, d: Int = 0) = tags[t]?.firstOrNull() ?: d
        val w = tag(256)
        val h = tag(257)
        val bits = tag(258, 1)
        val spp = tag(277, 1)
        val comp = tag(259, 1)
        val photo = tag(262, 2)
        val predictor = tag(317, 1)
        if (tags.containsKey(322)) throw CodecException("TIFF dividido em blocos ainda não é aberto no Android.")
        if (tag(284, 1) != 1) throw CodecException("Este TIFF guarda as cores em planos separados, o que não é aberto no Android.")
        if (bits != 8 && bits != 16) throw CodecException("TIFF com $bits bits por canal não é aberto no Android.")
        if (photo != 1 && photo != 2 && photo != 0) throw CodecException("Este TIFF usa um modelo de cor (${if (photo == 5) "CMYK" else "código $photo"}) que não é aberto no Android.")
        val offsets = tags[273] ?: throw CodecException("TIFF sem dados de imagem.")
        val counts = tags[279] ?: IntArray(offsets.size) { b.size - offsets[it] }
        val rowsPer = tag(278, h)
        val bytesPerSample = bits / 8
        val rowBytes = w * spp * bytesPerSample
        val raw = ByteArray(rowBytes * h)
        var pos = 0
        for (s in offsets.indices) {
            val src = b.copyOfRange(offsets[s], min(b.size, offsets[s] + counts[s]))
            val expected = min(rowsPer, h - s * rowsPer) * rowBytes
            val data = when (comp) {
                1 -> src
                5 -> lzw(src, expected)
                8, 32946 -> Inflater().run { setInput(src); val o = ByteArray(expected); var k = 0; while (k < expected && !finished()) { val r = inflate(o, k, expected - k); if (r == 0 && (needsInput() || needsDictionary())) break; k += r }; end(); o }
                32773 -> unpackBits(src, expected)
                else -> throw CodecException("Este TIFF usa uma compressão (código $comp) que não é aberta no Android.")
            }
            System.arraycopy(data, 0, raw, pos, min(expected, min(data.size, raw.size - pos)))
            pos += expected
        }
        if (predictor == 2) for (y in 0 until h) {
            val o = y * rowBytes
            if (bits == 8) for (i in spp until w * spp) raw[o + i] = (raw[o + i] + raw[o + i - spp]).toByte()
            else for (i in spp until w * spp) {
                val a = o + i * 2
                val p = o + (i - spp) * 2
                val v = (if (le) u16le(raw, a) + u16le(raw, p) else u16be(raw, a) + u16be(raw, p)) and 0xFFFF
                if (le) { raw[a] = v.toByte(); raw[a + 1] = (v shr 8).toByte() } else { raw[a] = (v shr 8).toByte(); raw[a + 1] = v.toByte() }
            }
        }
        val alpha = spp == 4 || spp == 2
        val channels = if (photo == 2) (if (alpha) 4 else 3) else (if (alpha) 2 else 1)
        val inverted = photo == 0
        val dpi = tag(282, 96).toFloat().let { if (tag(296, 2) == 3) it * 2.54f else it }.takeIf { it in 30f..4800f } ?: 96f
        return assemble(w, h, bits == 16, channels, dpi) { i, c ->
            val o = (i * spp + c) * bytesPerSample
            var v = if (bits == 8) (raw[o].toInt() and 255) * 257 else if (le) u16le(raw, o) else u16be(raw, o)
            if (inverted && c == 0) v = 65535 - v
            v
        }
    }

    /** LZW do TIFF: códigos MSB primeiro, com a troca de tamanho um código antes. */
    private fun lzw(src: ByteArray, expected: Int): ByteArray {
        val out = ByteArrayOutputStream(expected)
        val table = arrayOfNulls<ByteArray>(4096)
        for (i in 0 until 256) table[i] = byteArrayOf(i.toByte())
        var next = 258
        var size = 9
        var bitPos = 0L
        var prev: ByteArray? = null
        val total = src.size * 8L
        while (bitPos + size <= total) {
            var code = 0
            for (k in 0 until size) {
                val p = bitPos + k
                code = (code shl 1) or ((src[(p ushr 3).toInt()].toInt() shr (7 - (p and 7).toInt())) and 1)
            }
            bitPos += size
            if (code == 257) break
            if (code == 256) {
                next = 258
                size = 9
                prev = null
                continue
            }
            val entry = if (code < next && table[code] != null) table[code]!! else prev!! + prev[0]
            out.write(entry)
            if (prev != null && next < 4096) table[next++] = prev + entry[0]
            prev = entry
            size = when {
                next + 1 >= 2048 -> 12
                next + 1 >= 1024 -> 11
                next + 1 >= 512 -> 10
                else -> 9
            }
        }
        return out.toByteArray()
    }

    private fun unpackBits(src: ByteArray, expected: Int): ByteArray {
        val out = ByteArrayOutputStream(expected)
        var i = 0
        while (i < src.size && out.size() < expected) {
            val n = src[i++].toInt()
            when {
                n >= 0 -> { out.write(src, i, min(n + 1, src.size - i)); i += n + 1 }
                n != -128 -> { val v = src[i++].toInt(); repeat(1 - n) { out.write(v) } }
            }
        }
        return out.toByteArray()
    }

    private fun packBits(row: ByteArray, from: Int, len: Int, out: ByteArrayOutputStream) {
        var i = 0
        while (i < len) {
            var run = 1
            while (i + run < len && run < 128 && row[from + i + run] == row[from + i]) run++
            if (run >= 3) {
                out.write(1 - run)
                out.write(row[from + i].toInt())
                i += run
            } else {
                var lit = 0
                while (i + lit < len && lit < 128 && !(i + lit + 2 < len && row[from + i + lit] == row[from + i + lit + 1] && row[from + i + lit] == row[from + i + lit + 2])) lit++
                out.write(lit - 1)
                out.write(row, from + i, lit)
                i += lit
            }
        }
    }

    fun writeTiff(p: Pixels): ByteArray {
        val spp = if (p.opaque) 3 else 4
        val bytesPerSample = if (p.sixteen) 2 else 1
        val rowBytes = p.w * spp * bytesPerSample
        val rowsPer = max(1, (64 * 1024) / max(1, rowBytes))
        val strips = ArrayList<ByteArray>()
        var y = 0
        while (y < p.h) {
            val rows = min(rowsPer, p.h - y)
            val raw = ByteArray(rows * rowBytes)
            var k = 0
            for (i in y * p.w until (y + rows) * p.w) for (c in 0 until spp) {
                if (p.sixteen) {
                    val o = i * 8 + c * 2
                    raw[k++] = p.data[o]
                    raw[k++] = p.data[o + 1]
                } else raw[k++] = p.data[i * 4 + c]
            }
            val d = Deflater(6)
            d.setInput(raw)
            d.finish()
            val buf = ByteArrayOutputStream()
            val tmp = ByteArray(65536)
            while (!d.finished()) buf.write(tmp, 0, d.deflate(tmp))
            d.end()
            strips += buf.toByteArray()
            y += rows
        }
        val entries = ArrayList<Triple<Int, Int, IntArray>>() // tag, tipo, valores
        val bits = IntArray(spp) { 8 * bytesPerSample }
        entries += Triple(256, 4, intArrayOf(p.w))
        entries += Triple(257, 4, intArrayOf(p.h))
        entries += Triple(258, 3, bits)
        entries += Triple(259, 3, intArrayOf(8))
        entries += Triple(262, 3, intArrayOf(2))
        entries += Triple(273, 4, IntArray(strips.size))
        entries += Triple(277, 3, intArrayOf(spp))
        entries += Triple(278, 4, intArrayOf(rowsPer))
        entries += Triple(279, 4, strips.map { it.size }.toIntArray())
        val dpi = p.dpi.roundToInt().coerceAtLeast(1)
        entries += Triple(282, 5, intArrayOf(dpi, 1))
        entries += Triple(283, 5, intArrayOf(dpi, 1))
        entries += Triple(284, 3, intArrayOf(1))
        entries += Triple(296, 3, intArrayOf(2))
        entries += Triple(305, 2, "Dionisio\u0000".map { it.code }.toIntArray())
        if (spp == 4) entries += Triple(338, 3, intArrayOf(2))
        // Cabeçalho, diretório, dados longos dos campos e depois as faixas.
        val dirSize = 2 + entries.size * 12 + 4
        fun bytesOf(type: Int, v: IntArray) = when (type) { 3 -> v.size * 2; 4 -> v.size * 4; 5 -> v.size / 2 * 8; else -> v.size }
        var extra = 8 + dirSize
        val extraAt = IntArray(entries.size)
        entries.forEachIndexed { i, (_, type, v) -> val n = bytesOf(type, v); if (n > 4) { extraAt[i] = extra; extra += n + (n and 1) } }
        var stripPos = extra
        val stripOffsets = strips.map { s -> stripPos.also { stripPos += s.size } }
        val bb = ByteBuffer.allocate(stripPos).order(ByteOrder.LITTLE_ENDIAN)
        bb.put('I'.code.toByte()).put('I'.code.toByte()).putShort(42).putInt(8)
        bb.putShort(entries.size.toShort())
        entries.forEachIndexed { i, (tag, type, v0) ->
            val v = if (tag == 273) stripOffsets.toIntArray() else v0
            bb.putShort(tag.toShort()).putShort(type.toShort())
            bb.putInt(if (type == 5) v.size / 2 else v.size)
            val n = bytesOf(type, v)
            fun putValues(buf: ByteBuffer) = v.forEach { x -> when (type) { 3 -> buf.putShort(x.toShort()); 4, 5 -> buf.putInt(x); else -> buf.put(x.toByte()) } }
            if (n <= 4) {
                val at = bb.position()
                putValues(bb)
                bb.position(at + 4)
            } else {
                bb.putInt(extraAt[i])
                val keep = bb.position()
                bb.position(extraAt[i])
                putValues(bb)
                bb.position(keep)
            }
        }
        bb.putInt(0)
        bb.position(stripOffsets.firstOrNull() ?: stripPos)
        strips.forEach { bb.put(it) }
        return bb.array()
    }

    // ---- Photoshop

    fun isPsd(b: ByteArray) = b.size > 26 && String(b, 0, 4, Charsets.ISO_8859_1) == "8BPS"

    fun readPsd(b: ByteArray): Pixels {
        val channels = u16be(b, 12)
        val h = u32be(b, 14)
        val w = u32be(b, 18)
        val depth = u16be(b, 22)
        val mode = u16be(b, 24)
        if (u16be(b, 4) != 1) throw CodecException("Arquivo PSB grande demais: abra no Windows.")
        if (depth != 8 && depth != 16) throw CodecException("PSD de $depth bits não é aberto no Android.")
        if (mode != 3 && mode != 1) throw CodecException("Este PSD não está em RGB nem em tons de cinza.")
        var o = 26
        o += 4 + u32be(b, o)
        o += 4 + u32be(b, o)
        o += 4 + u32be(b, o)
        val comp = u16be(b, o)
        o += 2
        val bps = depth / 8
        val plane = w * h * bps
        val use = if (mode == 3) min(channels, 4) else min(channels, 2)
        val planes = Array(use) { ByteArray(plane) }
        if (comp == 0) {
            for (c in 0 until use) System.arraycopy(b, o + c * plane, planes[c], 0, plane)
        } else if (comp == 1) {
            val counts = IntArray(channels * h) { u16be(b, o + it * 2) }
            var p = o + channels * h * 2
            for (c in 0 until channels) for (y in 0 until h) {
                val n = counts[c * h + y]
                if (c < use) {
                    val row = unpackBits(b.copyOfRange(p, p + n), w * bps)
                    System.arraycopy(row, 0, planes[c], y * w * bps, min(row.size, w * bps))
                }
                p += n
            }
        } else throw CodecException("Este PSD usa uma compressão que não é aberta no Android.")
        val n = if (mode == 3) use else use
        return assemble(w, h, depth == 16, n, 72f) { i, c -> if (bps == 1) (planes[c][i].toInt() and 255) * 257 else u16be(planes[c], i * 2) }
    }

    fun writePsd(p: Pixels): ByteArray {
        val channels = if (p.opaque) 3 else 4
        val bps = if (p.sixteen) 2 else 1
        val out = ByteArrayOutputStream()
        val d = DataOutputStream(out)
        d.writeBytes("8BPS")
        d.writeShort(1)
        d.write(ByteArray(6))
        d.writeShort(channels)
        d.writeInt(p.h)
        d.writeInt(p.w)
        d.writeShort(bps * 8)
        d.writeShort(3)
        d.writeInt(0)
        // Recurso 1005: resolução em pontos por polegada.
        val res = ByteArrayOutputStream().also { r ->
            val x = DataOutputStream(r)
            x.writeBytes("8BIM"); x.writeShort(0x03ED); x.writeShort(0); x.writeInt(16)
            val fixed = (p.dpi * 65536).roundToInt()
            x.writeInt(fixed); x.writeShort(1); x.writeShort(1); x.writeInt(fixed); x.writeShort(1); x.writeShort(1)
        }.toByteArray()
        d.writeInt(res.size)
        d.write(res)
        d.writeInt(0)
        d.writeShort(1)
        val rows = Array(channels * p.h) { ByteArrayOutputStream() }
        val line = ByteArray(p.w * bps)
        for (c in 0 until channels) for (y in 0 until p.h) {
            for (x in 0 until p.w) {
                val i = y * p.w + x
                if (bps == 1) line[x] = p.data[i * 4 + c]
                else { val v = p.get16(i, c); line[x * 2] = (v shr 8).toByte(); line[x * 2 + 1] = v.toByte() }
            }
            packBits(line, 0, line.size, rows[c * p.h + y])
        }
        rows.forEach { d.writeShort(it.size()) }
        rows.forEach { it.writeTo(d) }
        d.flush()
        return out.toByteArray()
    }

    // ---- Targa

    fun readTga(b: ByteArray): Pixels {
        val idLen = b[0].toInt() and 255
        val mapType = b[1].toInt() and 255
        val type = b[2].toInt() and 255
        val mapLen = u16le(b, 5)
        val mapBits = b[7].toInt() and 255
        val w = u16le(b, 12)
        val h = u16le(b, 14)
        val bits = b[16].toInt() and 255
        val desc = b[17].toInt() and 255
        if (type !in setOf(2, 3, 10, 11) || (bits != 8 && bits != 24 && bits != 32)) throw CodecException("Este TGA usa uma variação que não é aberta no Android.")
        var o = 18 + idLen + if (mapType == 1) mapLen * ((mapBits + 7) / 8) else 0
        val bpp = bits / 8
        val px = ByteArray(w * h * bpp)
        if (type < 9) System.arraycopy(b, o, px, 0, min(px.size, b.size - o)) else {
            var k = 0
            while (k < px.size && o < b.size) {
                val head = b[o++].toInt() and 255
                val n = (head and 127) + 1
                if (head >= 128) { repeat(n) { System.arraycopy(b, o, px, k, bpp); k += bpp }; o += bpp } else { System.arraycopy(b, o, px, k, min(n * bpp, px.size - k)); k += n * bpp; o += n * bpp }
            }
        }
        val top = desc and 0x20 != 0
        return assemble(w, h, false, if (bpp == 1) 1 else if (bpp == 4) 4 else 3, 72f) { i, c ->
            val x = i % w
            val y = i / w
            val src = ((if (top) y else h - 1 - y) * w + x) * bpp
            val v = if (bpp == 1) px[src] else when (c) { 0 -> px[src + 2]; 1 -> px[src + 1]; 2 -> px[src]; else -> px[src + 3] }
            (v.toInt() and 255) * 257
        }
    }

    fun writeTga(p: Pixels): ByteArray {
        val out = ByteArray(18 + p.w * p.h * 4 + 26)
        out[2] = 2
        out[12] = p.w.toByte(); out[13] = (p.w shr 8).toByte()
        out[14] = p.h.toByte(); out[15] = (p.h shr 8).toByte()
        out[16] = 32
        out[17] = 0x28
        var k = 18
        for (i in 0 until p.w * p.h) {
            out[k++] = p.get8(i, 2).toByte(); out[k++] = p.get8(i, 1).toByte(); out[k++] = p.get8(i, 0).toByte(); out[k++] = p.get8(i, 3).toByte()
        }
        "\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000TRUEVISION-XFILE.\u0000".forEach { out[k++] = it.code.toByte() }
        return out
    }

    // ---- QOI

    fun isQoi(b: ByteArray) = b.size > 14 && String(b, 0, 4, Charsets.ISO_8859_1) == "qoif"

    fun readQoi(b: ByteArray): Pixels {
        val w = u32be(b, 4)
        val h = u32be(b, 8)
        val out = ByteArray(w * h * 4)
        val index = IntArray(64)
        var r = 0; var g = 0; var bl = 0; var a = 255
        var p = 14
        var run = 0
        for (i in 0 until w * h) {
            if (run > 0) run-- else if (p < b.size - 8) {
                val b1 = b[p++].toInt() and 255
                when {
                    b1 == 0xFE -> { r = b[p++].toInt() and 255; g = b[p++].toInt() and 255; bl = b[p++].toInt() and 255 }
                    b1 == 0xFF -> { r = b[p++].toInt() and 255; g = b[p++].toInt() and 255; bl = b[p++].toInt() and 255; a = b[p++].toInt() and 255 }
                    b1 shr 6 == 0 -> { val c = index[b1]; r = c shr 24 and 255; g = c shr 16 and 255; bl = c shr 8 and 255; a = c and 255 }
                    b1 shr 6 == 1 -> { r = (r + (b1 shr 4 and 3) - 2) and 255; g = (g + (b1 shr 2 and 3) - 2) and 255; bl = (bl + (b1 and 3) - 2) and 255 }
                    b1 shr 6 == 2 -> { val b2 = b[p++].toInt() and 255; val dg = (b1 and 63) - 32; r = (r + dg - 8 + (b2 shr 4 and 15)) and 255; g = (g + dg) and 255; bl = (bl + dg - 8 + (b2 and 15)) and 255 }
                    else -> run = b1 and 63
                }
                index[(r * 3 + g * 5 + bl * 7 + a * 11) % 64] = (r shl 24) or (g shl 16) or (bl shl 8) or a
            }
            out[i * 4] = r.toByte(); out[i * 4 + 1] = g.toByte(); out[i * 4 + 2] = bl.toByte(); out[i * 4 + 3] = a.toByte()
        }
        return Pixels(w, h, false, out)
    }

    fun writeQoi(p: Pixels): ByteArray {
        val out = ByteArrayOutputStream(p.w * p.h * 2)
        val d = DataOutputStream(out)
        d.writeBytes("qoif"); d.writeInt(p.w); d.writeInt(p.h); d.writeByte(if (p.opaque) 3 else 4); d.writeByte(0)
        val index = IntArray(64)
        var pr = 0; var pg = 0; var pb = 0; var pa = 255
        var run = 0
        val n = p.w * p.h
        for (i in 0 until n) {
            val r = p.get8(i, 0); val g = p.get8(i, 1); val b = p.get8(i, 2); val a = p.get8(i, 3)
            if (r == pr && g == pg && b == pb && a == pa) {
                run++
                if (run == 62 || i == n - 1) { d.writeByte(0xC0 or (run - 1)); run = 0 }
                continue
            }
            if (run > 0) { d.writeByte(0xC0 or (run - 1)); run = 0 }
            val h = (r * 3 + g * 5 + b * 7 + a * 11) % 64
            val c = (r shl 24) or (g shl 16) or (b shl 8) or a
            if (index[h] == c) d.writeByte(h) else {
                index[h] = c
                if (a == pa) {
                    val dr = ((r - pr + 128) and 255) - 128; val dg = ((g - pg + 128) and 255) - 128; val db = ((b - pb + 128) and 255) - 128
                    val drg = dr - dg; val dbg = db - dg
                    when {
                        dr in -2..1 && dg in -2..1 && db in -2..1 -> d.writeByte(0x40 or ((dr + 2) shl 4) or ((dg + 2) shl 2) or (db + 2))
                        dg in -32..31 && drg in -8..7 && dbg in -8..7 -> { d.writeByte(0x80 or (dg + 32)); d.writeByte(((drg + 8) shl 4) or (dbg + 8)) }
                        else -> { d.writeByte(0xFE); d.writeByte(r); d.writeByte(g); d.writeByte(b) }
                    }
                } else { d.writeByte(0xFF); d.writeByte(r); d.writeByte(g); d.writeByte(b); d.writeByte(a) }
            }
            pr = r; pg = g; pb = b; pa = a
        }
        d.write(byteArrayOf(0, 0, 0, 0, 0, 0, 0, 1))
        d.flush()
        return out.toByteArray()
    }

    // ---- BMP

    fun writeBmp(p: Pixels): ByteArray {
        val row = (p.w * 3 + 3) and 3.inv()
        val size = 54 + row * p.h
        val bb = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        val ppm = (p.dpi / 0.0254f).roundToInt()
        bb.put('B'.code.toByte()).put('M'.code.toByte()).putInt(size).putInt(0).putInt(54)
        bb.putInt(40).putInt(p.w).putInt(p.h).putShort(1).putShort(24).putInt(0).putInt(row * p.h).putInt(ppm).putInt(ppm).putInt(0).putInt(0)
        for (y in p.h - 1 downTo 0) {
            val start = bb.position()
            for (x in 0 until p.w) { val i = y * p.w + x; bb.put(p.get8(i, 2).toByte()).put(p.get8(i, 1).toByte()).put(p.get8(i, 0).toByte()) }
            bb.position(start + row)
        }
        return bb.array()
    }

    // ---- GIF

    /** Até 256 cores: as exatas quando cabem, senão corte pela mediana. Transparência de um bit. */
    fun writeGif(p: Pixels): ByteArray {
        val n = p.w * p.h
        val rgb = IntArray(n) { (p.get8(it, 0) shl 16) or (p.get8(it, 1) shl 8) or p.get8(it, 2) }
        val clear = BooleanArray(n) { p.get8(it, 3) < 128 }
        val hasClear = clear.any { it }
        val room = if (hasClear) 255 else 256
        val distinct = LinkedHashSet<Int>()
        for (i in 0 until n) if (!clear[i]) { distinct += rgb[i]; if (distinct.size > room) break }
        val palette: IntArray = if (distinct.size <= room) distinct.toIntArray() else medianCut(rgb, clear, room)
        val exact = HashMap<Int, Int>().apply { palette.forEachIndexed { i, c -> put(c, i) } }
        val cache = IntArray(32768) { -1 }
        fun nearest(c: Int): Int {
            exact[c]?.let { return it }
            val key = (c shr 9 and 0x7C00) or (c shr 6 and 0x3E0) or (c shr 3 and 0x1F)
            if (cache[key] >= 0) return cache[key]
            var best = 0
            var bd = Int.MAX_VALUE
            for (i in palette.indices) {
                val q = palette[i]
                val dr = (c shr 16 and 255) - (q shr 16 and 255); val dg = (c shr 8 and 255) - (q shr 8 and 255); val db = (c and 255) - (q and 255)
                val d = dr * dr * 3 + dg * dg * 4 + db * db * 2
                if (d < bd) { bd = d; best = i }
            }
            cache[key] = best
            return best
        }
        val transparent = palette.size
        val idx = ByteArray(n) { if (clear[it]) transparent.toByte() else nearest(rgb[it]).toByte() }
        val used = palette.size + if (hasClear) 1 else 0
        var bits = 1
        while ((1 shl bits) < used) bits++
        val out = ByteArrayOutputStream()
        val d = DataOutputStream(out)
        fun le16(v: Int) { d.writeByte(v and 255); d.writeByte(v shr 8 and 255) }
        d.writeBytes("GIF89a"); le16(p.w); le16(p.h)
        d.writeByte(0x80 or ((bits - 1) shl 4) or (bits - 1)); d.writeByte(0); d.writeByte(0)
        for (i in 0 until (1 shl bits)) { val c = palette.getOrElse(i) { 0 }; d.writeByte(c shr 16 and 255); d.writeByte(c shr 8 and 255); d.writeByte(c and 255) }
        if (hasClear) { d.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 1, 0, 0)); d.writeByte(transparent); d.writeByte(0) }
        d.writeByte(0x2C); le16(0); le16(0); le16(p.w); le16(p.h); d.writeByte(0)
        val min = max(2, bits)
        d.writeByte(min)
        val data = lzwGif(idx, min)
        var k = 0
        while (k < data.size) { val len = min(255, data.size - k); d.writeByte(len); d.write(data, k, len); k += len }
        d.writeByte(0); d.writeByte(0x3B)
        d.flush()
        return out.toByteArray()
    }

    private fun medianCut(rgb: IntArray, clear: BooleanArray, count: Int): IntArray {
        val step = max(1, rgb.size / 200_000)
        val sample = ArrayList<Int>()
        for (i in rgb.indices step step) if (!clear[i]) sample += rgb[i]
        if (sample.isEmpty()) return intArrayOf(0)
        val boxes = ArrayList<IntArray>().apply { add(sample.toIntArray()) }
        fun range(b: IntArray, s: Int) = (b.maxOf { it shr s and 255 } - b.minOf { it shr s and 255 })
        while (boxes.size < count) {
            val (i, sh) = boxes.indices.flatMap { i -> listOf(16, 8, 0).map { s -> i to s } }.filter { boxes[it.first].size > 1 }.maxByOrNull { range(boxes[it.first], it.second) } ?: break
            if (range(boxes[i], sh) == 0) break
            val sorted = boxes[i].sortedBy { it shr sh and 255 }
            boxes[i] = sorted.subList(0, sorted.size / 2).toIntArray()
            boxes += sorted.subList(sorted.size / 2, sorted.size).toIntArray()
        }
        return boxes.map { b -> val r = b.sumOf { (it shr 16 and 255).toLong() } / b.size; val g = b.sumOf { (it shr 8 and 255).toLong() } / b.size; val bl = b.sumOf { (it and 255).toLong() } / b.size; ((r shl 16) or (g shl 8) or bl).toInt() }.distinct().toIntArray()
    }

    private fun lzwGif(idx: ByteArray, minSize: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var acc = 0
        var nbits = 0
        var size = minSize + 1
        val clearCode = 1 shl minSize
        val end = clearCode + 1
        fun emit(code: Int) {
            acc = acc or (code shl nbits)
            nbits += size
            while (nbits >= 8) { out.write(acc and 255); acc = acc ushr 8; nbits -= 8 }
        }
        val dict = HashMap<Int, Int>()
        var next = end + 1
        emit(clearCode)
        if (idx.isEmpty()) { emit(end); if (nbits > 0) out.write(acc and 255); return out.toByteArray() }
        var prefix = idx[0].toInt() and 255
        for (i in 1 until idx.size) {
            val k = idx[i].toInt() and 255
            val key = (prefix shl 8) or k
            val found = dict[key]
            if (found != null) { prefix = found; continue }
            emit(prefix)
            if (next < 4096) {
                dict[key] = next++
                if (next > (1 shl size) && size < 12) size++
            } else {
                emit(clearCode)
                dict.clear()
                next = end + 1
                size = minSize + 1
            }
            prefix = k
        }
        emit(prefix)
        emit(end)
        if (nbits > 0) out.write(acc and 255)
        return out.toByteArray()
    }

    // ---- Ícone

    /** Ícone com vários tamanhos, cada um em PNG, num quadro quadrado e transparente. */
    fun writeIco(img: Image): ByteArray {
        val side = max(img.width, img.height)
        val sizes = listOf(256, 128, 64, 48, 32, 24, 16).filter { it <= side }.ifEmpty { listOf(side.coerceAtMost(256)) }
        val pngs = sizes.map { s ->
            Surface.makeRaster(ImageInfo(s, s, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB)).use { surf ->
                val k = s.toFloat() / side
                val dw = img.width * k
                val dh = img.height * k
                surf.canvas.drawImageRect(img, Rect.makeWH(img.width.toFloat(), img.height.toFloat()), Rect.makeXYWH((s - dw) / 2, (s - dh) / 2, dw, dh), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), Paint(), true)
                surf.makeImageSnapshot().use { it.encodeToData(EncodedImageFormat.PNG)!!.bytes }
            }
        }
        val bb = ByteBuffer.allocate(6 + 16 * pngs.size + pngs.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN)
        bb.putShort(0).putShort(1).putShort(pngs.size.toShort())
        var at = 6 + 16 * pngs.size
        sizes.forEachIndexed { i, s ->
            bb.put((if (s >= 256) 0 else s).toByte()).put((if (s >= 256) 0 else s).toByte()).put(0).put(0).putShort(1).putShort(32).putInt(pngs[i].size).putInt(at)
            at += pngs[i].size
        }
        pngs.forEach { bb.put(it) }
        return bb.array()
    }
}
