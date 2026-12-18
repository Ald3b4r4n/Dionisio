package app.dionisio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatAlignRight
import androidx.compose.material.icons.automirrored.outlined.RotateLeft
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.FormatAlignCenter
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.HighlightAlt
import androidx.compose.material.icons.outlined.Interests
import androidx.compose.material.icons.outlined.LooksOne
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dionisio.engine.Boxed
import app.dionisio.engine.BrushKind
import app.dionisio.engine.Depth
import app.dionisio.engine.Document
import app.dionisio.engine.FillKind
import app.dionisio.engine.LineObject
import app.dionisio.engine.ShapeKind
import app.dionisio.engine.ShapeStyle
import app.dionisio.engine.StrokeKind
import app.dionisio.engine.StrokeSession
import app.dionisio.engine.path
import kotlin.math.roundToInt
import kotlin.math.sin
import org.jetbrains.skia.Point
import org.jetbrains.skia.Rect

private val Eraser: ImageVector by lazy {
    ImageVector.Builder("Borracha", 24.dp, 24.dp, 24f, 24f).addPath(
        addPathNodes("M14.6 4.2 L20 9.6 C20.8 10.4 20.8 11.5 20 12.3 L13.3 19 H8.4 L4 14.6 C3.2 13.8 3.2 12.7 4 11.9 L11.8 4.2 C12.6 3.4 13.8 3.4 14.6 4.2 Z M8 8 L16.2 16.2 M13.3 19 H20.5"),
        stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()
}

val Tool.icon: ImageVector
    get() = when (this) {
        Tool.SELECT -> Icons.Outlined.HighlightAlt
        Tool.LASSO -> Icons.Outlined.Gesture
        Tool.WAND -> Icons.Outlined.AutoFixHigh
        Tool.CROP -> Icons.Outlined.Crop
        Tool.STRAIGHTEN -> Icons.Outlined.DocumentScanner
        Tool.PENCIL -> Icons.Outlined.Edit
        Tool.BRUSH -> Icons.Outlined.Brush
        Tool.ERASER -> Eraser
        Tool.FILL -> Icons.Outlined.FormatColorFill
        Tool.GRADIENT -> Icons.Outlined.Gradient
        Tool.PICKER -> Icons.Outlined.Colorize
        Tool.TEXT -> Icons.Outlined.Title
        Tool.SHAPE -> Icons.Outlined.Interests
        Tool.STEP -> Icons.Outlined.LooksOne
        Tool.RETOUCH -> Icons.Outlined.BlurOn
        Tool.ZOOM -> Icons.Outlined.ZoomIn
        Tool.HAND -> Icons.Outlined.PanTool
    }

private val groups = listOf(
    listOf(Tool.SELECT, Tool.LASSO, Tool.WAND, Tool.CROP, Tool.STRAIGHTEN),
    listOf(Tool.PENCIL, Tool.BRUSH, Tool.ERASER, Tool.FILL, Tool.GRADIENT, Tool.PICKER),
    listOf(Tool.TEXT, Tool.SHAPE, Tool.STEP, Tool.RETOUCH),
    listOf(Tool.ZOOM, Tool.HAND),
)

/** Trilho de ferramentas à esquerda, com as duas cores ao pé. */
@Composable
fun ToolRail(ed: Editor, modifier: Modifier = Modifier) {
    Column(modifier.width(54.dp).fillMaxHeight().background(pal.panel).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.weight(1f)) {
            // Em telas baixas os botões encolhem um pouco para caberem todos; só depois disso a lista rola.
            val lines = groups.size - 1
            val gap = if (maxHeight < 640.dp) 1.dp else 2.dp
            val size = ((maxHeight - 7.dp * lines) / Tool.entries.size - gap).coerceIn(27.dp, 33.dp)
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(gap)) {
                groups.forEachIndexed { i, g ->
                    if (i > 0) Box(Modifier.padding(vertical = if (size < 33.dp) 2.dp else 4.dp).width(24.dp).height(1.dp).background(pal.line))
                    g.forEach { t -> IconBtn(t.icon, "${t.label} (${t.key})", selected = ed.tool == t, size = size, help = t.help, side = Side.RIGHT) { ed.chooseTool(t) } }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Tip("Cor 1 e Cor 2", side = Side.RIGHT) {
            Box(Modifier.size(40.dp)) {
                Box(Modifier.align(Alignment.BottomEnd)) { ColorChip(Color(ed.color2), 25.dp) { ed.editingSecond = true; ed.sidePanel = true } }
                ColorChip(Color(ed.color1), 25.dp) { ed.editingSecond = false; ed.sidePanel = true }
            }
        }
    }
}

@Composable
private fun ColorChip(c: Color, size: Dp, onClick: () -> Unit) =
    Box(Modifier.size(size).clip(RoundedCornerShape(7.dp)).background(c).border(1.dp, pal.faint, RoundedCornerShape(7.dp)).border(2.5.dp, pal.card, RoundedCornerShape(7.dp)).clickable(onClick = onClick))

// ---- Barra de opções

private val fonts: List<String> by lazy { fontFamilies() }

/** Amostra feita pelo próprio motor de pincéis. */
@Composable
private fun BrushSample(b: BrushKind) {
    val ink = pal.ink.toArgb()
    val img: ImageBitmap = remember(b, ink) {
        val d = Document.blank(176, 44, Depth.EIGHT, null)
        val s = StrokeSession(d.state, Depth.EIGHT, b, 15f, ink, if (b == BrushKind.MARKER) 0.5f else 1f, null)
        s.extend(List(34) { i -> Point(14f + i * 4.5f, 22f + sin(i / 5.2f) * 10f) })
        s.finish().flatten(Depth.EIGHT).toBitmap()
    }
    Canvas(Modifier.size(88.dp, 22.dp)) { drawImage(img, dstSize = androidx.compose.ui.unit.IntSize(size.width.roundToInt(), size.height.roundToInt())) }
}

@Composable
fun ShapeIcon(kind: ShapeKind, size: Dp = 20.dp, color: Color = pal.ink) {
    val sheet = rememberSkiaSheet()
    Canvas(Modifier.size(size)) {
        val m = 2.dp.toPx()
        val r = Rect(m, m, this.size.width - m, this.size.height - m)
        val st = ShapeStyle(width = 1.5.dp.toPx(), strokeColor = color.toArgb())
        drawSkia(sheet) { c ->
            when (kind) {
                ShapeKind.CURVE -> LineObject(kind, st, listOf(Point(r.left, r.bottom), Point(r.left + r.width * 0.1f, r.top - 4), Point(r.right - r.width * 0.1f, r.bottom + 4), Point(r.right, r.top))).draw(c)
                ShapeKind.LINE, ShapeKind.ARROW_LINE -> LineObject.of(kind, st, Point(r.left, r.bottom), Point(r.right, r.top)).draw(c)
                ShapeKind.POLYGON -> c.drawPath(
                    org.jetbrains.skia.PathBuilder().addPoly(arrayOf(Point(r.left, r.top + r.height * 0.35f), Point(r.left + r.width * 0.55f, r.top), Point(r.right, r.top + r.height * 0.45f), Point(r.left + r.width * 0.7f, r.bottom), Point(r.left + r.width * 0.2f, r.bottom - r.height * 0.1f)), true).detach(), st.strokePaint(),
                )
                else -> {
                    val tall = if (kind == ShapeKind.RECT || kind == ShapeKind.ROUND_RECT || kind == ShapeKind.OVAL) r.height * 0.12f else 0f
                    c.drawPath(kind.path(Rect(r.left, r.top + tall, r.right, r.bottom - tall)), st.strokePaint())
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShapePicker(ed: Editor) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.hint("Forma a desenhar").clip(RoundedCornerShape(8.dp)).background(pal.card).border(1.dp, if (open) pal.accent else pal.line, RoundedCornerShape(8.dp)).clickable { open = true }.padding(start = 9.dp, end = 3.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShapeIcon(ed.shape)
            Text(ed.shape.label, Modifier.padding(start = 8.dp).width(148.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp), tint = pal.soft)
        }
        Popup(open, { open = false }, 250.dp) {
            FlowRow(Modifier.width(250.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                ShapeKind.entries.forEach { k ->
                    Tip(k.label, help = k.help, side = Side.RIGHT) {
                        Box(
                            Modifier.size(37.dp).clip(RoundedCornerShape(8.dp)).background(if (k == ed.shape) pal.ice else Color.Transparent).clickable { ed.actions.commitAll(); ed.shape = k; open = false },
                            contentAlignment = Alignment.Center,
                        ) { ShapeIcon(k, 22.dp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Mini(label: String, help: Help? = Guide[label], content: @Composable () -> Unit) {
    Row(Modifier.hint(label, help), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = pal.soft)
        content()
    }
}

@Composable
private fun PercentSlide(label: String, value: Float, min: Float = 0f, onChange: (Float) -> Unit) = Mini(label) {
    Slide(value, min..1f, Modifier.width(96.dp), onChange = onChange)
    Text("${(value * 100).roundToInt()}%", Modifier.width(36.dp), style = MaterialTheme.typography.bodySmall)
}

/** Opções da ferramenta atual; com um objeto solto, também as ações sobre ele. */
@Composable
fun OptionsBar(ed: Editor, input: CanvasInput, modifier: Modifier = Modifier) {
    val act = ed.actions
    Row(
        modifier.fillMaxWidth().height(48.dp).background(pal.panel).horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(ed.tool.label, Modifier.hint(ed.tool.label, ed.tool.help, ed.tool.key), style = MaterialTheme.typography.titleSmall)
        VLine()
        val tab = ed.tab
        when (ed.tool) {
            Tool.BRUSH -> Picker(BrushKind.entries, ed.brush, Modifier.hint("Tipo de pincel").width(250.dp), { it.label }, leading = { BrushSample(it) }, help = { it.help }) { ed.brush = it }
            Tool.SHAPE -> {
                ShapePicker(ed)
                Picker(StrokeKind.entries, ed.shapeStyle.stroke, Modifier.hint("Contorno da forma").width(122.dp), { it.label }) { ed.shapeStyle = ed.shapeStyle.copy(stroke = it) }
                if (!ed.shape.isLine) Picker(FillKind.entries, ed.shapeStyle.fill, Modifier.hint("Preenchimento da forma").width(158.dp), { it.label }) { ed.shapeStyle = ed.shapeStyle.copy(fill = it) }
            }
            Tool.RETOUCH -> Segmented(Retouch.entries.map { it to it.label }, ed.retouch, help = { it.help }) { ed.retouch = it }
            Tool.GRADIENT -> {
                Segmented(listOf(false to "Linear", true to "Radial"), ed.gradientRadial) { ed.gradientRadial = it }
                Segmented(listOf(false to "Cor 1 → Cor 2", true to "Cor 1 → transparente"), ed.gradientToTransparent) { ed.gradientToTransparent = it }
            }
            Tool.CROP -> {
                val w = tab?.state?.width ?: 1
                val h = tab?.state?.height ?: 1
                val ratios = listOf("Livre" to null, "Original" to w.toFloat() / h, "Quadrado 1:1" to 1f, "Foto 3:2" to 1.5f, "Foto 2:3" to 2 / 3f, "4:3" to 4 / 3f, "3:4" to 0.75f, "Vídeo 16:9" to 16 / 9f, "Vertical 9:16" to 9 / 16f, "Post 4:5" to 0.8f, "Documento A4" to 210 / 297f)
                Mini("Proporção") {
                    Picker(ratios, ratios.firstOrNull { it.second == ed.cropRatio } ?: ratios[0], Modifier.width(150.dp), { it.first }, help = { Guide[it.first] }) {
                        ed.cropRatio = it.second
                        tab?.let(input::applyRatio)
                    }
                }
                tab?.crop?.let { Text("${it.width.roundToInt()} × ${it.height.roundToInt()} px", color = pal.soft) }
                // No celular estes botões ficam sobre a imagem, sempre à vista.
                if (!TOUCH) {
                    AppButton("Cortar", icon = Icons.Outlined.Check, kind = Btn.PRIMARY) { act.crop() }
                    AppButton("Cancelar", kind = Btn.GHOST) { ed.backToPreviousTool() }
                }
            }
            Tool.STRAIGHTEN -> {
                val ratios = listOf("Medida da folha" to null, "A4 em pé" to 210 / 297f, "A4 deitada" to 297 / 210f, "Carta em pé" to 216 / 279f, "Folha quadrada" to 1f)
                Text("Leve cada ponto a um canto da folha", color = pal.soft)
                Mini("Formato da folha") { Picker(ratios, ratios.first { it.second == ed.sheetRatio }, Modifier.width(150.dp), { it.first }) { ed.sheetRatio = it.second } }
                AppButton("Achar a folha", icon = Icons.Outlined.AutoFixHigh) {
                    val t = tab ?: return@AppButton
                    val q = app.dionisio.engine.Geometry.findSheet(t.state)
                    if (q != null) t.quad = q else ed.toast("Não achei a folha sozinho: leve os pontos até os cantos")
                    t.changed()
                }
                if (!TOUCH) {
                    AppButton("Endireitar", icon = Icons.Outlined.Check, kind = Btn.PRIMARY) { act.straighten() }
                    AppButton("Cancelar", kind = Btn.GHOST) { ed.backToPreviousTool() }
                }
            }
            Tool.STEP -> {
                Mini("Próximo número") { NumberField(ed.stepNumber.toFloat(), 1f..999f, Modifier.width(72.dp)) { ed.stepNumber = it.roundToInt() } }
                AppButton("Recomeçar do 1", enabled = ed.stepNumber != 1) { act.commitFloating(); ed.stepNumber = 1 }
            }
            Tool.TEXT -> {
                val o = ed.textStyle
                Picker(fonts, o.font, Modifier.hint("Fonte").width(190.dp), { it }) { ed.textStyle = o.copy(font = it) }
                NumberField(o.size.toFloat(), 4f..1000f, Modifier.hint("Tamanho do texto").width(82.dp), "px", live = true) { ed.textStyle = o.copy(size = it.roundToInt()) }
                Row {
                    IconBtn(Icons.Outlined.FormatBold, "Negrito", selected = o.bold) { ed.textStyle = o.copy(bold = !o.bold) }
                    IconBtn(Icons.Outlined.FormatItalic, "Itálico", selected = o.italic) { ed.textStyle = o.copy(italic = !o.italic) }
                    IconBtn(Icons.Outlined.FormatUnderlined, "Sublinhado", selected = o.underline) { ed.textStyle = o.copy(underline = !o.underline) }
                    IconBtn(Icons.Outlined.FormatStrikethrough, "Tachado", selected = o.strike) { ed.textStyle = o.copy(strike = !o.strike) }
                }
                Row {
                    IconBtn(Icons.AutoMirrored.Outlined.FormatAlignLeft, "Alinhar à esquerda", selected = o.align == 0) { ed.textStyle = o.copy(align = 0) }
                    IconBtn(Icons.Outlined.FormatAlignCenter, "Centralizar", selected = o.align == 1) { ed.textStyle = o.copy(align = 1) }
                    IconBtn(Icons.AutoMirrored.Outlined.FormatAlignRight, "Alinhar à direita", selected = o.align == 2) { ed.textStyle = o.copy(align = 2) }
                }
                Toggle("Fundo na Cor 2", o.background) { ed.textStyle = o.copy(background = it) }
            }
            Tool.SELECT, Tool.LASSO -> {
                Toggle("Seleção transparente", ed.transparentSelection) { ed.transparentSelection = it }
                AppButton("Selecionar tudo") { act.selectAll() }
                AppButton("Tirar seleção", icon = Icons.Outlined.Close, enabled = tab?.selection != null) { act.deselect() }
                AppButton("Inverter", enabled = tab?.selection != null) { act.invertSelection() }
                AppButton("Cortar na seleção", icon = Icons.Outlined.Crop, enabled = tab?.selection != null) { act.crop() }
            }
            Tool.ZOOM -> {
                AppButton("100%") { tab?.zoomTo(1f) }
                AppButton("Ajustar à janela") { tab?.fit(Tab.MAX_ZOOM) }
            }
            Tool.PICKER -> Text("Clique com o botão esquerdo para a Cor 1 e com o direito para a Cor 2", color = pal.soft)
            Tool.HAND -> Text("Arraste para mover a visão. Com qualquer ferramenta, segure Espaço ou o botão do meio", color = pal.soft)
            else -> {}
        }
        if (ed.tool in listOf(Tool.PENCIL, Tool.BRUSH, Tool.ERASER, Tool.SHAPE, Tool.STEP, Tool.RETOUCH)) {
            Mini(if (ed.tool == Tool.SHAPE) "Contorno" else "Tamanho") {
                // Curva quadrática: precisão nos tamanhos pequenos.
                Slide(kotlin.math.sqrt(ed.size / Editor.MAX_SIZE.toFloat()), 0.04f..1f, Modifier.width(120.dp)) { ed.size = (it * it * Editor.MAX_SIZE).roundToInt() }
                NumberField(ed.size.toFloat(), 1f..Editor.MAX_SIZE.toFloat(), Modifier.width(78.dp), "px") { ed.size = it.roundToInt() }
            }
        }
        if (ed.tool == Tool.RETOUCH) {
            if (ed.retouch == Retouch.RESTORE) Segmented(listOf(false to "Voltar ao começo", true to "Voltar a última mudança"), ed.restoreLast) { ed.restoreLast = it }
            if (ed.retouch == Retouch.BLUR || ed.retouch == Retouch.PIXELATE) PercentSlide("Intensidade", ed.strength) { ed.strength = it }
            Text(ed.retouch.about, style = MaterialTheme.typography.bodySmall, color = pal.soft)
        }
        if (ed.tool in listOf(Tool.BRUSH, Tool.ERASER, Tool.FILL, Tool.GRADIENT, Tool.SHAPE)) PercentSlide("Opacidade", ed.opacity, 0.01f) { ed.opacity = it }
        if (ed.tool in listOf(Tool.FILL, Tool.WAND)) {
            PercentSlide("Tolerância", ed.tolerance) { ed.tolerance = it }
            Toggle("Só área contínua", ed.contiguous) { ed.contiguous = it }
        }
        if (ed.tool == Tool.WAND) {
            AppButton("Remover fundo de cor lisa", icon = Icons.Outlined.AutoFixHigh) { act.removeBackground() }
            AppButton("Tirar seleção", icon = Icons.Outlined.Close, enabled = tab?.selection != null) { act.deselect() }
            AppButton("Cortar na seleção", enabled = tab?.selection != null) { act.crop() }
        }
        if (TOUCH) TouchModifiers(ed)
        val f = tab?.floating
        if (f != null) {
            VLine()
            if (f is Boxed) Row {
                IconBtn(Icons.AutoMirrored.Outlined.RotateLeft, "Girar 90° à esquerda") { act.rotate(-1) }
                IconBtn(Icons.AutoMirrored.Outlined.RotateRight, "Girar 90° à direita") { act.rotate(1) }
                IconBtn(Icons.Outlined.Flip, "Inverter na horizontal") { act.flip(true) }
                IconBtn(Icons.Outlined.Flip, "Inverter na vertical", Modifier.rotate(90f)) { act.flip(false) }
            }
            if (!TOUCH) {
                AppButton("Fixar", icon = Icons.Outlined.Check, kind = Btn.PRIMARY) { act.commitFloating() }
                IconBtn(Icons.Outlined.Close, "Descartar (Esc)") { act.cancelFloating() }
            }
        }
    }
}

/**
 * No celular não há Shift, Ctrl nem Alt. Estes botões fazem o papel deles e ficam
 * ligados até serem desligados, exceto a origem do clone, que vale para um toque.
 */
@Composable
private fun TouchModifiers(ed: Editor) {
    val m = ed.touchMods
    fun set(shift: Boolean = m.shift, ctrl: Boolean = m.ctrl, alt: Boolean = m.alt) { ed.touchMods = Mods(shift, ctrl, alt) }
    when (ed.tool) {
        Tool.SELECT, Tool.LASSO, Tool.WAND -> {
            VLine()
            val mode = if (m.shift) 1 else if (m.alt) 2 else 0
            Segmented(listOf(0 to "Nova", 1 to "Somar", 2 to "Tirar"), mode, help = { Guide[listOf("Seleção nova", "Somar à seleção", "Tirar da seleção")[it]] }) { set(shift = it == 1, alt = it == 2) }
            if (ed.tool != Tool.WAND) Toggle("Mover uma cópia", m.ctrl) { set(ctrl = it) }
        }
        Tool.SHAPE, Tool.GRADIENT, Tool.CROP, Tool.PENCIL, Tool.BRUSH, Tool.ERASER -> {
            VLine()
            Toggle(if (ed.tool == Tool.SHAPE || ed.tool == Tool.CROP) "Proporção presa" else "Linha reta", m.shift) { set(shift = it) }
        }
        Tool.RETOUCH -> if (ed.retouch == Retouch.CLONE) {
            VLine()
            AppButton(if (m.alt) "Toque na origem…" else "Marcar origem", kind = if (m.alt) Btn.PRIMARY else Btn.SOFT, help = Guide["Marcar origem"]) { set(alt = !m.alt) }
        }
        else -> {}
    }
}

/** Nome curto, que cabe embaixo do ícone. */
val Tool.short: String
    get() = when (this) {
        Tool.SELECT -> "Selecionar"
        Tool.LASSO -> "Laço"
        Tool.WAND -> "Varinha"
        Tool.STRAIGHTEN -> "Endireitar"
        Tool.BRUSH -> "Pincel"
        Tool.FILL -> "Balde"
        Tool.PICKER -> "Pegar cor"
        Tool.STEP -> "Números"
        Tool.HAND -> "Mover"
        else -> label
    }

/** Faixa de ferramentas do celular: rola para o lado, com as cores no começo e o nome de cada uma. */
@Composable
fun ToolStrip(ed: Editor, modifier: Modifier = Modifier) {
    val at = rememberScrollState()
    val cell = 62.dp
    val step = with(LocalDensity.current) { cell.toPx() }
    // A ferramenta escolhida em outro lugar também aparece marcada na faixa.
    LaunchedEffect(ed.tool) { at.animateScrollTo(((groups.flatten().indexOf(ed.tool) + 1.5f) * step - at.viewportSize / 2).roundToInt().coerceAtLeast(0)) }
    Box(modifier.fillMaxWidth().background(pal.panel)) {
        Row(Modifier.horizontalScroll(at).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Tip("Cor 1 e Cor 2", Modifier.padding(end = 6.dp), side = Side.ABOVE) {
                Box(Modifier.size(46.dp)) {
                    Box(Modifier.align(Alignment.BottomEnd)) { ColorChip(Color(ed.color2), 28.dp) { ed.editingSecond = true; ed.layersFirst = false; ed.sidePanel = true } }
                    ColorChip(Color(ed.color1), 28.dp) { ed.editingSecond = false; ed.layersFirst = false; ed.sidePanel = true }
                }
            }
            groups.forEachIndexed { i, g ->
                if (i > 0) Box(Modifier.padding(horizontal = 3.dp).width(1.dp).height(30.dp).background(pal.line))
                g.forEach { t -> LabelBtn(t.icon, t.short, Modifier.width(cell), ed.tool == t, help = t.help) { ed.chooseTool(t) } }
            }
        }
        // Sinal de que há mais ferramentas para o lado.
        if (at.canScrollBackward) Box(Modifier.align(Alignment.CenterStart).width(30.dp).height(52.dp).background(Brush.horizontalGradient(listOf(pal.panel, pal.panel.copy(alpha = 0f)))), contentAlignment = Alignment.CenterStart) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, null, Modifier.size(20.dp), tint = pal.accent)
        }
        if (at.canScrollForward) Box(Modifier.align(Alignment.CenterEnd).width(30.dp).height(52.dp).background(Brush.horizontalGradient(listOf(pal.panel.copy(alpha = 0f), pal.panel))), contentAlignment = Alignment.CenterEnd) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), tint = pal.accent)
        }
    }
}

/** Ferramentas em grupos com título, para a lista completa. */
val toolSections: List<Pair<String, List<Tool>>> = listOf("Marcar e cortar", "Pintar", "Escrever e corrigir", "Ver").zip(groups)
