package app.dionisio.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.Image
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.PathEffect
import org.jetbrains.skia.PathOp
import org.jetbrains.skia.Point
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Shader

enum class ShapeKind(val label: String, val isLine: Boolean = false) {
    LINE("Linha", true),
    ARROW_LINE("Seta", true),
    CURVE("Curva", true),
    OVAL("Elipse"),
    RECT("Retângulo"),
    ROUND_RECT("Retângulo arredondado"),
    POLYGON("Polígono"),
    TRIANGLE("Triângulo"),
    RIGHT_TRIANGLE("Triângulo retângulo"),
    DIAMOND("Losango"),
    PENTAGON("Pentágono"),
    HEXAGON("Hexágono"),
    ARROW_RIGHT("Seta para a direita"),
    ARROW_LEFT("Seta para a esquerda"),
    ARROW_UP("Seta para cima"),
    ARROW_DOWN("Seta para baixo"),
    STAR_4("Estrela de quatro pontas"),
    STAR_5("Estrela de cinco pontas"),
    STAR_6("Estrela de seis pontas"),
    CALLOUT_ROUND("Balão arredondado"),
    CALLOUT_OVAL("Balão oval"),
    CALLOUT_CLOUD("Balão de pensamento"),
    HEART("Coração"),
    LIGHTNING("Raio"),
    CHECK("Visto"),
}

enum class StrokeKind(val label: String) { NONE("Sem contorno"), SOLID("Contínuo"), DASHED("Tracejado"), DOTTED("Pontilhado") }
enum class FillKind(val label: String) { NONE("Sem preenchimento"), SOLID("Sólido"), GRADIENT("Degradê") }

data class ShapeStyle(
    val stroke: StrokeKind = StrokeKind.SOLID,
    val fill: FillKind = FillKind.NONE,
    val width: Float = 5f,
    val strokeColor: Int = 0xFF000000.toInt(),
    val fillColor: Int = 0xFFFFFFFF.toInt(),
    val opacity: Float = 1f,
) {
    fun strokePaint() = Paint().apply {
        isAntiAlias = true
        mode = PaintMode.STROKE
        strokeWidth = width
        color = strokeColor.scaleAlpha(opacity)
        strokeJoin = PaintStrokeJoin.ROUND
        strokeCap = if (stroke == StrokeKind.DASHED) PaintStrokeCap.BUTT else PaintStrokeCap.ROUND
        pathEffect = when (stroke) {
            StrokeKind.DASHED -> PathEffect.makeDash(floatArrayOf(width * 3f + 2f, width * 2f + 2f), 0f)
            StrokeKind.DOTTED -> PathEffect.makeDash(floatArrayOf(0.01f, width * 2.2f), 0f)
            else -> null
        }
    }
}

fun Int.scaleAlpha(f: Float): Int {
    val a = ((this ushr 24) * f).toInt().coerceIn(0, 255)
    return (a shl 24) or (this and 0xFFFFFF)
}

private fun unit(r: Rect, vararg xy: Float): Array<Point> =
    Array(xy.size / 2) { Point(r.left + xy[it * 2] * r.width, r.top + xy[it * 2 + 1] * r.height) }

private fun poly(r: Rect, vararg xy: Float): Path = PathBuilder().addPoly(unit(r, *xy), true).detach()

private fun regular(r: Rect, n: Int, inner: Float? = null): Path {
    val count = if (inner == null) n else n * 2
    val raw = Array(count) { i ->
        val a = -PI / 2 + 2 * PI * i / count
        val k = if (inner != null && i % 2 == 1) inner else 1f
        Point((cos(a) * k).toFloat(), (sin(a) * k).toFloat())
    }
    // Encosta a figura nas quatro bordas do retângulo desenhado.
    val l = raw.minOf { it.x }
    val t = raw.minOf { it.y }
    val w = raw.maxOf { it.x } - l
    val h = raw.maxOf { it.y } - t
    return PathBuilder().addPoly(Array(count) { Point(r.left + (raw[it].x - l) / w * r.width, r.top + (raw[it].y - t) / h * r.height) }, true).detach()
}

