package app.dionisio.capture

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Junta as telas de uma página que rola numa imagem comprida. Cada tela nova é encaixada na
 * anterior pela parte que se repete nas duas; o rodapé fixo entra uma vez só, no fim.
 */
class Stitch(private val w: Int, private val h: Int) {
    private class Piece(val rows: IntArray, val shift: Int)

    private lateinit var first: IntArray
    private lateinit var last: IntArray
    private lateinit var lastLum: IntArray
    private val pieces = ArrayList<Piece>()

    /** Linhas iguais no pé de todas as telas: rodapé fixo da página. */
    private var foot = h
    private val footMax = h / 3
    var height = h
        private set

    // A barra de rolagem, à direita, muda sozinha: fica fora da comparação.
    private val cols = IntArray(min(160, max(8, w / 4))) { (w * 0.03f + it * (w * 0.9f) / min(160, max(8, w / 4))).toInt() }

    private fun lum(px: IntArray) = IntArray(h * cols.size) {
        val c = px[it / cols.size * w + cols[it % cols.size]]
        ((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8
    }

    private fun rowDiff(a: IntArray, ya: Int, b: IntArray, yb: Int): Int {
        var s = 0
        val n = cols.size
        for (k in 0 until n) s += abs(a[ya * n + k] - b[yb * n + k])
        return s
    }

    fun start(px: IntArray) {
        first = px
        last = px
        lastLum = lum(px)
    }

    enum class Step { ADDED, SAME, LOST }

    /** [expected]: quanto se espera que a página tenha andado, para desempatar conteúdo repetido. */
    fun add(px: IntArray, expected: Int?): Step {
        val now = lum(px)
        val n = cols.size
        val calm = n * 3
        if ((0 until h).count { rowDiff(lastLum, it, now, it) > calm } <= h / 200) return Step.SAME
        var top = 0
        while (top < h / 2 && rowDiff(lastLum, top, now, top) <= calm) top++
        var bottom = 0
        while (bottom < footMax && rowDiff(lastLum, h - 1 - bottom, now, h - 1 - bottom) <= calm) bottom++
        // Linhas com desenho valem mais do que fundo liso, que combina com qualquer posição.
        val weight = IntArray(h) { y ->
            var s = 0
            for (k in 1 until n) s += abs(now[y * n + k] - now[y * n + k - 1])
            if (s > n) 12 else 1
        }
        val end = h - bottom
        val overlap = max(16, h / 14)
        var best = -1
        var bestScore = Double.MAX_VALUE
        for (d in 1..(end - top - overlap)) {
            var sum = 0L
            var total = 0L
            for (y in top until end - d) {
                // Diferença limitada: um anúncio animado não derruba um encaixe bom.
                sum += min(rowDiff(lastLum, y + d, now, y), n * 40).toLong() * weight[y]
                total += weight[y]
            }
            var score = sum.toDouble() / (total * n)
            if (expected != null) score += abs(d - expected).toDouble() / h * 0.6
            if (score < bestScore) {
                bestScore = score
                best = d
            }
        }
        if (best < 0 || bestScore > 7) return Step.LOST
        foot = min(foot, bottom)
        val keep = min(h, best + footMax)
        pieces += Piece(px.copyOfRange((h - keep) * w, h * w), best)
        height += best
        last = px
        lastLum = now
        return Step.ADDED
    }

    val shift: Int get() = pieces.lastOrNull()?.shift ?: 0

    fun result(): IntArray {
        if (pieces.isEmpty()) return first
        val f = min(foot, footMax)
        val out = IntArray(w * height)
        System.arraycopy(first, 0, out, 0, (h - f) * w)
        var at = h - f
        for (p in pieces) {
            val rows = p.rows.size / w
            System.arraycopy(p.rows, (rows - f - p.shift) * w, out, at * w, p.shift * w)
            at += p.shift
        }
        System.arraycopy(last, (h - f) * w, out, at * w, f * w)
        return out
    }

    companion object {
        /**
         * Rola e junta até a página acabar, [stopped] ou [maxHeight]. [grab] devolve a tela já
         * parada. Devolve a altura e os pixels; [onLost] avisa que uma tela não encaixou.
         */
        fun run(w: Int, h: Int, maxHeight: Int, grab: () -> IntArray, scroll: (Int) -> Unit, stopped: () -> Boolean, onLost: () -> Unit = {}): Pair<Int, IntArray> {
            val s = Stitch(w, h)
            s.start(grab())
            var notches = 2
            var perNotch = 0f
            var still = 0
            while (still < 2 && s.height < maxHeight && !stopped()) {
                scroll(notches)
                val px = grab()
                // Com a página travada na rolagem anterior, espera-se o mesmo avanço por clique da roda.
                when (s.add(px, if (perNotch > 0) (perNotch * notches).roundToInt() else null)) {
                    Step.SAME -> still++
                    Step.LOST -> {
                        onLost()
                        break
                    }
                    Step.ADDED -> {
                        still = 0
                        perNotch = max(perNotch, s.shift / notches.toFloat())
                        notches = (h * 0.55f / perNotch).toInt().coerceIn(1, 12)
                    }
                }
            }
            return s.height to s.result()
        }
    }
}
