package app.dionisio.engine

import java.util.SplittableRandom
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.IRect
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint

/**
 * Apaga objetos refazendo o fundo com pedaços da própria imagem (PatchMatch com votação, do
 * esboço ao detalhe). Roda no computador, sem modelo nem internet. O trecho refeito tem 8 bits.
 */
object Heal {
    private const val R = 3
    private const val AREA = (2 * R + 1) * (2 * R + 1)

    /** Lado máximo da busca completa; acima disso só o resultado é levado aos pixels originais. */
    private const val WORK = 640
    private const val TRUST = 0.95f
    /** Peso da distância: copiar de longe só compensa quando combina muito melhor. */
    private const val FAR = 15_000f
    private const val COARSE = 90
    /** Diferença de cor a partir da qual uma emenda é um contorno de verdade. */
    private const val EDGE = 14f
    /** Até quantos pixels, mais ou menos, a correção de uma emenda se espalha. */
    private const val REACH = 12f

    /** [draw] pinta de branco o que deve sumir. Devolve null quando não sobra imagem para copiar. */
    fun remove(tiles: Tiles, bounds: IRect, draw: (Canvas) -> Unit): Tiles? {
        val grow = 4
        val hole = irect(bounds.left - grow, bounds.top - grow, bounds.right + grow, bounds.bottom + grow).clipTo(tiles.width, tiles.height) ?: return tiles
        val pad = max(72, (max(hole.width, hole.height) * 1.1f).toInt())
        val roi = irect(hole.left - pad, hole.top - pad, hole.right + pad, hole.bottom + pad).clipTo(tiles.width, tiles.height)!!
        val w = roi.width
        val h = roi.height
        if (w <= 2 * R + 1 || h <= 2 * R + 1) return null
        val stroke = Depth.EIGHT.surface(w, h).use { s ->
            s.canvas.translate(-roi.left.toFloat(), -roi.top.toFloat())
            draw(s.canvas)
            s.makeImageSnapshot()
        }
        // Máscara que desbota para fora do traço; a área calculada cobre todo o desbotado.
        val soft = Depth.EIGHT.surface(w, h).use { s ->
            val blur = ImageFilter.makeBlur(0.8f, 0.8f, FilterTileMode.DECAL, ImageFilter.makeDilate(2f, 2f, null, null), null)
            s.canvas.drawImage(stroke, 0f, 0f, Paint().apply { imageFilter = blur })
            s.makeImageSnapshot()
        }
        stroke.close()
        val px = tiles.toImage(roi).use { it.readArgb() }
        val alpha = soft.readArgb()
        val top = Level(w, h)
        for (i in px.indices) {
            top.hole[i] = alpha[i] ushr 24 > 0
            top.solid[i] = px[i] ushr 24 == 255 && !top.hole[i]
            top.rgb[i * 3] = (px[i] shr 16 and 255).toFloat()
            top.rgb[i * 3 + 1] = (px[i] shr 8 and 255).toFloat()
            top.rgb[i * 3 + 2] = (px[i] and 255).toFloat()
        }
        if (top.prepare() == 0 || top.hole.none { it }) {
            soft.close()
            return null
        }
        solve(top)
        blend(top)
        for (i in px.indices) if (top.hole[i]) {
            fun c(k: Int) = top.rgb[i * 3 + k].roundToInt().coerceIn(0, 255)
            px[i] = (255 shl 24) or (c(0) shl 16) or (c(1) shl 8) or c(2)
        }
        return imageFromArgb(w, h, px).use { img ->
            val patch = Depth.EIGHT.surface(w, h).use { s ->
                s.canvas.drawImage(img, 0f, 0f)
                s.canvas.drawImage(soft, 0f, 0f, Paint().apply { blendMode = BlendMode.DST_IN })
                s.makeImageSnapshot()
            }
            soft.close()
            patch.use { p -> tiles.edit(hole) { it.drawImage(p, roi.left.toFloat(), roi.top.toFloat()) } }
        }
    }