/** Contorno da forma ocupando [r]. Linhas, curvas e polígonos têm objeto próprio. */
fun ShapeKind.path(r: Rect): Path = when (this) {
    ShapeKind.OVAL -> Path.Oval(r)
    ShapeKind.ROUND_RECT -> (min(r.width, r.height) * 0.18f).let { Path.RRect(RRect.makeXYWH(r.left, r.top, r.width, r.height, it)) }
    ShapeKind.TRIANGLE -> poly(r, 0.5f, 0f, 1f, 1f, 0f, 1f)
    ShapeKind.RIGHT_TRIANGLE -> poly(r, 0f, 0f, 1f, 1f, 0f, 1f)
    ShapeKind.DIAMOND -> poly(r, 0.5f, 0f, 1f, 0.5f, 0.5f, 1f, 0f, 0.5f)
    ShapeKind.PENTAGON -> regular(r, 5)
    ShapeKind.HEXAGON -> poly(r, 0.25f, 0f, 0.75f, 0f, 1f, 0.5f, 0.75f, 1f, 0.25f, 1f, 0f, 0.5f)
    ShapeKind.ARROW_RIGHT -> poly(r, 0f, 0.25f, 0.5f, 0.25f, 0.5f, 0f, 1f, 0.5f, 0.5f, 1f, 0.5f, 0.75f, 0f, 0.75f)
    ShapeKind.ARROW_LEFT -> poly(r, 1f, 0.25f, 0.5f, 0.25f, 0.5f, 0f, 0f, 0.5f, 0.5f, 1f, 0.5f, 0.75f, 1f, 0.75f)
    ShapeKind.ARROW_UP -> poly(r, 0.25f, 1f, 0.25f, 0.5f, 0f, 0.5f, 0.5f, 0f, 1f, 0.5f, 0.75f, 0.5f, 0.75f, 1f)
    ShapeKind.ARROW_DOWN -> poly(r, 0.25f, 0f, 0.25f, 0.5f, 0f, 0.5f, 0.5f, 1f, 1f, 0.5f, 0.75f, 0.5f, 0.75f, 0f)
    ShapeKind.STAR_4 -> regular(r, 4, 0.38f)
    ShapeKind.STAR_5 -> regular(r, 5, 0.40f)
    ShapeKind.STAR_6 -> regular(r, 6, 0.58f)
    ShapeKind.CALLOUT_ROUND -> {
        val body = Rect(r.left, r.top, r.right, r.top + r.height * 0.78f)
        val rr = Path.RRect(RRect.makeXYWH(body.left, body.top, body.width, body.height, min(body.width, body.height) * 0.2f))
        Path.makeCombining(rr, poly(r, 0.2f, 0.7f, 0.42f, 0.7f, 0.22f, 1f), PathOp.UNION) ?: rr
    }
    ShapeKind.CALLOUT_OVAL -> {
        val oval = Path.Oval(Rect(r.left, r.top, r.right, r.top + r.height * 0.82f))
        Path.makeCombining(oval, poly(r, 0.2f, 0.62f, 0.45f, 0.74f, 0.18f, 1f), PathOp.UNION) ?: oval
    }
    ShapeKind.CALLOUT_CLOUD -> {
        var cloud: Path = Path.Oval(Rect(r.left + r.width * 0.15f, r.top + r.height * 0.15f, r.left + r.width * 0.85f, r.top + r.height * 0.65f))
        val puffs = floatArrayOf(0.22f, 0.26f, 0.19f, 0.45f, 0.17f, 0.20f, 0.68f, 0.20f, 0.19f, 0.83f, 0.38f, 0.17f, 0.72f, 0.56f, 0.19f, 0.45f, 0.60f, 0.20f, 0.20f, 0.50f, 0.19f)
        for (i in puffs.indices step 3) {
            val c = Rect(r.left + (puffs[i] - puffs[i + 2]) * r.width, r.top + (puffs[i + 1] - puffs[i + 2] * 0.9f).coerceAtLeast(0f) * r.height, r.left + (puffs[i] + puffs[i + 2]) * r.width, r.top + (puffs[i + 1] + puffs[i + 2] * 0.9f) * r.height)
            cloud = Path.makeCombining(cloud, Path.Oval(c), PathOp.UNION) ?: cloud
        }
        PathBuilder(cloud)
            .addOval(Rect(r.left + r.width * 0.20f, r.top + r.height * 0.79f, r.left + r.width * 0.33f, r.top + r.height * 0.90f))
            .addOval(Rect(r.left + r.width * 0.10f, r.top + r.height * 0.92f, r.left + r.width * 0.18f, r.bottom)).detach()
    }
    ShapeKind.HEART -> {
        fun x(v: Float) = r.left + v * r.width
        fun y(v: Float) = r.top + v * r.height
        PathBuilder().moveTo(x(0.5f), y(1f))
            .cubicTo(x(0.2f), y(0.75f), x(0f), y(0.55f), x(0f), y(0.28f))
            .cubicTo(x(0f), y(0.08f), x(0.14f), y(0f), x(0.26f), y(0f))
            .cubicTo(x(0.38f), y(0f), x(0.46f), y(0.08f), x(0.5f), y(0.2f))
            .cubicTo(x(0.54f), y(0.08f), x(0.62f), y(0f), x(0.74f), y(0f))
            .cubicTo(x(0.86f), y(0f), x(1f), y(0.08f), x(1f), y(0.28f))
            .cubicTo(x(1f), y(0.55f), x(0.8f), y(0.75f), x(0.5f), y(1f)).closePath().detach()
    }
    ShapeKind.LIGHTNING -> poly(r, 0.39f, 0f, 0.6f, 0.28f, 0.52f, 0.31f, 0.77f, 0.55f, 0.68f, 0.59f, 1f, 1f, 0.46f, 0.7f, 0.56f, 0.65f, 0.23f, 0.46f, 0.35f, 0.39f, 0f, 0.18f)
    ShapeKind.CHECK -> poly(r, 0f, 0.55f, 0.14f, 0.4f, 0.36f, 0.66f, 0.84f, 0f, 1f, 0.12f, 0.38f, 1f)
    else -> Path.Rect(r)
}

