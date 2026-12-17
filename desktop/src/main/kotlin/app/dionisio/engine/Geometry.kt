package app.dionisio.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.IPoint
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Path
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Region
import org.jetbrains.skia.SamplingMode

enum class Resample(val label: String) {
    BEST("Alta qualidade"),
    BILINEAR("Bilinear"),
    PIXELS("Vizinho mais próximo (pixel art)"),
}

private val CATMULL: SamplingMode = CubicResampler(0f, 0.5f)

/** Operações que mudam a geometria do documento inteiro. */
object Geometry {
    const val MAX_SIDE = 30_000

    fun scale(src: Image, w: Int, h: Int, q: Resample, depth: Depth): Image {
        var cur = src
        fun step(nw: Int, nh: Int, s: SamplingMode) {
            val next = depth.surface(nw, nh).use {
                it.canvas.drawImageRect(cur, 0f, 0f, cur.width.toFloat(), cur.height.toFloat(), 0f, 0f, nw.toFloat(), nh.toFloat(), s, Paint(), true)
                it.makeImageSnapshot()
            }
            if (cur !== src) cur.close()
            cur = next
        }
        // Reduções grandes vão pela metade de cada vez: cada passo é uma média exata, sem serrilhado.
        if (q == Resample.BEST) {
            while (cur.width >= w * 2 || cur.height >= h * 2) {
                step(if (cur.width >= w * 2) (cur.width + 1) / 2 else cur.width, if (cur.height >= h * 2) (cur.height + 1) / 2 else cur.height, LINEAR)
            }
        }
        if (cur.width != w || cur.height != h || cur === src) {
            step(w, h, when (q) { Resample.BEST -> CATMULL; Resample.BILINEAR -> LINEAR; Resample.PIXELS -> NEAREST })
        }
        return cur
    }

    private fun DocState.mapLayers(w: Int, h: Int, f: (Layer) -> Layer) = copy(width = w, height = h, layers = layers.map(f))

    private fun Layer.blank(w: Int, h: Int, fill: Int) =
        if (background) Tiles.filled(w, h, tiles.depth, fill) else Tiles.empty(w, h, tiles.depth)

    fun resize(s: DocState, w: Int, h: Int, q: Resample): DocState = s.mapLayers(w, h) { l ->
        l.tiles.toImage().use { src -> scale(src, w, h, q, l.tiles.depth).use { l.copy(tiles = Tiles.of(it, l.tiles.depth)) } }
    }

    /** Muda o tamanho da tela mantendo o conteúdo em ([dx], [dy]). Área nova do fundo recebe [fill]. */
    fun canvas(s: DocState, w: Int, h: Int, dx: Int, dy: Int, fill: Int): DocState = s.mapLayers(w, h) { l ->
        val old = l.tiles
        l.copy(tiles = l.blank(w, h, fill).edit(irect(dx, dy, dx + old.width, dy + old.height)) { c ->
            c.translate(dx.toFloat(), dy.toFloat())
            c.clipRect(Rect(0f, 0f, old.width.toFloat(), old.height.toFloat()), false)
            c.drawColor(0, BlendMode.SRC)
            old.draw(c)
        })
    }

    fun crop(s: DocState, r: IRect): DocState {
        val c = r.clipTo(s.width, s.height) ?: return s
        return s.mapLayers(c.width, c.height) { l -> l.tiles.toImage(c).use { l.copy(tiles = Tiles.of(it, l.tiles.depth)) } }
    }

    fun rotate90(s: DocState, turns: Int): DocState {
        val t = ((turns % 4) + 4) % 4
        if (t == 0) return s
        val w = if (t == 2) s.width else s.height
        val h = if (t == 2) s.height else s.width
        return s.mapLayers(w, h) { l ->
            l.copy(tiles = Tiles.empty(w, h, l.tiles.depth).edit(irect(0, 0, w, h)) { c ->
                when (t) {
                    1 -> { c.translate(w.toFloat(), 0f); c.rotate(90f) }
                    2 -> { c.translate(w.toFloat(), h.toFloat()); c.rotate(180f) }
                    else -> { c.translate(0f, h.toFloat()); c.rotate(270f) }
                }
                l.tiles.draw(c)
            })
        }
    }

