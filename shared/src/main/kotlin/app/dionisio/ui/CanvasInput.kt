package app.dionisio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import app.dionisio.engine.irect
import app.dionisio.engine.Box
import app.dionisio.engine.Boxed
import app.dionisio.engine.BrushKind
import app.dionisio.engine.LineObject
import app.dionisio.engine.ShapeKind
import app.dionisio.engine.ShapeObject
import app.dionisio.engine.ShapeStyle
import app.dionisio.engine.StrokeMode
import app.dionisio.engine.StepObject
import app.dionisio.engine.StrokeSession
import app.dionisio.engine.Tiles
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.PathOp
import org.jetbrains.skia.Point
import org.jetbrains.skia.Rect

class Mods(val shift: Boolean = false, val ctrl: Boolean = false, val alt: Boolean = false)

/** Alça: posição na moldura (-1, 0 ou 1 em cada eixo) e onde ela está na tela. */
class Handle(val hx: Int, val hy: Int, val at: Offset)

/** Transforma ponteiro em edição. Recebe pontos da tela e converte para pixels do documento. */
class CanvasInput(private val ed: Editor) {
    private interface Gesture {
        fun move(points: List<Point>, screen: Offset, m: Mods)
        fun end(p: Point, m: Mods) {}
        fun cancel() {}
        fun tick() {}
    }

    private val act get() = ed.actions
    private var gesture: Gesture? = null
    var active by mutableStateOf(false)
        private set

    /** Tamanho provisório ao arrastar a borda da tela. */
    var resizing by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var spaceDown by mutableStateOf(false)
    private var lastStroke: Pair<Tab, Point>? = null
    private var lastClick = 0L
    var scale = 1f

    // O dedo cobre mais área que a ponta do mouse: alças e cantos aceitam toques mais longe.
    private val reach get() = (if (TOUCH) 24f else 11f) * scale

    // ---- Alças

    fun boxHandles(t: Tab, b: Box): List<Handle> {
        val all = listOf(-1 to -1, 0 to -1, 1 to -1, 1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0)
        // Objetos pequenos na tela ficam só com os cantos, para sobrar área de arraste.
        val tight = min(b.w, b.h) * t.zoom < (if (TOUCH) 80 else 46) * scale
        return all.filter { !tight || it.first * it.second != 0 }.map { (x, y) -> Handle(x, y, b.toDoc(x * b.w / 2, y * b.h / 2).let { t.toScreen(it.x, it.y) }) }
    }

    fun rotateHandle(t: Tab, b: Box): Offset = b.toDoc(0f, -b.h / 2 - (if (TOUCH) 44f else 28f) * scale / t.zoom).let { t.toScreen(it.x, it.y) }

    fun rectHandles(t: Tab, r: Rect): List<Handle> = boxHandles(t, Box.of(r))

    fun canvasHandles(t: Tab): List<Handle> {
        if (t.selection != null || t.floating != null || t.crop != null || t.quad != null || t.text != null || t.polygon.isNotEmpty() || ed.tool in listOf(Tool.ZOOM, Tool.HAND, Tool.PICKER) || act.adjust != null) return emptyList()
        val w = t.state.width.toFloat()
        val h = t.state.height.toFloat()
        val d = 7f * scale
        return listOf(
            Handle(1, 0, t.toScreen(w, h / 2) + Offset(d, 0f)), Handle(0, 1, t.toScreen(w / 2, h) + Offset(0f, d)), Handle(1, 1, t.toScreen(w, h) + Offset(d, d)),
        )
    }

    private fun List<Handle>.hit(s: Offset) = firstOrNull { (it.at - s).getDistance() <= reach }

    // ---- Cursor

