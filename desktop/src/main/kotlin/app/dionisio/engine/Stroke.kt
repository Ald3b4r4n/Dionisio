package app.dionisio.engine

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.Point
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

enum class BrushKind(val label: String, val hint: String) {
    ROUND("Pincel", "Traço liso e cheio"),
    SOFT("Pincel macio", "Bordas esfumadas"),
    CALLIGRAPHY("Caligrafia", "Ponta inclinada à direita"),
    CALLIGRAPHY_LEFT("Caneta caligráfica", "Ponta inclinada à esquerda"),
    AIRBRUSH("Aerógrafo", "Borrifa enquanto o botão estiver pressionado"),
    OIL("Óleo", "Cerdas aparentes"),
    CRAYON("Giz de cera", "Textura de papel"),
    MARKER("Marcador", "Cor translúcida e uniforme"),
    NATURAL("Lápis natural", "Grafite granulado"),
    WATERCOLOR("Aquarela", "Manchas suaves"),
}

/** O que o traço faz com a camada. */
sealed interface StrokeMode {
    data object Paint : StrokeMode
    data object Erase : StrokeMode
    data class Blur(val sigma: Float) : StrokeMode
    data class Pixelate(val block: Int) : StrokeMode
    data class Clone(val dx: Float, val dy: Float) : StrokeMode

    /** Traz de volta os pixels de um estado anterior; null = a camada ainda não existia. */
    data class Restore(val past: Tiles?) : StrokeMode
}

/**
 * Traço em andamento. O desenho acumula num buffer próprio e é composto sobre o estado
 * original bloco a bloco; assim a opacidade vale para o traço inteiro, não para cada carimbo.
 * [brush] null = lápis, sem antialias.
 */