    fun flip(s: DocState, horizontal: Boolean): DocState = s.mapLayers(s.width, s.height) { l ->
        l.copy(tiles = Tiles.empty(s.width, s.height, l.tiles.depth).edit(s.bounds) { c ->
            if (horizontal) {
                c.translate(s.width.toFloat(), 0f)
                c.scale(-1f, 1f)
            } else {
                c.translate(0f, s.height.toFloat())
                c.scale(1f, -1f)
            }
            l.tiles.draw(c)
        })
    }

    /** Giro livre e inclinação em graus, ampliando a tela para caber tudo. */
    fun transform(s: DocState, angle: Float, skewX: Float, skewY: Float, fill: Int): DocState {
        val kx = tan(Math.toRadians(skewX.toDouble())).toFloat()
        val ky = tan(Math.toRadians(skewY.toDouble())).toFloat()
        val a = Math.toRadians(angle.toDouble())
        val ca = cos(a).toFloat()
        val sa = sin(a).toFloat()
        val hw = s.width / 2f
        val hh = s.height / 2f
        fun map(x: Float, y: Float): Pair<Float, Float> {
            val sx = x + kx * y
            val sy = y + ky * x
            return (sx * ca - sy * sa) to (sx * sa + sy * ca)
        }
        val pts = listOf(map(-hw, -hh), map(hw, -hh), map(hw, hh), map(-hw, hh))
        val w = (pts.maxOf { it.first } - pts.minOf { it.first }).roundToInt().coerceIn(1, MAX_SIDE)
        val h = (pts.maxOf { it.second } - pts.minOf { it.second }).roundToInt().coerceIn(1, MAX_SIDE)
        return s.mapLayers(w, h) { l ->
            l.tiles.toImage().use { src ->
                l.copy(tiles = l.blank(w, h, fill).edit(irect(0, 0, w, h)) { c ->
                    c.translate(w / 2f, h / 2f)
                    c.rotate(angle)
                    c.skew(kx, ky)
                    c.drawImageRect(src, 0f, 0f, src.width.toFloat(), src.height.toFloat(), -hw, -hh, hw, hh, CATMULL, Paint().apply { isAntiAlias = true }, true)
                })
            }
        }
    }
}

/** Balde, varinha e remoção de fundo. */
object Flood {
    class Mask(val w: Int, val h: Int, val bits: BooleanArray, val bounds: IRect)

    private fun near(a: Int, b: Int, tol: Int): Boolean {
        val aa = a ushr 24
        val ba = b ushr 24
        if (aa == 0 && ba == 0) return true
        return abs(aa - ba) <= tol && abs((a shr 16 and 255) - (b shr 16 and 255)) <= tol &&
            abs((a shr 8 and 255) - (b shr 8 and 255)) <= tol && abs((a and 255) - (b and 255)) <= tol
    }