    fun cursorFor(s: Offset): Int {
        val t = ed.tab ?: return Cursor.DEFAULT_CURSOR
        if (spaceDown || ed.tool == Tool.HAND) return Cursor.HAND_CURSOR
        fun resize(h: Handle, angle: Float = 0f): Int {
            val a = (Math.toDegrees(atan2(h.hy.toDouble(), h.hx.toDouble())) + angle + 360 + 22.5) % 180
            return when ((a / 45).toInt()) { 0 -> Cursor.E_RESIZE_CURSOR; 1 -> Cursor.SE_RESIZE_CURSOR; 2 -> Cursor.N_RESIZE_CURSOR; else -> Cursor.NE_RESIZE_CURSOR }
        }
        when (val f = t.floating) {
            is Boxed -> {
                if ((rotateHandle(t, f.box) - s).getDistance() <= reach) return Cursor.HAND_CURSOR
                boxHandles(t, f.box).hit(s)?.let { return resize(it, f.box.angle) }
                val p = t.toDoc(s)
                if (f.box.contains(p.x, p.y)) return Cursor.MOVE_CURSOR
            }
            is LineObject -> {
                if (f.points.any { (t.toScreen(it.x, it.y) - s).getDistance() <= reach }) return Cursor.HAND_CURSOR
                if (nearLine(t, f, s)) return Cursor.MOVE_CURSOR
            }
            null -> {}
        }
        t.crop?.let { c ->
            rectHandles(t, c).hit(s)?.let { return resize(it) }
            val p = t.toDoc(s)
            return if (c.contains(p)) Cursor.MOVE_CURSOR else Cursor.CROSSHAIR_CURSOR
        }
        if (t.quad != null) return if (corner(t, s) != null) Cursor.HAND_CURSOR else Cursor.DEFAULT_CURSOR
        canvasHandles(t).hit(s)?.let { return resize(it) }
        if (ed.tool in listOf(Tool.SELECT, Tool.LASSO)) t.selection?.let { sel -> t.toDoc(s).let { if (sel.path.contains(it.x, it.y)) return Cursor.MOVE_CURSOR } }
        return if (ed.tool == Tool.TEXT) Cursor.TEXT_CURSOR else Cursor.CROSSHAIR_CURSOR
    }

    /** Canto da folha sob o ponteiro. */
    private fun corner(t: Tab, s: Offset): Int? {
        val d = t.quad?.map { (t.toScreen(it.x, it.y) - s).getDistance() } ?: return null
        return d.indices.minByOrNull { d[it] }?.takeIf { d[it] <= reach * 2 }
    }

    private fun Rect.contains(p: Point) = p.x in left..right && p.y in top..bottom

    private fun nearLine(t: Tab, l: LineObject, s: Offset): Boolean {
        val a = l.points.first()
        val b = l.points.last()
        // Para a curva basta uma amostra dos pontos da Bézier.
        val pts = if (l.kind != ShapeKind.CURVE) listOf(a, b) else List(17) { i ->
            val k = i / 16f
            val u = 1 - k
            val (p0, p1, p2, p3) = l.points
            Point(u * u * u * p0.x + 3 * u * u * k * p1.x + 3 * u * k * k * p2.x + k * k * k * p3.x, u * u * u * p0.y + 3 * u * u * k * p1.y + 3 * u * k * k * p2.y + k * k * k * p3.y)
        }
        return pts.zipWithNext().any { (p, q) ->
            val m = t.toScreen(p.x, p.y)
            val n = t.toScreen(q.x, q.y)
            val d = n - m
            val len = d.getDistanceSquared().coerceAtLeast(0.001f)
            val k = (((s - m).x * d.x + (s - m).y * d.y) / len).coerceIn(0f, 1f)
            (m + d * k - s).getDistance() <= max(reach, l.style.width * t.zoom / 2)
        }
    }

    // ---- Eventos

    /** [button]: 0 esquerdo, 1 meio, 2 direito. */
    fun press(s: Offset, button: Int, m: Mods) {
        val t = ed.tab ?: return
        if (ed.busy != null || gesture != null) return
        val p = t.toDoc(s)
        val now = System.currentTimeMillis()
        val double = now - lastClick < 350
        lastClick = now
        begin(
            when {
                button == 1 || spaceDown || ed.tool == Tool.HAND -> pan(t, s)
                act.adjust != null -> return
                else -> grab(t, s, p, m, double) ?: if (gestureDone) null else tool(t, s, p, button == 2, m, double)
            },
        )
        gestureDone = false
    }

