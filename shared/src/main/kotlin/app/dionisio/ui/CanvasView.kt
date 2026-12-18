package app.dionisio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dionisio.engine.Boxed
import app.dionisio.engine.LINEAR
import app.dionisio.engine.LineObject
import app.dionisio.engine.NEAREST
import app.dionisio.engine.SMOOTH
import app.dionisio.engine.ShapeKind
import app.dionisio.engine.ShapeObject
import app.dionisio.engine.StepObject
import app.dionisio.engine.imageFromArgb
import app.dionisio.engine.roundOut
import app.dionisio.engine.transformed
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Rect

private val RULER = 20.dp

@Composable
fun textStyleOf(o: TextStyleOptions, color: Int): TextStyle {
    val family = remember(o.font) { systemFamily(o.font) }
    return TextStyle(
        fontFamily = family, fontSize = o.size.sp, color = Color(color), lineHeight = (o.size * 1.25f).sp,
        fontWeight = if (o.bold) FontWeight.Bold else FontWeight.Normal, fontStyle = if (o.italic) FontStyle.Italic else FontStyle.Normal,
        textAlign = when (o.align) { 1 -> TextAlign.Center; 2 -> TextAlign.End; else -> TextAlign.Start },
        textDecoration = TextDecoration.combine(listOfNotNull(TextDecoration.Underline.takeIf { o.underline }, TextDecoration.LineThrough.takeIf { o.strike })),
    )
}