class StrokeSession(
    val base: DocState,
    private val depth: Depth,
    private val brush: BrushKind?,
    private val size: Float,
    private val color: Int,
    private val opacity: Float,
    private val clip: Path?,
    private val mode: StrokeMode = StrokeMode.Paint,
    /** O centro do pincel macio cobre por inteiro já na primeira passada. */
    private val firm: Boolean = mode is StrokeMode.Restore,
) {
    private val buffers = HashMap<Int, Surface>()
    private val effects = HashMap<Int, Image>()
    private val live = HashMap<Int, Image>()
    private var last: Point? = null
    private var mid: Point? = null
    private var travelled = 0f
    private val rnd = Random(7)
    private val layerTiles = base.layer.tiles
    private val r = max(size / 2f, 0.5f)
    var state: DocState = base
        private set

    /** Pontos novos do ponteiro, em coordenadas do documento. */
    fun extend(points: List<Point>): DocState {
        for (p in points) {
            val prev = last
            if (prev == null) {
                dab(p)
                mid = p
            } else if (brush == null) {
                pixelLine(prev, p)
            } else {
                // Suavização: curva entre os pontos médios, com o ponto real como controle.
                val m1 = Point((prev.x + p.x) / 2, (prev.y + p.y) / 2)
                segment(mid!!, prev, m1)
                mid = m1
            }
            last = p
        }
        return state
    }

    /** Aerógrafo parado continua borrifando. */
    fun tick(): DocState {
        last?.let { if (brush == BrushKind.AIRBRUSH) dab(it) }
        return state
    }

    fun finish(): DocState {
        val m = mid
        val l = last
        if (brush != null && m != null && l != null && (m.x != l.x || m.y != l.y)) segment(m, l, l)
        buffers.values.forEach { it.close() }
        effects.values.forEach { it.close() }
        buffers.clear()
        effects.clear()
        live.clear()
        return state
    }

    private fun solid(a: Int = 255) = Paint().apply {
        isAntiAlias = true
        this.color = (this@StrokeSession.color and 0xFFFFFF) or (a shl 24)
    }

    private fun line(width: Float, a: Int = 255) = solid(a).apply {
        mode = PaintMode.STROKE
        strokeWidth = width
        strokeCap = PaintStrokeCap.ROUND
    }

    private fun textured(noise: Image, width: Float) = line(width).apply {
        shader = noise.makeShader(FilterTileMode.REPEAT, FilterTileMode.REPEAT)
        colorFilter = ColorFilter.makeBlend(this@StrokeSession.color or 0xFF000000.toInt(), BlendMode.SRC_IN)
    }

    private fun dab(p: Point) {
        when (brush) {
            null -> pixelLine(p, p)
            BrushKind.ROUND, BrushKind.MARKER ->
                paint(Rect(p.x - r - 2, p.y - r - 2, p.x + r + 2, p.y + r + 2)) { it.drawCircle(p.x, p.y, r, solid()) }
            else -> segment(p, p, p)
        }
    }

    /** Lápis: sem antialias, alinhado à grade de pixels. */
    private fun pixelLine(a: Point, b: Point) {
        val n = max(1, size.toInt())
        val x0 = floor(a.x)
        val y0 = floor(a.y)
        val x1 = floor(b.x)
        val y1 = floor(b.y)
        val steps = max(abs(x1 - x0), abs(y1 - y0)).toInt()
        val off = floor((n - 1) / 2f)
        val p = solid().apply { isAntiAlias = false }
        paint(Rect(min(x0, x1) - n, min(y0, y1) - n, max(x0, x1) + n + 1, max(y0, y1) + n + 1)) { c ->
            for (i in 0..steps) {
                val t = if (steps == 0) 0f else i.toFloat() / steps
                val x = Math.round(x0 + (x1 - x0) * t) - off
                val y = Math.round(y0 + (y1 - y0) * t) - off
                val box = Rect(x, y, x + n, y + n)
                if (n < 4) c.drawRect(box, p) else c.drawOval(box, p)
            }
        }
    }

    private fun segment(a: Point, ctrl: Point, b: Point) {
        val pad = r * 1.3f + 3f
        val bounds = Rect(
            min(a.x, min(b.x, ctrl.x)) - pad, min(a.y, min(b.y, ctrl.y)) - pad,
            max(a.x, max(b.x, ctrl.x)) + pad, max(a.y, max(b.y, ctrl.y)) + pad,
        )
        val still = hypot(a.x - b.x, a.y - b.y) < 0.01f
        fun curve(dx: Float = 0f, dy: Float = 0f): Path {
            val pb = PathBuilder().moveTo(a.x + dx, a.y + dy)
            if (still) pb.lineTo(b.x + dx + 0.01f, b.y + dy) else pb.quadTo(ctrl.x + dx, ctrl.y + dy, b.x + dx, b.y + dy)
            return pb.detach()
        }
        when (brush) {
            null -> pixelLine(a, b)
            BrushKind.ROUND, BrushKind.MARKER -> {
                val p = curve()
                paint(bounds) { it.drawPath(p, line(size)) }
            }
            BrushKind.CRAYON -> {
                val p = curve()
                paint(bounds) { it.drawPath(p, textured(Textures.crayon, size)) }
            }
            BrushKind.NATURAL -> {
                val p = curve()
                paint(bounds) {
                    it.drawPath(p, textured(Textures.graphite, size))
                    it.drawPath(p, textured(Textures.graphite, size * 0.6f))
                }
            }
            BrushKind.CALLIGRAPHY, BrushKind.CALLIGRAPHY_LEFT -> {
                val ang = if (brush == BrushKind.CALLIGRAPHY) -PI / 4 else PI / 4
                val nx = (cos(ang) * r).toFloat()
                val ny = (sin(ang) * r).toFloat()
                val pts = sample(a, ctrl, b, max(1f, r / 4))
                paint(bounds) { c ->
                    val edge = line(max(1.2f, size * 0.08f))
                    for (i in pts.indices) {
                        val q = pts[i]
                        c.drawLine(q.x - nx, q.y - ny, q.x + nx, q.y + ny, edge)
                        if (i > 0) {
                            val o = pts[i - 1]
                            val quad = arrayOf(Point(o.x - nx, o.y - ny), Point(o.x + nx, o.y + ny), Point(q.x + nx, q.y + ny), Point(q.x - nx, q.y - ny))
                            c.drawPath(PathBuilder().addPoly(quad, true).detach(), solid())
                        }
                    }
                }
            }
            BrushKind.OIL -> {
                val n = (size * 0.9f).toInt().coerceIn(5, 44)
                val seed = Random(11)
                val w = max(1f, size / sqrt(n.toFloat()) * 0.62f)
                val strands = List(n) {
                    val ang = seed.nextFloat() * 2 * PI
                    val d = sqrt(seed.nextFloat()) * (r - w / 2).coerceAtLeast(0f)
                    val tone = shade(color, (seed.nextFloat() - 0.5f) * 0.34f)
                    Triple(curve((cos(ang) * d).toFloat(), (sin(ang) * d).toFloat()), tone, w * (0.6f + seed.nextFloat() * 0.8f))
                }
                paint(bounds) { c ->
                    strands.forEach { (p, tone, sw) -> c.drawPath(p, line(sw).apply { this.color = (tone and 0xFFFFFF) or (215 shl 24) }) }
                }
            }
            BrushKind.SOFT -> {
                val pts = stamps(a, ctrl, b, max(1f, size * 0.08f))
                if (pts.isEmpty()) return
                // O centro precisa chegar a ~100% com a sobreposição dos carimbos; no retoque, sem sobrar o que se quer cobrir.
                val p = solid(if (firm) 255 else if (mode == StrokeMode.Paint || mode == StrokeMode.Erase) 90 else 140).apply { maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, max(0.6f, r * 0.24f)) }
                paint(bounds) { c -> pts.forEach { c.drawCircle(it.x, it.y, r * 0.62f, p) } }
            }
            BrushKind.WATERCOLOR -> {
                val pts = stamps(a, ctrl, b, max(1f, size * 0.14f))
                if (pts.isEmpty()) return
                // Posições sorteadas antes de desenhar: o mesmo traço é repetido em cada bloco.
                val blots = pts.map { Point(it.x + (rnd.nextFloat() - 0.5f) * r * 0.35f, it.y + (rnd.nextFloat() - 0.5f) * r * 0.35f) to r * 0.82f * (0.72f + rnd.nextFloat() * 0.35f) }
                val p = textured(Textures.wash, 1f).apply {
                    mode = PaintMode.FILL
                    alpha = 42
                    maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, max(0.5f, r * 0.07f))
                }
                paint(bounds) { c -> blots.forEach { (q, rad) -> c.drawCircle(q.x, q.y, rad, p) } }
            }
            BrushKind.AIRBRUSH -> {
                val pts = stamps(a, ctrl, b, max(1f, size * 0.25f)).ifEmpty { if (still) listOf(a) else return }
                val n = (6 + size * 0.55f).toInt()
                val dots = ArrayList<Point>(pts.size * n)
                for (q in pts) repeat(n) {
                    val ang = rnd.nextFloat() * 2 * PI
                    val d = sqrt(rnd.nextFloat()) * r
                    dots += Point((q.x + cos(ang) * d).toFloat(), (q.y + sin(ang) * d).toFloat())
                }
                val arr = dots.toTypedArray()
                paint(bounds) { c -> c.drawPoints(arr, line(max(1f, size / 45f), 200)) }
            }
        }
    }

    private fun quad(a: Point, c: Point, b: Point, t: Float): Point {
        val u = 1 - t
        return Point(u * u * a.x + 2 * u * t * c.x + t * t * b.x, u * u * a.y + 2 * u * t * c.y + t * t * b.y)
    }

    private fun sample(a: Point, c: Point, b: Point, step: Float): List<Point> {
        val len = hypot(c.x - a.x, c.y - a.y) + hypot(b.x - c.x, b.y - c.y)
        val n = max(1, ceil(len / step).toInt())
        return List(n + 1) { quad(a, c, b, it.toFloat() / n) }
    }

    /** Carimbos com espaçamento constante entre chamadas, qualquer que seja a velocidade do mouse. */
    private fun stamps(a: Point, c: Point, b: Point, step: Float): List<Point> {
        val pts = sample(a, c, b, max(0.5f, step / 6))
        val out = ArrayList<Point>()
        if (travelled == 0f) out += a
        for (i in 1 until pts.size) {
            val before = floor(travelled / step)
            travelled += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
            if (floor(travelled / step) > before) out += pts[i]
        }
        if (travelled == 0f) travelled = 0.001f
        return out
    }

    /** Desenha no buffer do traço e recompõe os blocos atingidos sobre a camada original. */
    private fun paint(bounds: Rect, draw: (Canvas) -> Unit) {
        val changes = HashMap<Int, Image?>()
        for (i in layerTiles.indicesIn(bounds.roundOut())) {
            val t = layerTiles.tileRect(i)
            val buf = buffers.getOrPut(i) { depth.surface(t.width, t.height) }
            buf.canvas.save()
            buf.canvas.translate(-t.left.toFloat(), -t.top.toFloat())
            draw(buf.canvas)
            buf.canvas.restore()
            val mask = buf.makeImageSnapshot()
            val out = depth.surface(t.width, t.height)
            val c = out.canvas
            layerTiles.tile(i)?.let { c.drawImage(it, 0f, 0f) }
            c.save()
            clip?.let { p ->
                c.translate(-t.left.toFloat(), -t.top.toFloat())
                c.clipPath(p, true)
                c.translate(t.left.toFloat(), t.top.toFloat())
            }
            val a = (opacity * 255).toInt().coerceIn(1, 255)
            when (mode) {
                StrokeMode.Paint -> c.drawImage(mask, 0f, 0f, Paint().apply { alpha = a })
                StrokeMode.Erase -> c.drawImage(mask, 0f, 0f, Paint().apply { alpha = a; blendMode = BlendMode.DST_OUT })
                else -> {
                    // Substitui a camada pelo efeito dentro da máscara, sem somar transparências.
                    c.drawImage(mask, 0f, 0f, Paint().apply { alpha = a; blendMode = BlendMode.DST_OUT })
                    c.saveLayer(null, Paint().apply { blendMode = BlendMode.PLUS })
                    c.drawImage(mask, 0f, 0f, Paint().apply { alpha = a })
                    c.drawImage(effects.getOrPut(i) { effect(i, t) }, 0f, 0f, Paint().apply { blendMode = BlendMode.SRC_IN })
                    c.restore()
                }
            }
            c.restore()
            changes[i] = out.makeImageSnapshot()
            out.close()
            mask.close()
        }
        if (changes.isEmpty()) return
        state = state.withTiles(state.layer.tiles.with(changes))
        // Blocos intermediários nunca entram no histórico: libera já a memória nativa.
        changes.forEach { (i, img) -> live.put(i, img!!)?.close() }
    }

    private fun effect(index: Int, t: IRect): Image = depth.surface(t.width, t.height).use { s ->
        val c = s.canvas
        when (val fx = this@StrokeSession.mode) {
            is StrokeMode.Blur -> {
                val pad = (fx.sigma * 3).toInt() + 1
                val region = irect(t.left - pad, t.top - pad, t.right + pad, t.bottom + pad).clipTo(layerTiles.width, layerTiles.height)!!
                layerTiles.toImage(region).use { src ->
                    val p = Paint().apply { imageFilter = ImageFilter.makeBlur(fx.sigma, fx.sigma, FilterTileMode.CLAMP) }
                    c.drawImage(src, (region.left - t.left).toFloat(), (region.top - t.top).toFloat(), p)
                }
            }
            is StrokeMode.Pixelate -> {
                // Alinha ao múltiplo do bloco para os quadrados continuarem entre os blocos de 512.
                val b = fx.block
                val region = irect(
                    t.left / b * b, t.top / b * b,
                    min(layerTiles.width, (t.right + b - 1) / b * b), min(layerTiles.height, (t.bottom + b - 1) / b * b),
                )
                layerTiles.toImage(region).use { src ->
                    Filters.pixelate(src, b, depth).use { c.drawImage(it, (region.left - t.left).toFloat(), (region.top - t.top).toFloat()) }
                }
            }
            is StrokeMode.Clone -> {
                c.translate(-t.left + fx.dx, -t.top + fx.dy)
                val from = Rect(t.left - fx.dx, t.top - fx.dy, t.right - fx.dx, t.bottom - fx.dy).outset(1f)
                layerTiles.draw(c, null, NEAREST, from.roundOut())
            }
            is StrokeMode.Restore -> fx.past?.tile(index)?.let { c.drawImage(it, 0f, 0f) }
            else -> layerTiles.tile(index)?.let { c.drawImage(it, 0f, 0f) }
        }
        s.makeImageSnapshot()
    }
}