    /** O clique já foi resolvido sem iniciar arraste (fixar texto, por exemplo). */
    private var gestureDone = false

    private fun begin(g: Gesture?) {
        gesture = g
        active = g != null
    }

    fun drag(points: List<Offset>, m: Mods) {
        val t = ed.tab ?: return
        gesture?.move(points.map(t::toDoc), points.last(), m)
    }

    fun release(s: Offset, m: Mods) {
        val g = gesture ?: return
        val t = ed.tab
        begin(null)
        if (t != null) g.end(t.toDoc(s), m)
    }

    fun tick() {
        gesture?.tick()
    }

    /** Esc durante um arraste. Devolve true se havia algo a cancelar. */
    fun cancel(): Boolean {
        val g = gesture ?: return false
        begin(null)
        g.cancel()
        return true
    }

    private fun pan(t: Tab, s: Offset): Gesture {
        val start = t.pan - s
        return object : Gesture {
            override fun move(points: List<Point>, screen: Offset, m: Mods) {
                t.pan = start + screen
                t.clampPan()
            }
        }
    }

    /** Alças e objetos soltos têm prioridade sobre a ferramenta. */
    private fun grab(t: Tab, s: Offset, p: Point, m: Mods, double: Boolean): Gesture? {
        if (t.text != null) {
            act.commitText()
            gestureDone = true
            return null
        }
        when (val f = t.floating) {
            is Boxed -> {
                val b = f.box
                if ((rotateHandle(t, b) - s).getDistance() <= reach) return object : Gesture {
                    override fun move(points: List<Point>, screen: Offset, m: Mods) {
                        val q = points.last()
                        var a = Math.toDegrees(atan2((q.y - b.cy).toDouble(), (q.x - b.cx).toDouble())).toFloat() + 90f
                        // Perto dos ângulos retos, gruda; com Shift, passos de 15 graus.
                        a = if (m.shift) round(a / 15) * 15 else round(a / 90).let { if (abs(a - it * 90) < 2f) it * 90 else a }
                        act.updateFloating(f.withBox(b.copy(angle = (a + 360) % 360)))
                    }
                    override fun cancel() = act.updateFloating(f)
                }
                boxHandles(t, b).hit(s)?.let { h ->
                    return object : Gesture {
                        override fun move(points: List<Point>, screen: Offset, m: Mods) {
                            val q = points.last()
                            val straight = b.angle % 90f == 0f
                            val x = if (straight) round(q.x) else q.x
                            val y = if (straight) round(q.y) else q.y
                            act.updateFloating(f.withBox(b.resized(h.hx, h.hy, x, y, m.shift, m.ctrl)))
                        }
                        override fun cancel() = act.updateFloating(f)
                    }
                }
                if (b.contains(p.x, p.y)) return dragFloating(f, p)
            }
            is LineObject -> {
                val i = f.points.indices.filter { f.points[it].let { q -> (t.toScreen(q.x, q.y) - s).getDistance() <= reach } }.minByOrNull { f.points[it].let { q -> (t.toScreen(q.x, q.y) - s).getDistance() } }
                if (i != null) return object : Gesture {
                    override fun move(points: List<Point>, screen: Offset, m: Mods) {
                        val q = points.last()
                        val end = i == 0 || i == f.points.lastIndex
                        val other = if (i == 0) f.points.last() else f.points.first()
                        act.updateFloating(f.withPoint(i, if (m.shift && end) snapAngle(other, q) else q))
                    }
                    override fun cancel() = act.updateFloating(f)
                }
                if (nearLine(t, f, s)) return dragFloating(f, p)
            }
            null -> {}
        }
        if (t.floating != null) {
            act.commitFloating()
            // Clicar fora de um recorte só fixa; formas já começam a próxima.
            if (ed.tool != Tool.SHAPE) gestureDone = ed.tool in listOf(Tool.SELECT, Tool.LASSO, Tool.WAND)
            if (gestureDone) return null
        }
        canvasHandles(t).hit(s)?.let { h ->
            val w = t.state.width
            val hh = t.state.height
            return object : Gesture {
                override fun move(points: List<Point>, screen: Offset, m: Mods) {
                    val q = points.last()
                    resizing = (if (h.hx == 1) q.x.roundToInt().coerceIn(1, 30_000) else w) to (if (h.hy == 1) q.y.roundToInt().coerceIn(1, 30_000) else hh)
                }
                override fun end(p: Point, m: Mods) {
                    resizing?.let { (nw, nh) -> if (nw != w || nh != hh) act.canvasSize(nw, nh, 0, 0, refit = false) }
                    resizing = null
                }
                override fun cancel() {
                    resizing = null
                }
            }
        }
        t.quad?.let { q ->
            gestureDone = true
            val i = corner(t, s) ?: return null
            return object : Gesture {
                override fun move(points: List<Point>, screen: Offset, m: Mods) {
                    val o = points.last()
                    t.quad = q.toMutableList().also { it[i] = Point((q[i].x + o.x - p.x).coerceIn(0f, t.state.width.toFloat()), (q[i].y + o.y - p.y).coerceIn(0f, t.state.height.toFloat())) }
                    t.changed()
                }
                override fun cancel() {
                    t.quad = q
                    t.changed()
                }
            }
        }
        val c = t.crop ?: return null
        if (double && c.contains(p)) {
            act.crop()
            gestureDone = true
            return null
        }
        return cropGesture(t, c, rectHandles(t, c).hit(s), p)
    }