/** Objeto ainda solto sobre a camada: pode ser movido, redimensionado e girado antes de fixar. */
sealed interface Floating {
    val bounds: Rect
    fun draw(canvas: Canvas)
    fun moved(dx: Float, dy: Float): Floating
}

/** Objeto com caixa de transformação (centro, tamanho, ângulo, espelhamento). */
data class Box(val cx: Float, val cy: Float, val w: Float, val h: Float, val angle: Float = 0f, val flipX: Boolean = false, val flipY: Boolean = false) {
    val local: Rect get() = Rect(-w / 2, -h / 2, w / 2, h / 2)

    fun toDoc(x: Float, y: Float): Point {
        val a = Math.toRadians(angle.toDouble())
        return Point((cx + x * cos(a) - y * sin(a)).toFloat(), (cy + x * sin(a) + y * cos(a)).toFloat())
    }

    fun toLocal(x: Float, y: Float): Point {
        val a = Math.toRadians(-angle.toDouble())
        val dx = x - cx
        val dy = y - cy
        return Point((dx * cos(a) - dy * sin(a)).toFloat(), (dx * sin(a) + dy * cos(a)).toFloat())
    }

    fun contains(x: Float, y: Float): Boolean = toLocal(x, y).let { abs(it.x) <= w / 2 && abs(it.y) <= h / 2 }

    val bounds: Rect
        get() {
            val p = listOf(toDoc(-w / 2, -h / 2), toDoc(w / 2, -h / 2), toDoc(w / 2, h / 2), toDoc(-w / 2, h / 2))
            return Rect(p.minOf { it.x }, p.minOf { it.y }, p.maxOf { it.x }, p.maxOf { it.y })
        }

    fun apply(c: Canvas) {
        c.translate(cx, cy)
        if (angle != 0f) c.rotate(angle)
        if (flipX || flipY) c.scale(if (flipX) -1f else 1f, if (flipY) -1f else 1f)
    }