fun shade(color: Int, k: Float): Int {
    fun ch(v: Int) = (if (k < 0) v * (1 + k) else v + (255 - v) * k).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ch(color shr 16 and 255) shl 16) or (ch(color shr 8 and 255) shl 8) or ch(color and 255)
}

/** Texturas em tons de alfa, repetíveis, geradas uma vez. */
object Textures {
    private const val N = 256

    private fun noise(seed: Long, smooth: Int): FloatArray {
        val r = Random(seed)
        var v = FloatArray(N * N) { r.nextFloat() }
        repeat(smooth) {
            val o = FloatArray(N * N)
            for (y in 0 until N) for (x in 0 until N) {
                var s = 0f
                for (dy in -1..1) for (dx in -1..1) s += v[((y + dy + N) % N) * N + (x + dx + N) % N]
                o[y * N + x] = s / 9
            }
            v = o
        }
        val lo = v.min()
        val hi = v.max()
        return FloatArray(v.size) { (v[it] - lo) / (hi - lo) }
    }

    private fun image(seed: Long, smooth: Int, alpha: (Float) -> Float): Image {
        val n = noise(seed, smooth)
        return imageFromArgb(N, N, IntArray(N * N) { ((alpha(n[it]).coerceIn(0f, 1f) * 255).toInt() shl 24) or 0xFFFFFF })
    }

    val crayon by lazy { image(3, 1) { (it - 0.36f) * 5f } }
    val graphite by lazy { image(5, 0) { if (it > 0.45f) 0.35f + it * 0.5f else 0.05f } }
    val wash by lazy { image(9, 7) { 0.45f + it * 0.6f } }
}