    private fun dragFloating(f: app.dionisio.engine.Floating, p: Point) = object : Gesture {
        override fun move(points: List<Point>, screen: Offset, m: Mods) {
            val q = points.last()
            var dx = q.x - p.x
            var dy = q.y - p.y
            if (m.shift) if (abs(dx) > abs(dy)) dy = 0f else dx = 0f
            act.updateFloating(f.moved(round(dx), round(dy)))
        }
        override fun cancel() = act.updateFloating(f)
    }

    private fun snapAngle(a: Point, b: Point): Point {
        val d = hypot(b.x - a.x, b.y - a.y)
        val g = Math.toRadians(round(Math.toDegrees(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())) / 45) * 45)
        return Point(a.x + (cos(g) * d).toFloat(), a.y + (sin(g) * d).toFloat())
    }

    private fun cropGesture(t: Tab, c: Rect, h: Handle?, p: Point): Gesture {
        val w = t.state.width.toFloat()
        val hh = t.state.height.toFloat()
        val inside = h == null && c.contains(p) && !(c.width >= w && c.height >= hh)
        val start = Point(round(p.x.coerceIn(0f, w)), round(p.y.coerceIn(0f, hh)))
        return object : Gesture {
            override fun move(points: List<Point>, screen: Offset, m: Mods) {
                val q = points.last()
                if (inside) {
                    val l = round(c.left + q.x - p.x).coerceIn(0f, w - c.width)
                    val top = round(c.top + q.y - p.y).coerceIn(0f, hh - c.height)
                    t.crop = Rect.makeXYWH(l, top, c.width, c.height)
                    return
                }
                val x = round(q.x.coerceIn(0f, w))
                val y = round(q.y.coerceIn(0f, hh))
                val ratio = ed.cropRatio ?: if (m.shift) 1f else null
                if (h == null) {
                    if (abs(x - start.x) < 1 || abs(y - start.y) < 1) return
                    t.crop = fitRatio(start, Point(x, y), ratio)
                    return
                }
                val l = if (h.hx == -1) min(x, c.right - 1) else c.left
                val r = if (h.hx == 1) max(x, c.left + 1) else c.right
                val top = if (h.hy == -1) min(y, c.bottom - 1) else c.top
                val b = if (h.hy == 1) max(y, c.top + 1) else c.bottom
                t.crop = when {
                    ratio == null -> Rect(l, top, r, b)
                    h.hx == 0 -> {
                        val nw = min((b - top) * ratio, w)
                        val left = (c.left + c.right - nw).div(2).coerceIn(0f, w - nw)
                        Rect(round(left), top, round(left + nw), b)
                    }
                    h.hy == 0 -> {
                        val nh = min((r - l) / ratio, hh)
                        val tt = (c.top + c.bottom - nh).div(2).coerceIn(0f, hh - nh)
                        Rect(l, round(tt), r, round(tt + nh))
                    }
                    else -> fitRatio(Point(if (h.hx == 1) l else r, if (h.hy == 1) top else b), Point(if (h.hx == 1) r else l, if (h.hy == 1) b else top), ratio)
                }
            }
            override fun cancel() {
                t.crop = c
            }
        }
    }

    /** Retângulo de [a] até [b]; com proporção, encolhe o lado que sobra. */
    private fun fitRatio(a: Point, b: Point, ratio: Float?): Rect {
        var w = abs(b.x - a.x)
        var h = abs(b.y - a.y)
        if (ratio != null) if (w / h > ratio) w = h * ratio else h = w / ratio
        val l = if (b.x >= a.x) a.x else a.x - w
        val t = if (b.y >= a.y) a.y else a.y - h
        return Rect(round(l), round(t), round(l + max(1f, w)), round(t + max(1f, h)))
    }

    /** Ajusta a moldura atual à nova proporção escolhida. */
    fun applyRatio(t: Tab) {
        val r = ed.cropRatio ?: return
        val w = t.state.width.toFloat()
        val h = t.state.height.toFloat()
        val nw = min(w, h * r)
        val nh = nw / r
        t.crop = Rect(round((w - nw) / 2), round((h - nh) / 2), round((w + nw) / 2), round((h + nh) / 2))
    }

    // ---- Ferramentas

    private val painting = setOf(Tool.PENCIL, Tool.BRUSH, Tool.ERASER, Tool.RETOUCH, Tool.FILL, Tool.GRADIENT, Tool.SHAPE, Tool.STEP)

    private fun tool(t: Tab, s: Offset, p: Point, right: Boolean, m: Mods, double: Boolean): Gesture? {
        if (double && ed.tool == Tool.SELECT) act.textAt(t, p)?.let {
            act.editText(it)
            return null
        }
        if (ed.tool in painting) {
            if (ed.tool == Tool.RETOUCH || ed.tool == Tool.ERASER || ed.tool == Tool.FILL) act.onPhoto(t, irect(p.x.toInt(), p.y.toInt(), p.x.toInt() + 1, p.y.toInt() + 1))
            if (!act.ready(t)) return null
            if (!t.state.layer.visible) {
                ed.toast("A camada \"${t.state.layer.name}\" está oculta")
                return null
            }
        }
        return when (ed.tool) {
            Tool.SELECT, Tool.LASSO -> select(t, p, right, m)
            Tool.WAND -> {
                act.wandAt(p, op(m))
                null
            }
            Tool.PENCIL, Tool.BRUSH, Tool.ERASER, Tool.RETOUCH -> if (ed.tool == Tool.RETOUCH && ed.retouch == Retouch.REMOVE) cover(t, p) else stroke(t, p, right, m)
            Tool.FILL -> {
                act.fillAt(p, if (right) ed.color2 else ed.color1)
                null
            }
            Tool.GRADIENT -> object : Gesture {
                var b = p
                override fun move(points: List<Point>, screen: Offset, m: Mods) {
                    b = if (m.shift) snapAngle(p, points.last()) else points.last()
                    t.overlay = act.gradient(p, b)
                    t.changed()
                }
                override fun end(p1: Point, m: Mods) = act.commitGradient(p, b)
                override fun cancel() {
                    t.overlay = null
                    t.changed()
                }
            }
            Tool.PICKER -> {
                act.pickColor(p, right)
                object : Gesture {
                    override fun move(points: List<Point>, screen: Offset, m: Mods) = act.pickColor(points.last(), right)
                    override fun end(p: Point, m: Mods) = ed.backToPreviousTool()
                }
            }
            Tool.TEXT -> act.textAt(t, p)?.let {
                act.editText(it)
                null
            } ?: if (t.text != null) null else object : Gesture {
                var end = p
                override fun move(points: List<Point>, screen: Offset, m: Mods) {
                    end = points.last()
                }
                override fun end(p1: Point, m: Mods) {
                    val w = abs(end.x - p.x)
                    val x = round(min(p.x, end.x))
                    val fallback = max(ed.textStyle.size * 4f, min(t.state.width - x - 8f, 420f / t.zoom))
                    t.text = TextEdit(x, round(min(p.y, end.y)), if (w * t.zoom > 30) round(w) else round(fallback))
                }
            }
            Tool.SHAPE -> shape(t, s, p, right, double)
            Tool.ZOOM -> {
                t.zoomStep(!right, s)
                null
            }
            Tool.STEP -> {
                val d = ed.size.toFloat().coerceAtLeast(8f)
                val o = StepObject(ed.stepNumber, if (right) ed.color2 else ed.color1, Box(round(p.x), round(p.y), d, d))
                act.float(t, o, Actions.STEP + ed.stepNumber++, act.onTop(t))
                dragFloating(o, p)
            }
            Tool.CROP, Tool.STRAIGHTEN, Tool.HAND -> null
        }
    }

    private fun op(m: Mods): PathOp? = when {
        m.shift -> PathOp.UNION
        m.alt -> PathOp.DIFFERENCE
        else -> null
    }

    private fun select(t: Tab, p: Point, right: Boolean, m: Mods): Gesture? {
        val old = t.selection
        val op = op(m)
        if (right) return null
        if (op == null && old != null && old.path.contains(p.x, p.y)) {
            // Só solta os pixels quando o arraste começa de verdade.
            return object : Gesture {
                var inner: Gesture? = null
                override fun move(points: List<Point>, screen: Offset, m: Mods) {
                    val q = points.last()
                    if (inner == null && hypot(q.x - p.x, q.y - p.y) * t.zoom > 3) {
                        act.lift(copy = m.ctrl)
                        inner = t.floating?.let { dragFloating(it, p) }
                    }
                    inner?.move(points, screen, m)
                }
                override fun cancel() {
                    act.cancelFloating()
                    t.selection = old
                }
            }
        }
        if (op == null) act.setSelection(null, null)
        val w = t.state.width.toFloat()
        val h = t.state.height.toFloat()
        val a = Point(round(p.x.coerceIn(0f, w)), round(p.y.coerceIn(0f, h)))
        val free = ed.tool == Tool.LASSO
        val trail = arrayListOf(p)
        return object : Gesture {
            override fun move(points: List<Point>, screen: Offset, m: Mods) {
                if (free) {
                    for (q in points) if (hypot(q.x - trail.last().x, q.y - trail.last().y) * t.zoom > 1.5f) trail += Point(q.x.coerceIn(0f, w), q.y.coerceIn(0f, h))
                    if (trail.size > 2) apply(PathBuilder().addPoly(trail.toTypedArray(), true).detach(), null)
                    return
                }
                val q = points.last()
                var b = Point(round(q.x.coerceIn(0f, w)), round(q.y.coerceIn(0f, h)))
                if (m.shift && op == null) {
                    val d = max(abs(b.x - a.x), abs(b.y - a.y))
                    b = Point((a.x + if (b.x >= a.x) d else -d).coerceIn(0f, w), (a.y + if (b.y >= a.y) d else -d).coerceIn(0f, h))
                }
                val r = Rect(min(a.x, b.x), min(a.y, b.y), max(a.x, b.x), max(a.y, b.y))
                if (r.width >= 1 && r.height >= 1) apply(Path.Rect(r), r) else t.selection = if (op == null) null else old
            }
            private fun apply(path: Path, r: Rect?) {
                t.selection = if (op == null || old == null) Selection(path, r) else Path.makeCombining(old.path, path, op)?.takeIf { !it.isEmpty }?.let { Selection(it, null) }
                t.changed()
            }
            override fun cancel() {
                t.selection = old
            }
        }
    }

    /** Pinta a marca do que deve sumir; o cálculo só começa ao soltar. */
    private fun cover(t: Tab, p: Point): Gesture {
        val width = ed.size.toFloat()
        val path = PathBuilder().moveTo(p.x, p.y).lineTo(p.x + 0.01f, p.y)
        val sel = t.selection
        val mark = Paint().apply {
            isAntiAlias = true
            color = 0x8CC8412F.toInt()
            mode = PaintMode.STROKE
            strokeWidth = width
            strokeCap = PaintStrokeCap.ROUND
            strokeJoin = PaintStrokeJoin.ROUND
        }
        fun show() {
            val now = path.snapshot()
            t.overlay = { c ->
                c.save()
                sel?.let { c.clipPath(it.path, it.rect == null) }
                c.drawPath(now, mark)
                c.restore()
            }
            t.changed()
        }
        show()
        return object : Gesture {
            override fun move(points: List<Point>, screen: Offset, m: Mods) {
                points.forEach { path.lineTo(it.x, it.y) }
                show()
            }
            override fun end(p: Point, m: Mods) {
                t.overlay = null
                act.removeObject(path.detach(), width)
                t.changed()
            }
            override fun cancel() {
                t.overlay = null
                t.changed()
            }
        }
    }

    private fun stroke(t: Tab, p: Point, right: Boolean, m: Mods): Gesture? {
        val base = if (ed.tool == Tool.PENCIL || ed.tool == Tool.BRUSH) act.onTop(t) else t.state
        val layer = t.state.layer
        val size = ed.size.toFloat()
        var mode: StrokeMode = StrokeMode.Paint
        var brush: BrushKind? = BrushKind.ROUND
        var color = if (right) ed.color2 else ed.color1
        var label = ed.tool.label
        // Ajustes criados depois do ponto de retorno também saem de onde se pinta.
        var tunes = emptyList<Int>()
        when (ed.tool) {
            Tool.PENCIL -> brush = null
            Tool.ERASER -> if (layer.background) color = ed.color2 else mode = StrokeMode.Erase
            Tool.RETOUCH -> {
                label = ed.retouch.label
                val k = ed.strength
                mode = when (ed.retouch) {
                    Retouch.BLUR -> StrokeMode.Blur(1.5f + k * k * 40f)
                    Retouch.PIXELATE -> StrokeMode.Pixelate(4 + (k * 60).roundToInt())
                    Retouch.CLONE -> {
                        if (m.alt) {
                            ed.cloneSource = p
                            ed.cloneOffset = null
                            ed.toast("Origem marcada. Agora pinte onde quer repetir")
                            return null
                        }
                        val src = ed.cloneSource ?: return null.also { ed.toast(CLONE_TIP) }
                        val d = ed.cloneOffset ?: Point(round(p.x - src.x), round(p.y - src.y)).also { ed.cloneOffset = it }
                        StrokeMode.Clone(d.x, d.y)
                    }
                    Retouch.RESTORE -> {
                        val past = t.doc.past(ed.restoreLast, label) ?: return null.also { ed.toast("Ainda não há mudanças para desfazer com o pincel") }
                        tunes = t.state.layers.indices.filter { i -> t.state.layers[i].let { l -> l.tune != null && past.layers.none { it.id == l.id } } }
                        StrokeMode.Restore(past.layers.firstOrNull { it.id == layer.id }?.tiles)
                    }
                    Retouch.REMOVE -> return null
                }
                if (ed.retouch != Retouch.PIXELATE) brush = BrushKind.SOFT
            }
            else -> {
                brush = ed.brush
                label = ed.brush.label
            }
        }
        val alpha = if (ed.tool == Tool.BRUSH && ed.brush == BrushKind.MARKER) ed.opacity * 0.5f else if (ed.tool == Tool.RETOUCH) 1f else ed.opacity
        val session = StrokeSession(t.state, t.doc.depth, brush, size, color, alpha, t.selection?.path, mode)
        val masks = tunes.map { i ->
            val l = t.state.layers[i]
            val whole = if (l.tune!!.masked) l else l.copy(tune = l.tune.copy(masked = true), tiles = Tiles.filled(t.state.width, t.state.height, t.doc.depth, 0xFF000000.toInt()))
            StrokeSession(t.state.withLayer(whole, i).copy(active = i), t.doc.depth, brush, size, color, alpha, t.selection?.path, StrokeMode.Erase, firm = true)
        }
        fun all(f: (StrokeSession) -> app.dionisio.engine.DocState) = masks.foldIndexed(f(session)) { k, s, x -> s.withLayer(f(x).layer, tunes[k]) }
        fun show(s: app.dionisio.engine.DocState) {
            t.doc.preview(s)
            t.changed()
        }
        t.transient = true
        val from = lastStroke?.takeIf { m.shift && it.first === t }?.second
        show(all { it.extend(listOfNotNull(from, p)) })
        return object : Gesture {
            var last = p
            override fun move(points: List<Point>, screen: Offset, m: Mods) {
                last = points.last()
                show(all { it.extend(points) })
            }
            override fun tick() = show(all { it.tick() })
            override fun end(p: Point, m: Mods) {
                t.transient = false
                lastStroke = t to last
                t.doc.commit(label, all { it.finish() }, base)
                t.changed()
            }
            override fun cancel() {
                t.transient = false
                all { it.finish() }
                show(base)
            }
        }
    }

    fun shapeStyle(swap: Boolean = false): ShapeStyle = ed.shapeStyle.copy(
        width = (if (ed.tool == Tool.SHAPE) ed.size else 5).toFloat(), opacity = ed.opacity,
        strokeColor = if (swap) ed.color2 else ed.color1, fillColor = if (swap) ed.color1 else ed.color2,
    )

    private fun shape(t: Tab, s: Offset, p: Point, right: Boolean, double: Boolean): Gesture? {
        val style = shapeStyle(right)
        val kind = ed.shape
        if (kind == ShapeKind.POLYGON) return polygon(t, s, p, style, double)
        // Contorno de largura ímpar centrado no meio do pixel: borda nítida.
        val half = if (style.width.toInt() % 2 == 1) 0.5f else 0f
        fun snap(q: Point) = if (kind.isLine) q else Point(round(q.x - half) + half, round(q.y - half) + half)
        val a = snap(p)
        return object : Gesture {
            var made = false
            override fun move(points: List<Point>, screen: Offset, m: Mods) {
                var b = snap(points.last())
                if (!made && hypot(b.x - a.x, b.y - a.y) * t.zoom < 3) return
                val o = if (kind.isLine) {
                    if (m.shift) b = snapAngle(a, b)
                    LineObject.of(kind, style, a, b)
                } else {
                    if (m.shift) {
                        val d = max(abs(b.x - a.x), abs(b.y - a.y))
                        b = Point(a.x + if (b.x >= a.x) d else -d, a.y + if (b.y >= a.y) d else -d)
                    }
                    ShapeObject(kind, style, Box.of(Rect(min(a.x, b.x), min(a.y, b.y), max(max(a.x, b.x), min(a.x, b.x) + 1), max(max(a.y, b.y), min(a.y, b.y) + 1))))
                }
                if (!made) {
                    made = true
                    act.float(t, o, kind.label, act.onTop(t))
                } else {
                    act.updateFloating(o)
                }
            }
            override fun cancel() {
                if (made) act.cancelFloating()
            }
        }
    }

    private fun polygon(t: Tab, s: Offset, p: Point, style: ShapeStyle, double: Boolean): Gesture? {
        val pts = t.polygon
        val close = pts.size > 2 && (double || (t.toScreen(pts[0].x, pts[0].y) - s).getDistance() <= reach)
        if (close) {
            finishPolygon(t, style)
            return null
        }
        t.polygon = pts + p
        t.changed()
        val base = t.polygon
        return object : Gesture {
            override fun move(points: List<Point>, screen: Offset, m: Mods) {
                val q = points.last()
                t.polygon = base.dropLast(1) + if (m.shift && base.size > 1) snapAngle(base[base.size - 2], q) else q
                t.changed()
            }
        }
    }

    fun finishPolygon(t: Tab, style: ShapeStyle = shapeStyle()) {
        val pts = t.polygon
        t.polygon = emptyList()
        if (pts.size < 3) return t.changed()
        val r = Rect(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
        val w = max(1f, r.width)
        val h = max(1f, r.height)
        act.float(t, ShapeObject(ShapeKind.POLYGON, style, Box.of(Rect.makeXYWH(r.left, r.top, w, h)), pts.map { Point((it.x - r.left) / w, (it.y - r.top) / h) }), "Polígono", act.onTop(t))
    }
}