    /** Região parecida com a cor das sementes. [tolerance] de 0 a 1. */
    fun select(px: IntArray, w: Int, h: Int, seeds: List<IPoint>, tolerance: Float, contiguous: Boolean): Mask? {
        val tol = (tolerance * 255).roundToInt()
        val bits = BooleanArray(w * h)
        var l = w
        var t = h
        var r = 0
        var b = 0
        fun mark(y: Int, x0: Int, x1: Int) {
            java.util.Arrays.fill(bits, y * w + x0, y * w + x1 + 1, true)
            l = min(l, x0)
            r = max(r, x1 + 1)
            t = min(t, y)
            b = max(b, y + 1)
        }
        for (seed in seeds) {
            if (seed.x !in 0 until w || seed.y !in 0 until h || bits[seed.y * w + seed.x]) continue
            val ref = px[seed.y * w + seed.x]
            if (!contiguous) {
                for (y in 0 until h) {
                    var x = 0
                    while (x < w) {
                        if (near(px[y * w + x], ref, tol)) {
                            val s = x
                            while (x < w && near(px[y * w + x], ref, tol)) x++
                            mark(y, s, x - 1)
                        } else {
                            x++
                        }
                    }
                }
                continue
            }
            val stack = ArrayDeque<Int>()
            stack.addLast(seed.y * w + seed.x)
            while (stack.isNotEmpty()) {
                val i = stack.removeLast()
                if (bits[i]) continue
                val y = i / w
                var x0 = i % w
                var x1 = x0
                while (x0 > 0 && !bits[y * w + x0 - 1] && near(px[y * w + x0 - 1], ref, tol)) x0--
                while (x1 < w - 1 && !bits[y * w + x1 + 1] && near(px[y * w + x1 + 1], ref, tol)) x1++
                mark(y, x0, x1)
                for (d in -1..1 step 2) {
                    val ny = y + d
                    if (ny !in 0 until h) continue
                    var open = false
                    for (x in x0..x1) {
                        val j = ny * w + x
                        val ok = !bits[j] && near(px[j], ref, tol)
                        if (ok && !open) stack.addLast(j)
                        open = ok
                    }
                }
            }
        }
        return if (r > l) Mask(w, h, bits, irect(l, t, r, b)) else null
    }

    /** Imagem com [color] dentro da máscara, do tamanho dos limites dela. */
    fun paint(mask: Mask, color: Int): Image {
        val b = mask.bounds
        return imageFromArgb(b.width, b.height, IntArray(b.width * b.height) {
            if (mask.bits[(b.top + it / b.width) * mask.w + b.left + it % b.width]) color else 0
        })
    }

    /** Contorno da máscara, juntando linhas iguais para o caminho ficar pequeno. */
    fun outline(mask: Mask): Path {
        val b = mask.bounds
        val rects = ArrayList<IRect>()
        var open = HashMap<Long, Int>()
        for (y in b.top..b.bottom) {
            val now = HashMap<Long, Int>()
            if (y < b.bottom) {
                var x = b.left
                while (x < b.right) {
                    if (mask.bits[y * mask.w + x]) {
                        val s = x
                        while (x < b.right && mask.bits[y * mask.w + x]) x++
                        val key = (s.toLong() shl 32) or x.toLong()
                        now[key] = open.remove(key) ?: y
                    } else {
                        x++
                    }
                }
            }
            open.forEach { (k, top) -> rects += irect((k ushr 32).toInt(), top, (k and 0xFFFFFFFFL).toInt(), y) }
            open = now
        }
        return Region().use { r ->
            r.setRects(rects.toTypedArray())
            r.getBoundaryPath()
        }
    }

    /** Fundo de cor parecida ligado às bordas vira transparente, com borda levemente suavizada. */
    fun removeBackground(tiles: Tiles, tolerance: Float): Tiles? {
        val w = tiles.width
        val h = tiles.height
        val px = tiles.toImage().use { it.readArgb() }
        val tol = (tolerance * 255).roundToInt()
        // Só parte de bordas parecidas com um dos cantos, para não furar o assunto que toca a borda.
        val corners = listOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1])
        val step = max(1, min(w, h) / 64)
        val seeds = ArrayList<IPoint>()
        for (x in 0 until w step step) {
            seeds += IPoint(x, 0)
            seeds += IPoint(x, h - 1)
        }
        for (y in 0 until h step step) {
            seeds += IPoint(0, y)
            seeds += IPoint(w - 1, y)
        }
        val mask = select(px, w, h, seeds.filter { s -> corners.any { near(px[s.y * w + s.x], it, tol) } }, tolerance, true) ?: return null
        return paint(mask, 0xFF000000.toInt()).use { img ->
            tiles.edit(irect(0, 0, w, h)) { c ->
                c.drawImage(img, mask.bounds.left.toFloat(), mask.bounds.top.toFloat(), Paint().apply {
                    blendMode = BlendMode.DST_OUT
                    imageFilter = ImageFilter.makeBlur(0.7f, 0.7f, FilterTileMode.DECAL, null, null)
                })
            }
        }
    }
}
