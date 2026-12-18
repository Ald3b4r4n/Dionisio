package app.dionisio.docs

import kotlin.math.max
import kotlin.math.min

/** Papéis em milímetros (retrato). */
enum class Paper(val label: String, val w: Float, val h: Float) {
    A4("A4", 210f, 297f),
    A3("A3", 297f, 420f),
    A5("A5", 148f, 210f),
    LETTER("Carta", 215.9f, 279.4f),
    LEGAL("Ofício (Legal)", 215.9f, 355.6f),
    PHOTO_10X15("Foto 10 × 15 cm", 100f, 150f),
    PHOTO_13X18("Foto 13 × 18 cm", 130f, 180f),
    IMAGE("Do tamanho da imagem", 0f, 0f),
}

enum class Orientation(val label: String) { AUTO("Automática"), PORTRAIT("Retrato"), LANDSCAPE("Paisagem") }

enum class Scaling(val label: String) {
    FIT("Ajustar à página"),
    FILL("Preencher a página"),
    ORIGINAL("Tamanho real (pelo DPI)"),
    PERCENT("Porcentagem"),
    POSTER("Pôster em várias folhas"),
}

data class PageSetup(
    val paper: Paper = Paper.A4,
    val orientation: Orientation = Orientation.AUTO,
    val marginMm: Float = 10f,
    val scaling: Scaling = Scaling.FIT,
    val percent: Int = 100,
    val posterCols: Int = 2,
    val posterRows: Int = 2,
    val center: Boolean = true,
)

class RectF(val x: Float, val y: Float, val w: Float, val h: Float)

/** Trecho da imagem ([src], em pixels) e onde ele cai na página ([dst], em pontos de 1/72"). */
class Slice(val src: RectF, val dst: RectF)

class Page(val width: Float, val height: Float, val margin: Float, val slice: Slice)

/** Mesma diagramação para impressão, PDF e prévia: o que se vê é o que sai. */
object PageLayout {
    private const val PT_PER_MM = 72f / 25.4f

    fun pages(setup: PageSetup, imgW: Int, imgH: Int, dpi: Float): List<Page> {
        val iw = imgW.toFloat()
        val ih = imgH.toFloat()
        val full = RectF(0f, 0f, iw, ih)
        if (setup.paper == Paper.IMAGE) {
            val m = setup.marginMm * PT_PER_MM
            val k = 72f / dpi
            return listOf(Page(iw * k + 2 * m, ih * k + 2 * m, m, Slice(full, RectF(m, m, iw * k, ih * k))))
        }
        val landscape = when (setup.orientation) {
            Orientation.AUTO -> if (setup.scaling == Scaling.POSTER) iw * setup.posterRows > ih * setup.posterCols else iw > ih
            Orientation.LANDSCAPE -> true
            Orientation.PORTRAIT -> false
        }
        val pw = (if (landscape) setup.paper.h else setup.paper.w) * PT_PER_MM
        val ph = (if (landscape) setup.paper.w else setup.paper.h) * PT_PER_MM
        val m = (setup.marginMm * PT_PER_MM).coerceIn(0f, min(pw, ph) * 0.4f)
        val aw = pw - 2 * m
        val ah = ph - 2 * m

        if (setup.scaling == Scaling.POSTER) {
            val cols = setup.posterCols.coerceIn(1, 10)
            val rows = setup.posterRows.coerceIn(1, 10)
            val k = min(aw * cols / iw, ah * rows / ih)
            val ox = if (setup.center) (aw * cols - iw * k) / 2 else 0f
            val oy = if (setup.center) (ah * rows - ih * k) / 2 else 0f
            val out = ArrayList<Page>()
            for (r in 0 until rows) for (c in 0 until cols) {
                clip(full, ox - c * aw, oy - r * ah, k, aw, ah, m)?.let { out += Page(pw, ph, m, it) }
            }
            return out
        }
        val k = when (setup.scaling) {
            Scaling.FIT -> min(aw / iw, ah / ih)
            Scaling.FILL -> max(aw / iw, ah / ih)
            Scaling.PERCENT -> 72f / dpi * setup.percent.coerceIn(1, 2000) / 100f
            else -> 72f / dpi
        }
        val ox = if (setup.center || setup.scaling == Scaling.FILL) (aw - iw * k) / 2 else 0f
        val oy = if (setup.center || setup.scaling == Scaling.FILL) (ah - ih * k) / 2 else 0f
        return listOf(Page(pw, ph, m, clip(full, ox, oy, k, aw, ah, m)!!))
    }

    /** Parte visível da imagem colocada em ([ox], [oy]) com escala [k] dentro da área útil. */
    private fun clip(img: RectF, ox: Float, oy: Float, k: Float, aw: Float, ah: Float, m: Float): Slice? {
        val l = max(0f, ox)
        val t = max(0f, oy)
        val r = min(aw, ox + img.w * k)
        val b = min(ah, oy + img.h * k)
        if (r - l < 0.5f || b - t < 0.5f) return null
        return Slice(RectF((l - ox) / k, (t - oy) / k, (r - l) / k, (b - t) / k), RectF(m + l, m + t, r - l, b - t))
    }
}