/** Mesa de trabalho: réguas, imagem, seleção, alças e caixa de texto. */
@Composable
fun CanvasArea(ed: Editor, tab: Tab, input: CanvasInput, modifier: Modifier = Modifier) {
    val style = textStyleOf(ed.textStyle, ed.color1)
    val resolver = LocalFontFamilyResolver.current
    SideEffect {
        ed.measureText = { e ->
            val w = e.w.roundToInt().coerceAtLeast(1)
            TextMeasurer(resolver, Density(1f), LayoutDirection.Ltr, 0).measure(AnnotatedString(e.value.text), style, constraints = Constraints(minWidth = w, maxWidth = w))
        }
    }
    val rulers = ed.rulers && !ed.fullscreen
    Column(modifier.background(pal.desk)) {
        if (rulers) Row(Modifier.fillMaxWidth().height(RULER)) {
            Box(Modifier.size(RULER).background(pal.panel))
            Ruler(ed, tab, true, Modifier.fillMaxSize())
        }
        Row(Modifier.fillMaxSize()) {
            if (rulers) Ruler(ed, tab, false, Modifier.width(RULER).fillMaxHeight())
            Board(ed, tab, input, style, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Ruler(ed: Editor, tab: Tab, horizontal: Boolean, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val p = pal
    Canvas(modifier.background(p.panel).clipToBounds()) {
        val zoom = tab.zoom
        val origin = if (horizontal) tab.pan.x else tab.pan.y
        val len = if (horizontal) size.width else size.height
        val depth = if (horizontal) size.height else size.width
        val step = listOf(1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000).first { it * zoom >= 56.dp.toPx() || it == 10000 }
        val sub = if (step >= 10) 5 else 1
        var i = floor(-origin / zoom / step).toInt() * step
        fun tick(v: Float, size: Float) {
            val at = origin + v * zoom
            if (horizontal) drawLine(p.faint, Offset(at, depth - size), Offset(at, depth)) else drawLine(p.faint, Offset(depth - size, at), Offset(depth, at))
        }
        while (origin + i * zoom < len) {
            tick(i.toFloat(), depth * 0.55f)
            for (k in 1 until sub) tick(i + k * step / sub.toFloat(), depth * 0.22f)
            val label = measurer.measure("$i", TextStyle(fontSize = 8.5.sp, color = p.soft))
            val at = origin + i * zoom
            if (horizontal) {
                drawText(label, topLeft = Offset(at + 3, -1f))
            } else {
                drawContext.canvas.save()
                drawContext.canvas.translate(-1f, at - 3)
                drawContext.canvas.rotate(-90f)
                drawText(label)
                drawContext.canvas.restore()
            }
            i += step
        }
        ed.cursor?.let { c ->
            val at = origin + (if (horizontal) c.x else c.y) * zoom
            if (horizontal) drawLine(p.accent, Offset(at, 0f), Offset(at, depth), 1.5f) else drawLine(p.accent, Offset(0f, at), Offset(depth, at), 1.5f)
        }
        if (horizontal) drawLine(p.line, Offset(0f, depth - 0.5f), Offset(len, depth - 0.5f)) else drawLine(p.line, Offset(depth - 0.5f, 0f), Offset(depth - 0.5f, len))
    }
}

/** Xadrez que indica transparência, em coordenadas da tela. */
@Composable
private fun checkerPaint(): Paint {
    val p = pal
    val density = LocalDensity.current.density
    return remember(p, density) {
        val n = (8 * density).roundToInt()
        fun argb(c: Color) = (0xFF shl 24) or ((c.red * 255).roundToInt() shl 16) or ((c.green * 255).roundToInt() shl 8) or (c.blue * 255).roundToInt()
        val a = argb(p.checkA)
        val b = argb(p.checkB)
        val img = imageFromArgb(n * 2, n * 2, IntArray(n * n * 4) { if ((it % (n * 2) < n) == (it / (n * 2) < n)) a else b })
        Paint().apply { shader = img.makeShader(FilterTileMode.REPEAT, FilterTileMode.REPEAT) }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Board(ed: Editor, tab: Tab, input: CanvasInput, style: TextStyle, modifier: Modifier) {
    val density = LocalDensity.current.density
    var mouse by remember { mutableStateOf<Offset?>(null) }
    var cursor by remember { mutableIntStateOf(Cursor.CROSSHAIR_CURSOR) }
    var phase by remember { mutableFloatStateOf(0f) }
    val checker = checkerPaint()
    val p = pal
    SideEffect { input.scale = density }

    LaunchedEffect(tab.selection != null) {
        while (tab.selection != null) {
            delay(110)
            phase = (phase + 1.5f) % 12f
        }
    }
    LaunchedEffect(input.active) {
        while (input.active) {
            delay(33)
            input.tick()
        }
    }
    // Cor, espessura e estilo mudam a forma enquanto ela ainda está solta.
    LaunchedEffect(ed.color1, ed.color2, ed.size, ed.opacity, ed.shapeStyle) {
        if (input.active) return@LaunchedEffect
        when (val f = tab.floating) {
            is ShapeObject -> ed.actions.updateFloating(f.copy(style = input.shapeStyle()))
            is LineObject -> ed.actions.updateFloating(f.copy(style = input.shapeStyle()))
            is StepObject -> ed.actions.updateFloating(f.copy(color = ed.color1, box = ed.size.toFloat().let { if (ed.tool == Tool.STEP) f.box.copy(w = it, h = it) else f.box }))
            else -> {}
        }
    }

    Box(
        modifier.clipToBounds().onSizeChanged {
            val old = tab.viewport
            val wasFit = TOUCH && tab.fitted && tab.isFit()
            tab.viewport = it
            if (!tab.fitted) {
                tab.fitted = true
                tab.fit()
            } else if (wasFit) {
                // Ao girar o celular, a imagem que estava inteira na tela continua inteira.
                tab.fit()
            } else {
                if (TOUCH && old != IntSize.Zero) tab.pan += Offset((it.width - old.width) / 2f, (it.height - old.height) / 2f)
                tab.clampPan()
            }
        }.cursorIcon(cursor).pointerInput(tab) {
            if (TOUCH) return@pointerInput touchInput(ed, tab, input) { mouse = it }
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    val c = e.changes.firstOrNull() ?: continue
                    val m = Mods(e.keyboardModifiers.isShiftPressed, e.keyboardModifiers.isCtrlPressed, e.keyboardModifiers.isAltPressed)
                    val s = c.position
                    when (e.type) {
                        PointerEventType.Press -> if (!c.isConsumed) {
                            val b = e.buttons
                            input.press(s, if (b.isTertiaryPressed) 1 else if (b.isSecondaryPressed && !b.isPrimaryPressed) 2 else 0, m)
                        }
                        PointerEventType.Release -> input.release(s, m)
                        PointerEventType.Move, PointerEventType.Enter -> {
                            mouse = s
                            ed.cursor = tab.toDoc(s)
                            if (input.active) input.drag(c.historical.map { it.position } + s, m) else cursor = input.cursorFor(s)
                        }
                        PointerEventType.Exit -> if (!input.active) {
                            mouse = null
                            ed.cursor = null
                        }
                        PointerEventType.Scroll -> if (!c.isConsumed) {
                            val d = c.scrollDelta
                            if (m.ctrl) {
                                tab.zoomTo(tab.zoom * Math.pow(1.18, -d.y.toDouble()).toFloat().coerceIn(0.5f, 2f), s)
                            } else {
                                val k = 56 * density
                                tab.pan = tab.pan - if (m.shift && d.x == 0f) Offset(d.y * k, 0f) else Offset(d.x * k, d.y * k)
                                tab.clampPan()
                            }
                            c.consume()
                        }
                    }
                }
            }
        },
    ) {
        val photo = rememberSkiaSheet()
        val marks = rememberSkiaSheet()
        // No celular, o contorno animado da seleção fica em camada própria e não redesenha a foto.
        val apart = if (TOUCH) Modifier.fillMaxSize().graphicsLayer {} else Modifier.fillMaxSize()
        Canvas(apart) {
            tab.version
            val st = tab.state
            val zoom = tab.zoom
            val pan = tab.pan
            val w = st.width * zoom
            val h = st.height * zoom
            for (i in 1..5) drawRect(Color.Black.copy(alpha = if (p.dark) 0.10f else 0.022f), pan - Offset(i * 2f, i * 2f - 3f), Size(w + i * 4f, h + i * 4f))
            drawSkia(photo) { k ->
                k.save()
                k.clipRect(Rect(pan.x, pan.y, pan.x + w, pan.y + h), false)
                k.drawPaint(checker)
                k.translate(pan.x, pan.y)
                k.scale(zoom, zoom)
                val a = tab.toDoc(Offset.Zero)
                val b = tab.toDoc(Offset(size.width, size.height))
                val visible = Rect(a.x, a.y, b.x, b.y).roundOut()
                val sampling = if (zoom < 1f) SMOOTH else if (zoom % 1f == 0f || zoom > 3f) NEAREST else LINEAR
                val isolate = st.isolated
                if (isolate) k.saveLayer(null, null)
                val float = tab.floating
                val over = tab.overlay
                st.draw(k, sampling, visible, null, if (float == null && over == null) null else { c -> over?.invoke(c); float?.draw(c) })
                if (isolate) k.restore()
                if (tab.polygon.isNotEmpty()) polygonPreview(k, tab, input, mouse)
                k.restore()
            }
            if (ed.grid && zoom >= 8f) pixelGrid(tab, p)
        }
        Canvas(apart) {
            tab.version
            overlay(ed, tab, input, p, mouse, phase, marks)
        }
        tab.text?.let { TextBox(ed, tab, it, style) }
    }
}

private fun polygonPreview(k: org.jetbrains.skia.Canvas, tab: Tab, input: CanvasInput, mouse: Offset?) {
    val style = input.shapeStyle()
    val paint = style.strokePaint()
    val pts = tab.polygon + listOfNotNull(mouse?.let(tab::toDoc).takeIf { !input.active })
    for (i in 1 until pts.size) k.drawLine(pts[i - 1].x, pts[i - 1].y, pts[i].x, pts[i].y, paint)
}

private fun DrawScope.pixelGrid(tab: Tab, p: Palette) {
    val c = (if (p.dark) Color.White else Color(0xFF2F5D78)).copy(alpha = 0.16f)
    val a = tab.toDoc(Offset.Zero)
    val b = tab.toDoc(Offset(size.width, size.height))
    val x0 = floor(a.x).toInt().coerceIn(0, tab.state.width)
    val x1 = floor(b.x).toInt().coerceIn(0, tab.state.width)
    val y0 = floor(a.y).toInt().coerceIn(0, tab.state.height)
    val y1 = floor(b.y).toInt().coerceIn(0, tab.state.height)
    val tl = tab.toScreen(x0.toFloat(), y0.toFloat())
    val br = tab.toScreen(x1.toFloat() + 1, y1.toFloat() + 1)
    for (x in x0..x1) tab.toScreen(x.toFloat(), 0f).x.let { drawLine(c, Offset(it, tl.y), Offset(it, br.y)) }
    for (y in y0..y1) tab.toScreen(0f, y.toFloat()).y.let { drawLine(c, Offset(tl.x, it), Offset(br.x, it)) }
}

private fun DrawScope.handle(at: Offset, p: Palette, round: Boolean = false) {
    val r = (if (TOUCH) 7.dp else 4.5.dp).toPx()
    val w = 1.5.dp.toPx()
    if (round) {
        drawCircle(Color.White, r * 1.15f, at)
        drawCircle(p.handle, r * 1.15f, at, style = Stroke(w))
    } else {
        drawRect(Color.White, at - Offset(r, r), Size(r * 2, r * 2))
        drawRect(p.handle, at - Offset(r, r), Size(r * 2, r * 2), style = Stroke(w))
    }
}

private val Palette.handle get() = if (dark) Color(0xFF4F7B93) else accent

private fun DrawScope.overlay(ed: Editor, tab: Tab, input: CanvasInput, p: Palette, mouse: Offset?, phase: Float, sheet: SkiaSheet) {
    val px = 1.dp.toPx()
    tab.selection?.let { sel ->
        drawSkia(sheet) { c ->
            val path = sel.path.transformed(Matrix33(tab.zoom, 0f, tab.pan.x, 0f, tab.zoom, tab.pan.y, 0f, 0f, 1f))
            val paint = Paint().apply { mode = PaintMode.STROKE; strokeWidth = px * 1.2f; isAntiAlias = true; color = 0xFFFFFFFF.toInt() }
            c.drawPath(path, paint)
            paint.color = 0xFF1F3F54.toInt()
            paint.pathEffect = org.jetbrains.skia.PathEffect.makeDash(floatArrayOf(6f * px, 6f * px), phase * px)
            c.drawPath(path, paint)
        }
    }
    // Com a ferramenta Texto, cada texto já colocado mostra que pode ser clicado.
    if (ed.tool == Tool.TEXT && tab.text == null) for (l in tab.state.layers) l.text?.takeIf { l.visible }?.let { b ->
        val a = tab.toScreen(b.x, b.y)
        drawRect(p.handle.copy(alpha = 0.75f), a, Size(b.w * tab.zoom, b.h * tab.zoom), style = Stroke(px, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * px, 4 * px))))
    }
    when (val f = tab.floating) {
        is Boxed -> {
            val b = f.box
            val c = listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1).map { (x, y) -> b.toDoc(x * b.w / 2, y * b.h / 2).let { tab.toScreen(it.x, it.y) } }
            for (i in 0..3) drawLine(p.handle, c[i], c[(i + 1) % 4], px * 1.2f)
            val top = b.toDoc(0f, -b.h / 2).let { tab.toScreen(it.x, it.y) }
            val rot = input.rotateHandle(tab, b)
            drawLine(p.handle, top, rot, px)
            handle(rot, p, round = true)
            input.boxHandles(tab, b).forEach { handle(it.at, p) }
        }
        is LineObject -> {
            val pts = f.points.map { tab.toScreen(it.x, it.y) }
            if (f.kind == ShapeKind.CURVE) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(4 * px, 4 * px))
                drawLine(p.handle, pts[0], pts[1], px, pathEffect = dash)
                drawLine(p.handle, pts[3], pts[2], px, pathEffect = dash)
            }
            pts.forEachIndexed { i, o -> handle(o, p, round = i != 0 && i != pts.lastIndex) }
        }
        null -> {}
    }
    tab.crop?.let { r ->
        val a = tab.toScreen(r.left, r.top)
        val b = tab.toScreen(r.right, r.bottom)
        val o = tab.toScreen(0f, 0f)
        val e = tab.toScreen(tab.state.width.toFloat(), tab.state.height.toFloat())
        val dim = Color(0xFF0F161C).copy(alpha = 0.5f)
        drawRect(dim, o, Size(e.x - o.x, a.y - o.y))
        drawRect(dim, Offset(o.x, b.y), Size(e.x - o.x, e.y - b.y))
        drawRect(dim, Offset(o.x, a.y), Size(a.x - o.x, b.y - a.y))
        drawRect(dim, Offset(b.x, a.y), Size(e.x - b.x, b.y - a.y))
        val line = Color.White.copy(alpha = 0.55f)
        for (i in 1..2) {
            val x = a.x + (b.x - a.x) * i / 3
            val y = a.y + (b.y - a.y) * i / 3
            drawLine(line, Offset(x, a.y), Offset(x, b.y), px)
            drawLine(line, Offset(a.x, y), Offset(b.x, y), px)
        }
        drawRect(Color.White, a, Size(b.x - a.x, b.y - a.y), style = Stroke(px * 1.5f))
        input.rectHandles(tab, r).forEach { handle(it.at, p) }
    }
    tab.quad?.let { q ->
        val c = q.map { tab.toScreen(it.x, it.y) }
        val sheet = androidx.compose.ui.graphics.Path().apply {
            moveTo(c[0].x, c[0].y)
            for (i in 1..3) lineTo(c[i].x, c[i].y)
            close()
        }
        clipPath(sheet, androidx.compose.ui.graphics.ClipOp.Difference) { drawRect(Color(0xFF0F161C).copy(alpha = 0.5f), tab.toScreen(0f, 0f), Size(tab.state.width * tab.zoom, tab.state.height * tab.zoom)) }
        // Linhas de terços em perspectiva: mostram se a folha está mesmo alinhada.
        fun lerp(a: Offset, b: Offset, t: Float) = a + (b - a) * t
        for (i in 1..2) {
            val t = i / 3f
            drawLine(Color.White.copy(alpha = 0.45f), lerp(c[0], c[1], t), lerp(c[3], c[2], t), px)
            drawLine(Color.White.copy(alpha = 0.45f), lerp(c[0], c[3], t), lerp(c[1], c[2], t), px)
        }
        drawPath(sheet, Color.White, style = Stroke(px * 3))
        drawPath(sheet, p.handle, style = Stroke(px * 1.4f))
        c.forEach {
            drawCircle(Color.White, 8.dp.toPx(), it)
            drawCircle(p.handle, 8.dp.toPx(), it, style = Stroke(px * 2.4f))
        }
    }
    if (!ed.fullscreen) input.canvasHandles(tab).forEach { handle(it.at, p) }
    input.resizing?.let { (w, h) ->
        drawRect(p.handle, tab.toScreen(0f, 0f), Size(w * tab.zoom, h * tab.zoom), style = Stroke(px * 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * px, 4 * px))))
    }
    if (ed.tool == Tool.RETOUCH && ed.retouch == Retouch.CLONE) {
        val src = ed.cloneSource
        val off = ed.cloneOffset
        val at = if (input.active && mouse != null && off != null) tab.toDoc(mouse).let { tab.toScreen(it.x - off.x, it.y - off.y) } else src?.let { tab.toScreen(it.x, it.y) }
        at?.let {
            val r = 8.dp.toPx()
            for ((c, w) in listOf(Color.White to px * 3, p.handle to px * 1.4f)) {
                drawLine(c, it - Offset(r, 0f), it + Offset(r, 0f), w)
                drawLine(c, it - Offset(0f, r), it + Offset(0f, r), w)
            }
        }
    }
    // Contorno do pincel sob o ponteiro.
    if (mouse != null && ed.tool in listOf(Tool.BRUSH, Tool.ERASER, Tool.RETOUCH, Tool.PENCIL) && ed.actions.adjust == null && !input.spaceDown) {
        val r = ed.size * tab.zoom / 2
        if (r > 3 * px) {
            drawCircle(Color.White.copy(alpha = 0.9f), r, mouse, style = Stroke(px * 2))
            drawCircle(Color(0xFF1F2A33), r, mouse, style = Stroke(px))
        }
    }
}