    /**
     * Arrasta a alça ([hx], [hy] em -1..1) até o ponto do documento, mantendo a borda oposta parada.
     */
    fun resized(hx: Int, hy: Int, px: Float, py: Float, keepRatio: Boolean, fromCenter: Boolean): Box {
        val p = toLocal(px, py)
        var nw = if (hx == 0) w else max(1f, if (fromCenter) abs(p.x) * 2 else p.x * hx + w / 2)
        var nh = if (hy == 0) h else max(1f, if (fromCenter) abs(p.y) * 2 else p.y * hy + h / 2)
        if (keepRatio && hx != 0 && hy != 0) {
            val k = max(nw / w, nh / h)
            nw = w * k
            nh = h * k
        }
        if (fromCenter) return copy(w = nw, h = nh)
        val c = toDoc(hx * (nw - w) / 2, hy * (nh - h) / 2)
        return copy(cx = c.x, cy = c.y, w = nw, h = nh)
    }

    companion object {
        fun of(r: Rect) = Box((r.left + r.right) / 2, (r.top + r.bottom) / 2, r.width, r.height)
    }
}

sealed interface Boxed : Floating {
    val box: Box
    fun withBox(b: Box): Boxed
    override fun moved(dx: Float, dy: Float): Floating = withBox(box.copy(cx = box.cx + dx, cy = box.cy + dy))
}

/** Recorte, colagem, texto rasterizado ou imagem inserida. */
data class ImageObject(val image: Image, override val box: Box) : Boxed {
    override val bounds: Rect get() = box.bounds
    override fun withBox(b: Box) = copy(box = b)

    /** Sem escala nem giro os pixels são copiados exatamente, sem interpolação. */
    private val exact: Boolean
        get() = box.angle % 90f == 0f && abs(box.w - image.width) < 0.01f && abs(box.h - image.height) < 0.01f

    override fun draw(canvas: Canvas) {
        canvas.save()
        box.apply(canvas)
        val p = Paint().apply { isAntiAlias = !exact }
        canvas.drawImageRect(
            image, 0f, 0f, image.width.toFloat(), image.height.toFloat(),
            -box.w / 2, -box.h / 2, box.w / 2, box.h / 2, if (exact) NEAREST else SMOOTH, p, true,
        )
        canvas.restore()
    }
}

data class ShapeObject(val kind: ShapeKind, val style: ShapeStyle, override val box: Box, val polygon: List<Point>? = null) : Boxed {
    override val bounds: Rect get() = box.bounds.outset(style.width + 2f)
    override fun withBox(b: Box) = copy(box = b)

    private fun path(): Path {
        val r = box.local
        val pts = polygon ?: return kind.path(r)
        return PathBuilder().addPoly(Array(pts.size) { Point(r.left + pts[it].x * r.width, r.top + pts[it].y * r.height) }, true).detach()
    }

    override fun draw(canvas: Canvas) {
        canvas.save()
        box.apply(canvas)
        val p = path()
        if (style.fill != FillKind.NONE) {
            canvas.drawPath(p, Paint().apply {
                isAntiAlias = true
                color = style.fillColor.scaleAlpha(style.opacity)
                if (style.fill == FillKind.GRADIENT) {
                    shader = linearGradient(Point(0f, box.local.top), Point(0f, box.local.bottom), style.fillColor, style.strokeColor)
                    color = 0xFF000000.toInt().scaleAlpha(style.opacity)
                }
            })
        }
        if (style.stroke != StrokeKind.NONE) canvas.drawPath(p, style.strokePaint())
        canvas.restore()
    }
}

/** Círculo numerado para indicar a ordem dos passos. */
data class StepObject(val number: Int, val color: Int, override val box: Box) : Boxed {
    override val bounds: Rect get() = box.bounds.outset(2f)
    override fun withBox(b: Box) = copy(box = b)

