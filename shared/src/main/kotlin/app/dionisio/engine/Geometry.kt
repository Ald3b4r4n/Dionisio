package app.dionisio.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.IPoint
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Path
import org.jetbrains.skia.Point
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

    /** [text] leva o texto editável junto; null = a camada de texto passa a ser só desenho. */
    private fun DocState.mapLayers(w: Int, h: Int, text: (TextBlock) -> TextBlock? = { null }, f: (Layer) -> Layer) = copy(
        width = w, height = h,
        layers = layers.map { l ->
            if (l.tune != null && !l.tune.masked) l.copy(tiles = Tiles.empty(w, h, l.tiles.depth)) else f(l).copy(text = l.text?.let(text))
        },
    )

    private fun Layer.blank(w: Int, h: Int, fill: Int) =
        if (background) Tiles.filled(w, h, tiles.depth, fill) else Tiles.empty(w, h, tiles.depth)

    fun resize(s: DocState, w: Int, h: Int, q: Resample): DocState = s.mapLayers(w, h, { t ->
        val kx = w / s.width.toFloat()
        val ky = h / s.height.toFloat()
        // Esticado só num sentido, o texto não tem mais uma fonte que o represente.
        if (abs(kx / ky - 1) < 0.02f) t.scaled(kx) else null
    }) { l ->
        l.tiles.toImage().use { src -> scale(src, w, h, q, l.tiles.depth).use { l.copy(tiles = Tiles.of(it, l.tiles.depth)) } }
    }

    /** Muda o tamanho da tela mantendo o conteúdo em ([dx], [dy]). Área nova do fundo recebe [fill]. */
    fun canvas(s: DocState, w: Int, h: Int, dx: Int, dy: Int, fill: Int): DocState = s.mapLayers(w, h, { it.moved(dx.toFloat(), dy.toFloat()) }) { l ->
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
        return s.mapLayers(c.width, c.height, { it.moved(-c.left.toFloat(), -c.top.toFloat()) }) { l -> l.tiles.toImage(c).use { l.copy(tiles = Tiles.of(it, l.tiles.depth)) } }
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

    /**
     * Leva o quadrilátero [quad] (cantos em ordem: superior esquerdo, superior direito, inferior
     * direito, inferior esquerdo) para um retângulo de [w] × [h], corrigindo a perspectiva.
     */
    fun straighten(s: DocState, quad: List<Point>, w: Int, h: Int): DocState {
        val m = perspective(quad, w.toFloat(), h.toFloat())
        return s.mapLayers(w, h) { l ->
            l.tiles.toImage().use { src ->
                l.copy(tiles = Tiles.empty(w, h, l.tiles.depth).edit(irect(0, 0, w, h)) { c ->
                    c.concat(m)
                    c.drawImageRect(src, 0f, 0f, src.width.toFloat(), src.height.toFloat(), 0f, 0f, src.width.toFloat(), src.height.toFloat(), CATMULL, Paint(), true)
                })
            }
        }
    }

    /** Medidas da folha vista de frente, na foto de [pw] × [ph]: proporção real e resolução parecida com a da foto. */
    fun sheetSize(quad: List<Point>, pw: Int, ph: Int): Pair<Int, Int> {
        fun side(a: Int, b: Int) = hypot(quad[a].x - quad[b].x, quad[a].y - quad[b].y)
        var w = (side(0, 1) + side(3, 2)) / 2
        var h = (side(0, 3) + side(1, 2)) / 2
        var r = sheetRatio(quad, pw, ph) ?: (w / h)
        // Cantos marcados à mão têm folga: perto de um papel conhecido, é ele.
        for (paper in listOf(210f / 297, 297f / 210)) if (abs(r / paper - 1) < 0.045f) r = paper
        if (w >= h * r) h = w / r else w = h * r
        val k = min(1f, MAX_SIDE / max(w, h))
        return (w * k).roundToInt().coerceAtLeast(1) to (h * k).roundToInt().coerceAtLeast(1)
    }

    /**
     * Largura dividida pela altura de um retângulo fotografado de lado, pela geometria da câmera
     * (Zhang e He, 2003), supondo que o centro da foto é o centro da lente.
     */
    private fun sheetRatio(quad: List<Point>, pw: Int, ph: Int): Float? {
        fun v(i: Int) = doubleArrayOf(quad[i].x - pw / 2.0, quad[i].y - ph / 2.0, 1.0)
        fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
        fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
        val tl = v(0)
        val tr = v(1)
        val br = v(2)
        val bl = v(3)
        val diagonal = cross(tl, br)
        val k2 = dot(diagonal, bl) / dot(cross(tr, br), bl)
        val k3 = dot(diagonal, tr) / dot(cross(bl, br), tr)
        val a = DoubleArray(3) { k2 * tr[it] - tl[it] }
        val b = DoubleArray(3) { k3 * bl[it] - tl[it] }
        val long = max(pw, ph).toDouble()
        // Inclinada num só sentido, a foto não revela a lente: vale a de um celular comum.
        val f = -(a[0] * b[0] + a[1] * b[1]) / (a[2] * b[2])
        val f2 = if (f.isFinite() && f > (long * 0.45).pow(2) && f < (long * 3).pow(2)) f else (long * 0.75).pow(2)
        fun size(n: DoubleArray) = sqrt((n[0] * n[0] + n[1] * n[1]) / f2 + n[2] * n[2])
        return (size(a) / size(b)).toFloat().takeIf { it.isFinite() && it in 0.05f..20f }
    }

    /** Os quatro cantos formam uma folha possível (convexa, sem lado nulo)? */
    fun isSheet(quad: List<Point>): Boolean = (0..3).all { i ->
        val a = quad[i]
        val b = quad[(i + 1) % 4]
        val c = quad[(i + 2) % 4]
        (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x) > 1f
    }

    /** Homografia do quadrilátero para o retângulo, pelo sistema linear de oito incógnitas. */
    internal fun perspective(q: List<Point>, w: Float, h: Float): Matrix33 {
        val to = listOf(Point(0f, 0f), Point(w, 0f), Point(w, h), Point(0f, h))
        val a = Array(8) { DoubleArray(9) }
        for (i in 0..3) {
            val x = q[i].x.toDouble()
            val y = q[i].y.toDouble()
            val u = to[i].x.toDouble()
            val v = to[i].y.toDouble()
            a[i * 2] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
            a[i * 2 + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
        }
        for (c in 0..7) {
            val p = (c..7).maxByOrNull { abs(a[it][c]) }!!
            a[c] = a[p].also { a[p] = a[c] }
            for (r in 0..7) if (r != c) {
                val k = a[r][c] / a[c][c]
                for (j in c..8) a[r][j] -= k * a[c][j]
            }
        }
        val k = FloatArray(8) { (a[it][8] / a[it][it]).toFloat() }
        return Matrix33(k[0], k[1], k[2], k[3], k[4], k[5], k[6], k[7], 1f)
    }

    /** Procura uma folha clara sobre fundo mais escuro. Devolve os quatro cantos, ou null se nada convence. */
    fun findSheet(s: DocState): List<Point>? {
        val k = min(1f, 320f / max(s.width, s.height))
        val w = max(1, (s.width * k).roundToInt())
        val h = max(1, (s.height * k).roundToInt())
        if (w < 24 || h < 24) return null
        val px = Depth.EIGHT.surface(w, h).use { f ->
            f.canvas.clear(0xFFFFFFFF.toInt())
            f.canvas.saveLayer(null, null)
            f.canvas.scale(k, k)
            s.draw(f.canvas, SMOOTH)
            f.canvas.restore()
            f.makeImageSnapshot().use { it.readArgb() }
        }
        val lum = IntArray(w * h) { (px[it].let { c -> (c shr 16 and 255) * 54 + (c shr 8 and 255) * 183 + (c and 255) * 19 }) shr 8 }
        // Limiar de Otsu: separa papel e fundo pelo maior contraste entre os dois grupos.
        val hist = IntArray(256).also { b -> lum.forEach { b[it]++ } }
        val total = lum.size.toDouble()
        val sum = hist.indices.sumOf { it * hist[it].toDouble() }
        var cut = 127
        var best = 0.0
        var n0 = 0.0
        var s0 = 0.0
        for (i in 0..254) {
            n0 += hist[i]
            s0 += i * hist[i].toDouble()
            if (n0 == 0.0 || n0 == total) continue
            val d = s0 / n0 - (sum - s0) / (total - n0)
            val v = n0 * (total - n0) * d * d
            if (v > best) {
                best = v
                cut = i
            }
        }
        val seen = BooleanArray(w * h)
        var sheet = IntArray(0)
        val stack = IntArray(w * h)
        for (start in lum.indices) {
            if (seen[start] || lum[start] <= cut) continue
            var top = 0
            val found = ArrayList<Int>()
            stack[top++] = start
            seen[start] = true
            while (top > 0) {
                val i = stack[--top]
                found += i
                val x = i % w
                fun go(j: Int) {
                    if (!seen[j] && lum[j] > cut) {
                        seen[j] = true
                        stack[top++] = j
                    }
                }
                if (x > 0) go(i - 1)
                if (x < w - 1) go(i + 1)
                if (i >= w) go(i - w)
                if (i < w * (h - 1)) go(i + w)
            }
            if (found.size > sheet.size) sheet = found.toIntArray()
        }
        if (sheet.size < w * h * 0.12) return null
        fun corner(f: (Int, Int) -> Int) = sheet.maxByOrNull { f(it % w, it / w) }!!.let { it % w to it / w }
        val c = listOf(corner { x, y -> -x - y }, corner { x, y -> x - y }, corner { x, y -> x + y }, corner { x, y -> y - x })
        val quad = c.mapIndexed { i, (x, y) -> Point((if (i == 1 || i == 2) x + 1 else x) / k, (if (i >= 2) y + 1 else y) / k) }.map { Point(it.x.coerceAtMost(s.width.toFloat()), it.y.coerceAtMost(s.height.toFloat())) }
        if (!isSheet(quad)) return null
        val area = (0..3).sumOf { i -> quad[i].let { a -> quad[(i + 1) % 4].let { b -> (a.x * b.y - b.x * a.y).toDouble() } } } / 2 * k * k
        // A mancha precisa preencher o quadrilátero, e ele não pode ser a própria foto inteira.
        if (sheet.size / area !in 0.8..1.15 || area >= w * h * 0.97) return null
        return refined(quad.map { Point(it.x * k, it.y * k) }, lum, w, h, cut).map { Point((it.x / k).coerceIn(0f, s.width.toFloat()), (it.y / k).coerceIn(0f, s.height.toFloat())) }.takeIf { isSheet(it) } ?: quad
    }

    /** Acerta os cantos: ajusta uma reta a cada borda do papel e cruza as retas vizinhas. */
    private fun refined(quad: List<Point>, lum: IntArray, w: Int, h: Int, cut: Int): List<Point> {
        fun light(x: Float, y: Float): Float {
            val fx = (x - 0.5f).coerceIn(0f, w - 1.001f)
            val fy = (y - 0.5f).coerceIn(0f, h - 1.001f)
            val i = fy.toInt() * w + fx.toInt()
            val u = fx - fx.toInt()
            val v = fy - fy.toInt()
            return (lum[i] * (1 - u) + lum[i + 1] * u) * (1 - v) + (lum[i + w] * (1 - u) + lum[i + w + 1] * u) * v
        }
        // Cada reta: ponto e direção.
        val lines = (0..3).map { e ->
            val a = quad[e]
            val b = quad[(e + 1) % 4]
            val len = hypot(b.x - a.x, b.y - a.y)
            val nx = (b.y - a.y) / len
            val ny = -(b.x - a.x) / len
            var pts = (0..40).mapNotNull { n ->
                val t = 0.1f + 0.02f * n
                val x = a.x + (b.x - a.x) * t
                val y = a.y + (b.y - a.y) * t
                // De fora para dentro, até a luz passar do limiar.
                (0..48).firstOrNull { light(x + nx * (6 - it / 4f), y + ny * (6 - it / 4f)) > cut }?.takeIf { it > 0 }?.let { Point(x + nx * (6 - it / 4f), y + ny * (6 - it / 4f)) }
            }
            if (pts.size < 24) return quad
            var line = FloatArray(4)
            repeat(3) {
                val mx = pts.map { it.x }.average()
                val my = pts.map { it.y }.average()
                val angle = kotlin.math.atan2(2 * pts.sumOf { (it.x - mx) * (it.y - my) }, pts.sumOf { (it.x - mx) * (it.x - mx) - (it.y - my) * (it.y - my) }) / 2
                line = floatArrayOf(mx.toFloat(), my.toFloat(), cos(angle).toFloat(), sin(angle).toFloat())
                fun off(p: Point) = abs((p.x - line[0]) * line[3] - (p.y - line[1]) * line[2])
                val limit = max(0.5f, pts.map(::off).sorted()[pts.size / 2] * 2.5f)
                pts = pts.filter { off(it) <= limit }
            }
            line
        }
        return (0..3).map { i ->
            val p = lines[(i + 3) % 4]
            val q = lines[i]
            val d = p[2] * q[3] - p[3] * q[2]
            if (abs(d) < 0.2f) return quad
            val t = ((q[0] - p[0]) * q[3] - (q[1] - p[1]) * q[2]) / d
            Point(p[0] + p[2] * t, p[1] + p[3] * t).takeIf { hypot(it.x - quad[i].x, it.y - quad[i].y) < 9f } ?: return quad
        }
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