/** Editor de texto sobre a imagem, na mesma escala em que será gravado. */
@Composable
private fun TextBox(ed: Editor, tab: Tab, e: TextEdit, style: TextStyle) {
    val focus = remember(e) { FocusRequester() }
    val typing = LocalTyping.current
    val outer = LocalDensity.current
    val grip = with(outer) { (if (TOUCH) 20.dp else 9.dp).toPx() }
    var height by remember(e) { mutableFloatStateOf(0f) }
    LaunchedEffect(e) { focus.requestFocus() }
    val at = tab.toScreen(e.x, e.y)
    Box(Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }) {
        CompositionLocalProvider(LocalDensity provides Density(tab.zoom, 1f)) {
            var focused by remember { mutableStateOf(false) }
            DisposableEffect(e) { onDispose { if (focused) typing(-1) } }
            BasicTextField(
                e.value, { e.value = it }, textStyle = style, cursorBrush = SolidColor(Color(ed.color1)),
                modifier = Modifier.width(e.w.dp).background(if (ed.textStyle.background) Color(ed.color2) else Color.Transparent)
                    .onSizeChanged { height = it.height.toFloat() }.focusRequester(focus).onFocusChanged {
                        if (it.isFocused != focused) {
                            focused = it.isFocused
                            typing(if (focused) 1 else -1)
                        }
                    },
            )
        }
    }
    // Moldura: arrastar a borda move; a alça da direita muda a largura.
    val w = e.w * tab.zoom
    val color = if (pal.dark) Color(0xFF4F7B93) else pal.accent
    fun Modifier.mover(resize: Boolean) = pointerInput(e, resize) {
        detectDragGestures { c, d ->
            c.consume()
            if (resize) e.w = (e.w + d.x / tab.zoom).coerceAtLeast(ed.textStyle.size.toFloat()) else {
                e.x += d.x / tab.zoom
                e.y += d.y / tab.zoom
            }
        }
    }
    @Composable
    fun strip(x: Float, y: Float, sw: Float, sh: Float, resize: Boolean = false) = with(outer) {
        Box(
            Modifier.offset { IntOffset((at.x + x).roundToInt(), (at.y + y).roundToInt()) }.size(sw.toDp(), sh.toDp())
                .cursorIcon(if (resize) Cursor.E_RESIZE_CURSOR else Cursor.MOVE_CURSOR).mover(resize),
        )
    }
    Canvas(Modifier.offset { IntOffset((at.x - 4).roundToInt(), (at.y - 4).roundToInt()) }.size(with(outer) { (w + 8).toDp() }, with(outer) { (height + 8).toDp() })) {
        drawRect(color, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx()))))
        drawRect(Color.White, Offset(size.width - 4.dp.toPx(), size.height / 2 - 8.dp.toPx()), Size(5.dp.toPx(), 16.dp.toPx()))
        drawRect(color, Offset(size.width - 4.dp.toPx(), size.height / 2 - 8.dp.toPx()), Size(5.dp.toPx(), 16.dp.toPx()), style = Stroke(1.dp.toPx()))
    }
    strip(-grip, -grip, w + grip * 2, grip)
    strip(-grip, height, w + grip * 2, grip)
    strip(-grip, 0f, grip, abs(height))
    strip(w, 0f, grip, abs(height), resize = true)
}

