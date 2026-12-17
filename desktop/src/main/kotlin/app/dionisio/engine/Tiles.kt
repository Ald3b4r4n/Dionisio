package app.dionisio.engine

import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/** Profundidade de cor do documento: 8 bits por canal ou 16 bits em ponto flutuante. */
enum class Depth(val bits: Int, val colorType: ColorType, val label: String) {
    EIGHT(8, ColorType.N32, "8 bits por canal"),
    SIXTEEN(16, ColorType.RGBA_F16, "16 bits por canal");

    fun info(w: Int, h: Int) = ImageInfo(w, h, colorType, ColorAlphaType.PREMUL, ColorSpace.sRGB)
    fun surface(w: Int, h: Int): Surface = Surface.makeRaster(info(w, h))
}

val NEAREST: SamplingMode = FilterMipmap(FilterMode.NEAREST, MipmapMode.NONE)
val LINEAR: SamplingMode = FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE)
val SMOOTH: SamplingMode = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)

fun irect(l: Int, t: Int, r: Int, b: Int): IRect = IRect.makeLTRB(l, t, r, b)

fun Rect.outset(d: Float) = Rect(left - d, top - d, right + d, bottom + d)

fun Rect.roundOut() = irect(floor(left).toInt(), floor(top).toInt(), ceil(right).toInt(), ceil(bottom).toInt())

/** Interseção, ou null quando vazia. */
fun IRect.clipTo(w: Int, h: Int): IRect? {
    val l = left.coerceIn(0, w)
    val t = top.coerceIn(0, h)
    val r = right.coerceIn(0, w)
    val b = bottom.coerceIn(0, h)
    return if (r > l && b > t) irect(l, t, r, b) else null
}

/**
 * Pixels de uma camada em blocos imutáveis de [SIZE]×[SIZE]. Editar devolve uma nova grade que
 * compartilha os blocos não tocados: desfazer é só voltar à grade anterior, sem copiar a imagem.
 * Bloco null = totalmente transparente.
 */
class Tiles private constructor(
    val width: Int,
    val height: Int,
    val depth: Depth,
    private val data: Array<Image?>,
) {
    val cols = (width + SIZE - 1) / SIZE
    val rows = (height + SIZE - 1) / SIZE

    fun tileRect(index: Int): IRect {
        val x = (index % cols) * SIZE
        val y = (index / cols) * SIZE
        return irect(x, y, min(x + SIZE, width), min(y + SIZE, height))
    }

    fun tile(index: Int): Image? = data[index]
    val count: Int get() = data.size
    val images: Sequence<Image> get() = data.asSequence().filterNotNull()

    fun indicesIn(bounds: IRect): List<Int> {
        val b = bounds.clipTo(width, height) ?: return emptyList()
        val out = ArrayList<Int>()
        for (r in b.top / SIZE..(b.bottom - 1) / SIZE) for (c in b.left / SIZE..(b.right - 1) / SIZE) out += r * cols + c
        return out
    }

    fun with(changes: Map<Int, Image?>): Tiles {
        if (changes.isEmpty()) return this
        val copy = data.copyOf()
        changes.forEach { (i, img) -> copy[i] = img }
        return Tiles(width, height, depth, copy)
    }

    /** Desenha em todos os blocos que cruzam [bounds], em coordenadas do documento. */
    fun edit(bounds: IRect, draw: (Canvas) -> Unit): Tiles {
        val changes = HashMap<Int, Image?>()
        for (i in indicesIn(bounds)) {
            val r = tileRect(i)
            depth.surface(r.width, r.height).use { s ->
                val c = s.canvas
                data[i]?.let { c.drawImage(it, 0f, 0f) }
                c.save()
                c.translate(-r.left.toFloat(), -r.top.toFloat())
                draw(c)
                c.restore()
                changes[i] = s.makeImageSnapshot()
            }
        }
        return with(changes)
    }

    fun draw(canvas: Canvas, paint: Paint? = null, sampling: SamplingMode = NEAREST, visible: IRect? = null) {
        // Sem antialias nas bordas: com zoom fracionário ele criaria emendas entre os blocos.
        val p = paint ?: Paint().apply { isAntiAlias = false }
        for (i in if (visible == null) data.indices.toList() else indicesIn(visible)) {
            val img = data[i] ?: continue
            val r = tileRect(i)
            canvas.drawImageRect(
                img, 0f, 0f, r.width.toFloat(), r.height.toFloat(),
                r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat(), sampling, p, true,
            )
        }
    }

    /** Copia uma região para uma imagem única. */
    fun toImage(region: IRect = irect(0, 0, width, height)): Image =
        depth.surface(region.width, region.height).use { s ->
            s.canvas.translate(-region.left.toFloat(), -region.top.toFloat())
            draw(s.canvas, visible = region)
            s.makeImageSnapshot()
        }

    companion object {
        const val SIZE = 512

        fun empty(w: Int, h: Int, depth: Depth): Tiles {
            require(w > 0 && h > 0) { "Tamanho inválido: $w × $h" }
            val n = ((w + SIZE - 1) / SIZE) * ((h + SIZE - 1) / SIZE)
            return Tiles(w, h, depth, arrayOfNulls(n))
        }

        fun filled(w: Int, h: Int, depth: Depth, color: Int): Tiles {
            val t = empty(w, h, depth)
            // Blocos do mesmo tamanho são idênticos: uma imagem só serve a todos.
            val same = HashMap<Pair<Int, Int>, Image>()
            return t.with((0 until t.count).associateWith { i ->
                val r = t.tileRect(i)
                same.getOrPut(r.width to r.height) {
                    depth.surface(r.width, r.height).use { it.canvas.drawColor(color); it.makeImageSnapshot() }
                }
            })
        }

        fun of(image: Image, depth: Depth, w: Int = image.width, h: Int = image.height, x: Int = 0, y: Int = 0): Tiles =
            empty(w, h, depth).edit(irect(x, y, x + image.width, y + image.height)) { it.drawImage(image, x.toFloat(), y.toFloat()) }
    }
}

fun Canvas.drawColor(color: Int, mode: BlendMode = BlendMode.SRC_OVER) {
    drawPaint(Paint().apply { this.color = color; blendMode = mode })
}

/** Lê uma região em BGRA 8 bits não pré-multiplicado, para algoritmos por pixel. */
fun Image.readArgb(): IntArray {
    val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL, ColorSpace.sRGB)
    val bmp = org.jetbrains.skia.Bitmap()
    bmp.allocPixels(info)
    check(readPixels(bmp)) { "Não foi possível ler os pixels" }
    val bytes = bmp.readPixels(info, width * 4, 0, 0)!!
    bmp.close()
    val out = IntArray(width * height)
    java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(out)
    return out
}

fun imageFromArgb(w: Int, h: Int, argb: IntArray): Image {
    val bytes = ByteArray(w * h * 4)
    java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(argb, 0, w * h)
    return Image.makeRaster(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL, ColorSpace.sRGB), bytes, w * 4)
}