    override fun draw(canvas: Canvas) {
        val d = min(box.w, box.h)
        canvas.save()
        box.copy(flipX = false, flipY = false).apply(canvas)
        val edge = max(1f, d * 0.07f)
        canvas.drawCircle(0f, 0f, d / 2, Paint().apply { isAntiAlias = true; color = 0xFFFFFFFF.toInt() })
        canvas.drawCircle(0f, 0f, d / 2 - edge, Paint().apply { isAntiAlias = true; color = this@StepObject.color or 0xFF000000.toInt() })
        val light = (color shr 16 and 255) * 0.299f + (color shr 8 and 255) * 0.587f + (color and 255) * 0.114f > 150
        val text = "$number"
        Font(typeface, d * if (text.length > 2) 0.4f else 0.54f).use { f ->
            val r = f.measureText(text)
            canvas.drawString(text, -(r.left + r.right) / 2, -(r.top + r.bottom) / 2, f, Paint().apply { isAntiAlias = true; color = if (light) 0xFF1F2A33.toInt() else 0xFFFFFFFF.toInt() })
        }
        canvas.restore()
    }

    private companion object {
        val typeface by lazy { FontMgr.default.matchFamilyStyle("Segoe UI", FontStyle.BOLD) ?: FontMgr.default.matchFamilyStyle(null, FontStyle.BOLD) }
    }
}

/** Linha, seta ou curva: pontas e pontos de controle arrastáveis. */
data class LineObject(val kind: ShapeKind, val style: ShapeStyle, val points: List<Point>) : Floating {
    override val bounds: Rect
        get() = Rect(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
            .outset(style.width * if (kind == ShapeKind.ARROW_LINE) 5f else 1f).outset(12f)

    override fun moved(dx: Float, dy: Float) = copy(points = points.map { Point(it.x + dx, it.y + dy) })
    fun withPoint(i: Int, p: Point): LineObject {
        val list = points.toMutableList()
        if (kind == ShapeKind.CURVE && (i == 0 || i == 3)) {
            // Mover uma ponta leva junto o controle vizinho, preservando a dobra.
            val c = if (i == 0) 1 else 2
            list[c] = Point(list[c].x + (p.x - list[i].x) * 2 / 3, list[c].y + (p.y - list[i].y) * 2 / 3)
        }
        list[i] = p
        return copy(points = list)
    }

    override fun draw(canvas: Canvas) {
        val s = if (style.stroke == StrokeKind.NONE) style.copy(stroke = StrokeKind.SOLID) else style
        val paint = s.strokePaint()
        val a = points.first()
        val b = points.last()
        when (kind) {
            ShapeKind.CURVE -> canvas.drawPath(PathBuilder().moveTo(a).cubicTo(points[1], points[2], b).detach(), paint)
            ShapeKind.ARROW_LINE -> {
                val len = hypot(b.x - a.x, b.y - a.y)
                val head = min(max(10f, s.width * 4f), max(len, 1f))
                val ang = atan2(b.y - a.y, b.x - a.x)
                val back = Point(b.x - cos(ang) * head * 0.8f, b.y - sin(ang) * head * 0.8f)
                canvas.drawLine(a.x, a.y, back.x, back.y, paint)
                val half = head * 0.5f
                val base = Point(b.x - cos(ang) * head, b.y - sin(ang) * head)
                val tri = PathBuilder().addPoly(
                    arrayOf(b, Point(base.x - sin(ang) * half, base.y + cos(ang) * half), Point(base.x + sin(ang) * half, base.y - cos(ang) * half)), true,
                ).detach()
                canvas.drawPath(tri, Paint().apply { isAntiAlias = true; color = s.strokeColor.scaleAlpha(s.opacity) })
            }
            else -> canvas.drawLine(a.x, a.y, b.x, b.y, paint)
        }
    }

    companion object {
        fun of(kind: ShapeKind, style: ShapeStyle, a: Point, b: Point): LineObject {
            fun lerp(t: Float) = Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            return LineObject(kind, style, if (kind == ShapeKind.CURVE) listOf(a, lerp(1 / 3f), lerp(2 / 3f), b) else listOf(a, b))
        }
    }
}

fun linearGradient(a: Point, b: Point, c1: Int, c2: Int): Shader =
    Shader.makeLinearGradient(a, b, Gradient(Gradient.Colors(arrayOf(org.jetbrains.skia.Color4f(c1), org.jetbrains.skia.Color4f(c2)), null, org.jetbrains.skia.FilterTileMode.CLAMP), Gradient.Interpolation()), Matrix33.IDENTITY)

fun Path.transformed(m: Matrix33): Path = PathBuilder(this).transform(m).detach()