/**
 * Toque: um dedo usa a ferramenta; dois dedos movem a visão e dão zoom. O traço só começa quando o
 * dedo anda ou demora um instante, para que o segundo dedo de uma pinça não deixe um ponto na imagem.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.touchInput(ed: Editor, tab: Tab, input: CanvasInput, onFinger: (Offset?) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = true)
        val start = down.uptimeMillis
        val slop = viewConfiguration.touchSlop
        var drawing = false
        var multi = false
        var last = down.position
        fun mods() = ed.touchMods
        while (true) {
            val e = awaitPointerEvent()
            val pressed = e.changes.filter { it.pressed }
            if (pressed.size >= 2) {
                if (drawing) {
                    input.cancel()
                    drawing = false
                }
                multi = true
                onFinger(null)
                val zoom = e.calculateZoom()
                val pan = e.calculatePan()
                val c = e.calculateCentroid(useCurrent = true)
                if (zoom != 1f && c.isSpecified) tab.zoomTo(tab.zoom * zoom, c)
                tab.pan = tab.pan + pan
                tab.clampPan()
                e.changes.forEach { it.consume() }
                continue
            }
            if (pressed.isEmpty()) {
                val up = e.changes.firstOrNull()?.position ?: last
                if (!multi) {
                    if (!drawing) input.press(down.position, 0, mods())
                    input.release(up, mods())
                    // A origem do clone vale para o próximo traço: o seletor volta sozinho.
                    if (mods().alt && ed.tool == Tool.RETOUCH) ed.touchMods = Mods(ed.touchMods.shift, ed.touchMods.ctrl, false)
                }
                e.changes.forEach { it.consume() }
                onFinger(null)
                break
            }
            if (multi) {
                e.changes.forEach { it.consume() }
                continue
            }
            val c = pressed[0]
            last = c.position
            if (!drawing && ((c.position - down.position).getDistance() > slop / 2 || c.uptimeMillis - start > 90)) {
                input.press(down.position, 0, mods())
                drawing = true
            }
            if (drawing) {
                onFinger(c.position)
                ed.cursor = tab.toDoc(c.position)
                input.drag(c.historical.map { it.position } + c.position, mods())
            }
            c.consume()
        }
    }
}