    /** Imagem num tamanho da pirâmide. [field] aponta, para cada pixel perto do buraco, o centro do pedaço copiado. */
    private class Level(val w: Int, val h: Int) {
        val rgb = FloatArray(w * h * 3)
        val hole = BooleanArray(w * h)

        /** Pixels que existem de verdade e podem ser copiados. */
        val solid = BooleanArray(w * h)
        val source = BooleanArray(w * h)
        var sources = IntArray(0)

        /** Pixels cujo pedaço toca o buraco. */
        var near = IntArray(0)
        val field = IntArray(w * h) { -1 }

        /** Confiança de cada centro: cai com a distância da borda, para a imagem crescer de fora para dentro. */
        val trust = FloatArray(w * h) { 1f }
        val cost = FloatArray(w * h)

        /** Marca os centros de onde dá para copiar um pedaço inteiro. Devolve quantos são. */
        fun prepare(): Int {
            // Somas acumuladas: conta os pixels de cada pedaço em tempo constante.
            fun sums(counts: (Int) -> Boolean): IntArray {
                val s = IntArray((w + 1) * (h + 1))
                for (y in 0 until h) {
                    var row = 0
                    for (x in 0 until w) {
                        if (counts(y * w + x)) row++
                        s[(y + 1) * (w + 1) + x + 1] = s[y * (w + 1) + x + 1] + row
                    }
                }
                return s
            }
            fun count(s: IntArray, l: Int, t: Int, r: Int, b: Int) = s[b * (w + 1) + r] - s[t * (w + 1) + r] - s[b * (w + 1) + l] + s[t * (w + 1) + l]
            val bad = sums { !solid[it] }
            val holes = sums { hole[it] }
            val src = IntArray(w * h)
            val nr = IntArray(w * h)
            var n = 0
            var m = 0
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (x >= R && y >= R && x < w - R && y < h - R && count(bad, x - R, y - R, x + R + 1, y + R + 1) == 0) {
                    source[i] = true
                    src[n++] = i
                }
                if (count(holes, max(0, x - R), max(0, y - R), min(w, x + R + 1), min(h, y + R + 1)) > 0) nr[m++] = i
            }
            // Distância em xadrez até a borda, em duas passadas.
            val deep = IntArray(w * h) { if (hole[it]) 9999 else 0 }
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (x > 0) deep[i] = min(deep[i], deep[i - 1] + 1)
                if (y > 0) deep[i] = min(deep[i], deep[i - w] + 1)
            }
            for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) {
                val i = y * w + x
                if (x < w - 1) deep[i] = min(deep[i], deep[i + 1] + 1)
                if (y < h - 1) deep[i] = min(deep[i], deep[i + w] + 1)
            }
            for (i in deep.indices) if (deep[i] > 0) trust[i] = TRUST.pow(min(deep[i], 60))
            sources = src.copyOf(n)
            near = nr.copyOf(m)
            return n
        }

        fun half(): Level {
            val o = Level((w + 1) / 2, (h + 1) / 2)
            for (y in 0 until o.h) for (x in 0 until o.w) {
                val i = y * o.w + x
                var n = 0
                var r = 0f
                var g = 0f
                var b = 0f
                var hollow = false
                var whole = true
                for (dy in 0..1) for (dx in 0..1) {
                    val sx = x * 2 + dx
                    val sy = y * 2 + dy
                    if (sx >= w || sy >= h) continue
                    val j = sy * w + sx
                    if (hole[j]) hollow = true
                    if (!solid[j]) {
                        whole = false
                    } else {
                        n++
                        r += rgb[j * 3]
                        g += rgb[j * 3 + 1]
                        b += rgb[j * 3 + 2]
                    }
                }
                o.hole[i] = hollow
                o.solid[i] = whole
                if (n > 0) {
                    o.rgb[i * 3] = r / n
                    o.rgb[i * 3 + 1] = g / n
                    o.rgb[i * 3 + 2] = b / n
                }
            }
            return o
        }
    }

    private fun solve(top: Level) {
        val levels = arrayListOf(top)
        while (true) {
            val l = levels.last()
            if (min(l.w, l.h) < COARSE) break
            val n = l.half()
            // Sem de onde copiar, o nível anterior já é o mais grosso possível.
            if (n.prepare() < 60) break
            levels += n
        }
        val rnd = SplittableRandom(11)
        for (k in levels.indices.reversed()) {
            val l = levels[k]
            val fine = max(l.w, l.h) > WORK
            if (k == levels.lastIndex) {
                peel(l)
                for (i in l.near) if (l.field[i] < 0) l.field[i] = l.sources[rnd.nextInt(l.sources.size)]
            } else {
                raise(levels[k + 1], l, rnd)
                vote(l, true)
            }
            // No tamanho original de fotos grandes basta acertar o que já foi achado.
            val rounds = if (fine) 1 else if (k == levels.lastIndex) 12 else (2 + 2 * (k + 1)).coerceAtMost(8)
            repeat(rounds) {
                if (Thread.interrupted()) throw InterruptedException()
                search(l, if (fine) 1 else 3, if (fine) 8 else max(l.w, l.h), rnd)
                vote(l, false)
            }
        }
    }

    /**
     * Primeiro palpite, no menor tamanho: preenche o buraco em anéis, de fora para dentro. Cada
     * pixel recebe o pedaço que melhor combina com o que já é conhecido em volta dele.
     */
    private fun peel(l: Level) {
        val w = l.w
        val known = BooleanArray(l.hole.size) { !l.hole[it] }
        var left = l.hole.indices.filter { l.hole[it] }
        while (left.isNotEmpty()) {
            val (ring, rest) = left.partition { i ->
                (-1..1).any { dy -> (-1..1).any { dx -> i % w + dx in 0 until w && i / w + dy in 0 until l.h && known[i + dy * w + dx] } }
            }
            if (ring.isEmpty()) break
            ring.parallelStream().forEach { i ->
                var best = Float.MAX_VALUE
                for (s in l.sources) {
                    val d = distance(l, i, s, best, known)
                    if (d < best) {
                        best = d
                        l.field[i] = s
                    }
                }
            }
            ring.forEach { i -> for (b in 0..2) l.rgb[i * 3 + b] = l.rgb[l.field[i] * 3 + b] }
            ring.forEach { known[it] = true }
            left = rest
        }
    }

    /** Leva os apontadores de um nível para o dobro do tamanho. */
    private fun raise(from: Level, to: Level, rnd: SplittableRandom) {
        for (i in to.near) {
            val x = i % to.w
            val y = i / to.w
            val f = from.field[(y / 2) * from.w + x / 2]
            var s = -1
            if (f >= 0) {
                val sx = (f % from.w) * 2 + x % 2
                val sy = (f / from.w) * 2 + y % 2
                if (sx < to.w && sy < to.h) s = sy * to.w + sx
            }
            to.field[i] = if (s >= 0 && to.source[s]) s else to.sources[rnd.nextInt(to.sources.size)]
        }
    }

    /** Diferença entre o pedaço em volta de [i] e o de [s]; para quando passa de [limit]. */
    private fun distance(l: Level, i: Int, s: Int, limit: Float, known: BooleanArray? = null): Float {
        val w = l.w
        val x = i % w
        val y = i / w
        val sx = s % w
        val sy = s / w
        val rgb = l.rgb
        // Copiar de perto mantém a luz e a escala da cena.
        val far = max(abs(x - sx), abs(y - sy)).toFloat() / max(w, l.h)
        var sum = far * far * AREA * FAR
        for (dy in -R..R) {
            if (y + dy < 0 || y + dy >= l.h) continue
            var a = ((y + dy) * w + x - R) * 3
            var b = ((sy + dy) * w + sx - R) * 3
            for (dx in -R..R) {
                if (x + dx in 0 until w && (known == null || known[a / 3])) {
                    val r = rgb[a] - rgb[b]
                    val g = rgb[a + 1] - rgb[b + 1]
                    val c = rgb[a + 2] - rgb[b + 2]
                    sum += r * r + g * g + c * c
                }
                a += 3
                b += 3
            }
            if (sum >= limit) return limit
        }
        return sum
    }

    private fun search(l: Level, passes: Int, reach: Int, rnd: SplittableRandom) {
        val parts = min(Runtime.getRuntime().availableProcessors().coerceIn(1, 12), max(1, l.near.size / 400))
        val seeds = Array(parts) { rnd.split() }
        val w = l.w
        IntStream.range(0, l.near.size).parallel().forEach { k ->
            val i = l.near[k]
            l.cost[i] = distance(l, i, l.field[i], Float.MAX_VALUE)
        }
        repeat(passes) { pass ->
            val forward = pass % 2 == 0
            val step = if (forward) 1 else -1
            // Faixas em paralelo: um vizinho lido no meio da troca só rende um palpite a mais.
            IntStream.range(0, parts).parallel().forEach { part ->
                val a = (l.near.size.toLong() * part / parts).toInt()
                val b = (l.near.size.toLong() * (part + 1) / parts).toInt()
                val r = seeds[part]
                for (n in 0 until b - a) {
                    val i = l.near[if (forward) a + n else b - 1 - n]
                    val x = i % w
                    val y = i / w
                    var best = l.field[i]
                    var cost = l.cost[i]
                    fun attempt(sx: Int, sy: Int) {
                        if (sx < R || sy < R || sx >= w - R || sy >= l.h - R) return
                        val s = sy * w + sx
                        if (s == best || !l.source[s]) return
                        val d = distance(l, i, s, cost)
                        if (d < cost) {
                            cost = d
                            best = s
                        }
                    }
                    if (x - step in 0 until w) l.field[i - step].let { if (it >= 0) attempt(it % w + step, it / w) }
                    if (y - step in 0 until l.h) l.field[i - step * w].let { if (it >= 0) attempt(it % w, it / w + step) }
                    var d = reach
                    while (d >= 1) {
                        val cx = best % w
                        val cy = best / w
                        attempt(cx + r.nextInt(-d, d + 1), cy + r.nextInt(-d, d + 1))
                        d /= 2
                    }
                    l.field[i] = best
                    l.cost[i] = cost
                }
            }
        }
    }

    /** Cada pixel do buraco vira a média do que os pedaços em volta sugerem, pesando os que mais combinam. */
    private fun vote(l: Level, even: Boolean) {
        val w = l.w
        val sigma = if (even) {
            1f
        } else {
            val n = min(l.near.size, 4000)
            val c = FloatArray(n) { l.cost[l.near[(it.toLong() * l.near.size / n).toInt()]] }
            c.sort()
            max(c[(n * 0.6f).toInt()], AREA * 4f)
        }
        val out = FloatArray(l.near.size * 3)
        IntStream.range(0, l.near.size).parallel().forEach { k ->
            val i = l.near[k]
            if (!l.hole[i]) return@forEach
            val x = i % w
            val y = i / w
            var sum = 0f
            var r = 0f
            var g = 0f
            var b = 0f
            for (dy in -R..R) for (dx in -R..R) {
                val qx = x + dx
                val qy = y + dy
                if (qx !in 0 until w || qy !in 0 until l.h) continue
                val q = qy * w + qx
                val s = l.field[q]
                if (s < 0) continue
                val p = (s - dy * w - dx) * 3
                val m = (if (even) 1f else exp(-l.cost[q] / sigma * 2f) + 1e-6f) * l.trust[q]
                sum += m
                r += l.rgb[p] * m
                g += l.rgb[p + 1] * m
                b += l.rgb[p + 2] * m
            }
            out[k * 3] = r / sum
            out[k * 3 + 1] = g / sum
            out[k * 3 + 2] = b / sum
        }
        for (k in l.near.indices) if (l.hole[l.near[k]]) System.arraycopy(out, k * 3, l.rgb, l.near[k] * 3, 3)
    }

    /** Malha da correção de cor: [b] é o quanto cada pixel destoa dos vizinhos, [u] o que somar a ele. */
    private class Grid(val w: Int, val h: Int, val hole: BooleanArray, val b: FloatArray, val fade: Float) {
        val u = FloatArray(w * h * 3)

        fun half(): Grid {
            val o = Grid((w + 1) / 2, (h + 1) / 2, BooleanArray((w + 1) / 2 * ((h + 1) / 2)), FloatArray((w + 1) / 2 * ((h + 1) / 2) * 3), fade * 4)
            for (i in hole.indices) if (hole[i]) {
                val j = i / w / 2 * o.w + i % w / 2
                o.hole[j] = true
                for (c in 0..2) o.b[j * 3 + c] += b[i * 3 + c]
            }
            return o
        }

        fun relax(rounds: Int) = repeat(rounds * 2) { turn ->
            IntStream.range(0, h).parallel().forEach { y ->
                // Tabuleiro de xadrez: as casas de uma cor só leem as da outra.
                var x = (y + turn) % 2
                while (x < w) {
                    val i = y * w + x
                    if (hole[i]) for (c in 0..2) {
                        var n = 0
                        var sum = b[i * 3 + c]
                        if (x > 0) { n++; sum += u[(i - 1) * 3 + c] }
                        if (x < w - 1) { n++; sum += u[(i + 1) * 3 + c] }
                        if (y > 0) { n++; sum += u[(i - w) * 3 + c] }
                        if (y < h - 1) { n++; sum += u[(i + w) * 3 + c] }
                        u[i * 3 + c] += 1.7f * (sum / (n + fade) - u[i * 3 + c])
                    }
                    x += 2
                }
            }
        }
    }

    /**
     * Some com as emendas: onde dois pedaços de tom parecido se encontram, espalha a diferença
     * entre eles. Mudanças fortes de cor são contornos de verdade e ficam como estão.
     */
    private fun blend(l: Level) {
        val w = l.w
        val v = l.rgb
        val b = FloatArray(v.size)
        IntStream.range(0, l.near.size).parallel().forEach { k ->
            val i = l.near[k]
            if (!l.hole[i]) return@forEach
            val x = i % w
            val y = i / w
            for (d in 0..3) {
                val dx = if (d == 0) -1 else if (d == 1) 1 else 0
                val dy = if (d == 2) -1 else if (d == 3) 1 else 0
                if (x + dx !in 0 until w || y + dy !in 0 until l.h) continue
                val j = i + dy * w + dx
                val s = l.field[i]
                val t = l.field[j]
                val gap = FloatArray(3) { c ->
                    var g = v[s * 3 + c] - v[(s + dy * w + dx) * 3 + c]
                    if (l.hole[j] && t >= 0) g = (g + v[(t - dy * w - dx) * 3 + c] - v[t * 3 + c]) / 2
                    g - (v[i * 3 + c] - v[j * 3 + c])
                }
                if (gap.all { abs(it) < EDGE }) for (c in 0..2) b[i * 3 + c] += gap[c]
            }
        }
        val grids = arrayListOf(Grid(w, l.h, l.hole, b, 1f / (REACH * REACH)))
        while (min(grids.last().w, grids.last().h) > 12) grids += grids.last().half()
        for (k in grids.indices.reversed()) {
            val g = grids[k]
            grids.getOrNull(k + 1)?.let { o ->
                for (i in g.hole.indices) if (g.hole[i]) for (c in 0..2) g.u[i * 3 + c] = o.u[(i / g.w / 2 * o.w + i % g.w / 2) * 3 + c]
            }
            g.relax(if (k == grids.lastIndex) 60 else 14)
        }
        for (i in l.near) if (l.hole[i]) for (c in 0..2) v[i * 3 + c] += grids[0].u[i * 3 + c]
    }
}
