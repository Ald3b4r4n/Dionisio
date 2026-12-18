package app.dionisio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerticalAlignBottom
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dionisio.engine.Adjust
import app.dionisio.engine.Depth
import app.dionisio.engine.Effect
import app.dionisio.engine.Filters
import app.dionisio.engine.LINEAR
import app.dionisio.engine.Layer
import app.dionisio.engine.LayerBlend
import app.dionisio.engine.Look
import app.dionisio.engine.LookGroup
import app.dionisio.engine.Tiles
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkImage

@Composable
fun SidePanel(ed: Editor, tab: Tab, modifier: Modifier = Modifier) {
    val adjust = ed.actions.adjust
    val frame = remember { Frame() }
    CompositionLocalProvider(LocalFrame provides frame) { Column((if (TOUCH) modifier.fillMaxWidth() else modifier.width(288.dp).fillMaxHeight()).onGloballyPositioned { frame.at = it }.background(pal.panel)) {
        if (adjust != null) {
            AdjustView(ed, tab, adjust)
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (!ed.layersFirst) {
                    ColorSection(ed)
                    Divider()
                }
                LayerSection(ed, tab)
                Divider()
                HistorySection(ed, tab)
                if (ed.layersFirst) {
                    Divider()
                    ColorSection(ed)
                }
            }
        }
    } }
}

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))

// ---- Cores

private val paletteColors = listOf(
    0xFF000000, 0xFF4A5560, 0xFF8C9298, 0xFF7A2E2A, 0xFFC8412F, 0xFFE8833A, 0xFFF2C14E, 0xFF5B8C4A, 0xFF2E7D86, 0xFF2F5D78,
    0xFFFFFFFF, 0xFFF6F1E6, 0xFFD9D0BF, 0xFFB08968, 0xFFF3B6A8, 0xFFF9D9A7, 0xFFCFE3B4, 0xFFA9CBDD, 0xFF6F86C9, 0xFF6B4E8E,
).map { it.toInt() }

private fun hsv(c: Int): FloatArray = rgbToHsv(c shr 16 and 255, c shr 8 and 255, c and 255)

/** Arraste contínuo com posição normalizada de 0 a 1 nos dois eixos. */
private fun Modifier.scrub(onChange: (Float, Float) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        val d = awaitFirstDown()
        fun at(o: Offset) = onChange((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f))
        at(d.position)
        d.consume()
        while (true) {
            val e = awaitPointerEvent()
            val c = e.changes.first()
            if (!c.pressed) break
            at(c.position)
            c.consume()
        }
    }
}

@Composable
private fun ColorSection(ed: Editor) {
    val color = if (ed.editingSecond) ed.color2 else ed.color1
    fun set(c: Int) {
        val v = c or 0xFF000000.toInt()
        if (ed.editingSecond) ed.color2 = v else ed.color1 = v
    }
    // O matiz sobrevive ao cinza e ao preto, onde ele deixa de existir no RGB.
    var h by remember { mutableFloatStateOf(hsv(color)[0]) }
    var s by remember { mutableFloatStateOf(hsv(color)[1]) }
    var v by remember { mutableFloatStateOf(hsv(color)[2]) }
    if (hsvToRgb(h, s, v) != color) hsv(color).let { n ->
        if (n[1] > 0f && n[2] > 0f) h = n[0]
        s = n[1]
        v = n[2]
    }
    val put by rememberUpdatedState<(Float, Float, Float) -> Unit>({ nh, ns, nv ->
        h = nh
        s = ns
        v = nv
        set(hsvToRgb(nh, ns, nv))
    })
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorTab("Cor 1", ed.color1, !ed.editingSecond, Modifier.weight(1f)) { ed.editingSecond = false }
            ColorTab("Cor 2", ed.color2, ed.editingSecond, Modifier.weight(1f)) { ed.editingSecond = true }
            IconBtn(Icons.Outlined.SwapHoriz, "Trocar as cores (X)", side = Side.LEFT) { ed.color1 = ed.color2.also { ed.color2 = ed.color1 } }
        }
        val pure = Color(hsvToRgb(h, 1f, 1f))
        Canvas(Modifier.hint("Escolher a cor", side = Side.LEFT).fillMaxWidth().height(116.dp).clip(RoundedCornerShape(10.dp)).scrub { x, y -> put(h, x, 1 - y) }) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, pure)))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val o = Offset((s * size.width).coerceIn(6f, size.width - 6f), ((1 - v) * size.height).coerceIn(6f, size.height - 6f))
            drawCircle(Color.White, 7.dp.toPx(), o, style = Stroke(2.5.dp.toPx()))
            drawCircle(Color.Black.copy(alpha = 0.45f), 8.5.dp.toPx(), o, style = Stroke(1.dp.toPx()))
        }
        Canvas(Modifier.hint("Faixa de cores", side = Side.LEFT).fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).scrub { x, _ -> put(min(x, 0.9999f), if (s == 0f) 1f else s, if (v == 0f) 1f else v) }) {
            drawRect(Brush.horizontalGradient(List(13) { Color(hsvToRgb(it / 12f, 0.85f, 0.95f)) }))
            val o = Offset((h * size.width).coerceIn(7f, size.width - 7f), size.height / 2)
            drawCircle(Color.White, size.height / 2 - 1, o, style = Stroke(2.5.dp.toPx()))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            var hex by remember(color) { mutableStateOf("%06X".format(color and 0xFFFFFF)) }
            fun commit() {
                val t = hex.trim().removePrefix("#")
                val full = if (t.length == 3) t.map { "$it$it" }.joinToString("") else t
                full.takeIf { it.length == 6 }?.toIntOrNull(16)?.let(::set) ?: run { hex = "%06X".format(color and 0xFFFFFF) }
            }
            Field(hex, Modifier.hint("Código da cor", side = Side.LEFT).width(78.dp), onEnter = ::commit, onFocusLost = ::commit) { hex = it.take(7) }
            listOf("R" to 16, "G" to 8, "B" to 0).forEach { (n, shift) ->
                NumberField((color shr shift and 255).toFloat(), 0f..255f, Modifier.weight(1f).hint("Vermelho, verde e azul", side = Side.LEFT), n) { set((color and (255 shl shift).inv()) or (it.roundToInt() shl shift)) }
            }
        }
        for (row in paletteColors.chunked(10)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            row.forEach { c -> Swatch(Color(c), 21.dp, selected = c == color) { set(c) } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.5.dp), verticalAlignment = Alignment.CenterVertically) {
            Tip("Guardar a cor atual", side = Side.LEFT) {
                Box(Modifier.size(21.dp).clip(RoundedCornerShape(11.dp)).border(1.dp, pal.faint, RoundedCornerShape(11.dp)).clickable { ed.addCustomColor(color) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(14.dp), tint = pal.soft)
                }
            }
            if (ed.customColors.isEmpty()) Text("Guarde aqui as cores que você usa", style = MaterialTheme.typography.labelSmall, color = pal.faint)
            ed.customColors.take(9).forEach { c -> Swatch(Color(c), 21.dp, selected = c == color) { set(c) } }
        }
    }
}

@Composable
private fun ColorTab(label: String, c: Int, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.hint(label, side = Side.LEFT).clip(RoundedCornerShape(9.dp)).background(if (on) pal.ice else Color.Transparent).border(1.dp, if (on) pal.accent else pal.line, RoundedCornerShape(9.dp)).clickable(onClick = onClick).padding(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(Color(c)).border(1.dp, pal.ink.copy(alpha = 0.2f), RoundedCornerShape(6.dp)))
        Text(label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

// ---- Camadas

/** Miniatura atualizada com folga, na thread da interface: os pixels podem ser liberados por ela. */
@Composable
private fun Thumb(tab: Tab, tiles: Tiles, size: Dp) {
    var img by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(tiles) {
        if (img != null) delay(350)
        if (!tab.transient) img = thumbnail(tiles, 96)
    }
    Box(Modifier.size(size, size * 0.75f).clip(RoundedCornerShape(5.dp)).background(pal.checkB).border(1.dp, pal.line, RoundedCornerShape(5.dp))) {
        img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

private fun thumbnail(t: Tiles, side: Int): ImageBitmap {
    val k = min(1f, side.toFloat() / max(t.width, t.height))
    return Depth.EIGHT.surface(max(1, (t.width * k).roundToInt()), max(1, (t.height * k).roundToInt())).use { s ->
        s.canvas.scale(k, k)
        t.draw(s.canvas, null, LINEAR)
        s.makeImageSnapshot().use { it.toBitmap() }
    }
}

@Composable
private fun LayerSection(ed: Editor, tab: Tab) {
    tab.version
    val st = tab.state
    val act = ed.actions
    Column(Modifier.hint("Camadas", side = Side.LEFT).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Camadas", Modifier.weight(1f))
            IconBtn(Icons.Outlined.Add, "Nova camada (Ctrl+Shift+N)", side = Side.LEFT, size = 28.dp, iconSize = 18.dp) { act.addLayer() }
            IconBtn(Icons.Outlined.ContentCopy, "Duplicar camada", side = Side.LEFT, size = 28.dp, iconSize = 16.dp) { act.duplicateLayer() }
            IconBtn(Icons.Outlined.KeyboardArrowUp, "Subir camada", side = Side.LEFT, size = 28.dp, iconSize = 19.dp, enabled = st.active < st.layers.lastIndex) { act.moveLayer(1) }
            IconBtn(Icons.Outlined.KeyboardArrowDown, "Descer camada", side = Side.LEFT, size = 28.dp, iconSize = 19.dp, enabled = st.active > 0) { act.moveLayer(-1) }
            IconBtn(Icons.Outlined.VerticalAlignBottom, "Mesclar com a de baixo", side = Side.LEFT, size = 28.dp, iconSize = 17.dp, enabled = st.active > 0) { act.mergeDown() }
            IconBtn(Icons.Outlined.DeleteOutline, "Excluir camada", side = Side.LEFT, size = 28.dp, iconSize = 18.dp, enabled = st.layers.size > 1) { act.deleteLayer() }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (st.layer.tune != null) Text("Força", Modifier.width(112.dp), style = MaterialTheme.typography.bodySmall, color = pal.soft)
            else Picker(LayerBlend.entries, st.layer.blend, Modifier.hint("Modo de mistura", side = Side.LEFT).width(112.dp), { it.label }, help = { it.help }) { act.blend(it) }
            var last by remember { mutableFloatStateOf(st.layer.opacity) }
            Slide(st.layer.opacity, 0f..1f, Modifier.weight(1f).hint("Opacidade da camada", side = Side.LEFT), onDone = { act.layerOpacity(last, true) }) {
                last = it
                act.layerOpacity(it, false)
            }
            Text("${(st.layer.opacity * 100).roundToInt()}%", Modifier.width(34.dp), style = MaterialTheme.typography.bodySmall)
        }
        for (i in st.layers.indices.reversed()) LayerRow(ed, tab, st.layers[i], i, i == st.active)
    }
}

@Composable
private fun LayerRow(ed: Editor, tab: Tab, l: Layer, i: Int, on: Boolean) {
    var name by remember(l.id) { mutableStateOf<String?>(null) }
    var lastClick by remember { mutableStateOf(0L) }
    // Duplo clique: textos e ajustes reabrem; camadas comuns mudam de nome.
    fun edit(): Unit? = when {
        l.tune != null -> ed.actions.openTune(i)
        l.text != null -> ed.actions.editText(i)
        else -> null
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(if (on) pal.ice else pal.card).border(1.dp, if (on) pal.accent.copy(alpha = 0.6f) else pal.line, RoundedCornerShape(9.dp)).clickable {
            val now = System.currentTimeMillis()
            if (on && now - lastClick < 400) edit() ?: run { name = l.name }
            lastClick = now
            ed.actions.selectLayer(i)
        }.padding(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (l.tune == null) Thumb(tab, l.tiles, 46.dp) else Box(Modifier.size(46.dp, 34.5.dp).clip(RoundedCornerShape(5.dp)).background(pal.ice).border(1.dp, pal.line, RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) {
            Icon(if (l.tune.look == null) Icons.Outlined.Tune else Icons.Outlined.FilterVintage, null, Modifier.size(19.dp), tint = pal.accent)
        }
        Spacer(Modifier.width(9.dp))
        val n = name
        if (n != null) {
            fun done() {
                val v = name?.trim()
                name = null
                if (!v.isNullOrEmpty() && v != l.name) ed.actions.editLayer(i, "Renomear camada") { it.copy(name = v) }
            }
            Field(n, Modifier.weight(1f), onEnter = ::done) { name = it }
        } else {
            Column(Modifier.weight(1f)) {
                Text(l.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (l.visible) pal.ink else pal.faint)
                if (!l.plain || l.blend != LayerBlend.NORMAL || l.opacity < 1f) Text(
                    listOfNotNull(
                        "Texto".takeIf { l.text != null }, (if (l.tune?.masked == true) "Ajuste em parte" else "Ajuste").takeIf { l.tune != null },
                        l.blend.label.takeIf { l.blend != LayerBlend.NORMAL }, "${(l.opacity * 100).roundToInt()}%".takeIf { l.opacity < 1f }).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = pal.soft,
                )
            }
        }
        if (!l.plain) IconBtn(Icons.Outlined.Edit, if (l.tune != null) "Mudar o ajuste" else "Mudar o texto", side = Side.LEFT, size = 28.dp, iconSize = 16.dp, tint = pal.soft) { edit() }
        IconBtn(if (l.visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, if (l.visible) "Ocultar" else "Mostrar", side = Side.LEFT, size = 28.dp, iconSize = 17.dp, tint = pal.soft) {
            ed.actions.editLayer(i, if (l.visible) "Ocultar camada" else "Mostrar camada") { it.copy(visible = !it.visible) }
        }
    }
}

// ---- Histórico

@Composable
private fun HistorySection(ed: Editor, tab: Tab) {
    tab.version
    val steps = tab.doc.history
    Column(Modifier.hint("Histórico", side = Side.LEFT).padding(14.dp)) {
        SectionTitle("Histórico")
        Spacer(Modifier.height(6.dp))
        if (steps.isEmpty()) Text("As suas alterações aparecem aqui. Clique em uma para voltar até ela.", style = MaterialTheme.typography.bodySmall, color = pal.faint)
        for (i in steps.indices.reversed().take(14)) {
            val now = i == steps.lastIndex
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(if (now) pal.ice.copy(alpha = 0.7f) else Color.Transparent).clickable(enabled = !now) { ed.actions.backTo(i + 1) }.padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (now) Icons.Outlined.Layers else Icons.AutoMirrored.Outlined.Undo, null, Modifier.size(14.dp), tint = if (now) pal.accent else pal.faint)
                Text(steps[i], Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, fontWeight = if (now) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

// ---- Ajustes com prévia

@Composable
private fun AdjustView(ed: Editor, tab: Tab, panel: AdjustPanel) {
    val act = ed.actions
    var label by remember(panel) { mutableStateOf("Ajuste") }
    val title = when (panel) { AdjustPanel.Color -> "Cor e luz"; AdjustPanel.Looks -> "Filtros"; is AdjustPanel.Fx -> panel.effect.label }
    // No celular os estilos ficam numa faixa, para sobrar tela para a foto.
    val compact = TOUCH && panel != AdjustPanel.Color
    val keep = @Composable {
        if (panel !is AdjustPanel.Fx && (panel == AdjustPanel.Color || ed.lookGroup != null)) {
            if (panel == AdjustPanel.Looks && (TOUCH || act.tuned != null)) Unit
            else if (act.tuned == null) Toggle("Guardar como ajuste à parte", act.asLayer, Modifier.fillMaxWidth()) { act.chooseAsLayer(it) }
            else AppButton("Retirar este ajuste", icon = Icons.Outlined.DeleteOutline) { act.removeTune() }
        }
    }
    // As faixas ficam no mesmo lugar ao trocar de efeito.
    val groupsAt = rememberScrollState()
    val effectsAt = rememberScrollState()
    var look by remember(panel) { mutableStateOf(act.tuned?.tune?.look) }
    var k by remember(panel) { mutableFloatStateOf(act.tuned?.tune?.strength ?: 1f) }
    fun choose(l: Look?) {
        look = l
        label = l?.label ?: "Filtros"
        act.look(l, k)
    }
    Column((if (TOUCH) Modifier.fillMaxWidth() else Modifier.fillMaxSize()).padding(if (compact) 12.dp else 16.dp)) {
        if (!TOUCH) Text(title, style = MaterialTheme.typography.headlineSmall)
        if (panel != AdjustPanel.Color) {
            // Sempre à vista, fora da lista que rola: o que está escolhido e como tirar.
            val fx = (panel as? AdjustPanel.Fx)?.effect
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(fx?.label ?: look?.label ?: "Sem filtro", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (fx != null) AppButton("Tirar efeito", icon = Icons.Outlined.Close) { act.dropEffect() }
                else AppButton("Tirar filtro", icon = Icons.Outlined.Close, enabled = look != null || act.tuned != null) { if (act.tuned != null) act.removeTune() else choose(null) }
            }
        }
        // No celular a altura vai para as miniaturas e a foto; só o que foge do comum é dito.
        if (!compact || tab.selection != null) Text(
            when {
                panel == AdjustPanel.Looks && ed.lookGroup == null -> "Escolha um efeito para a foto"
                act.tuned != null -> "Mudando um ajuste já guardado"
                act.layered -> if (tab.selection != null) "Vale só na seleção, sem alterar a foto" else "Vale em tudo o que está abaixo, sem alterar a foto"
                tab.selection != null -> "Aplica só na seleção da camada ativa"
                else -> "Aplica na camada \"${tab.state.layer.name}\""
            },
            style = MaterialTheme.typography.bodySmall, color = pal.soft,
        )
        Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
        if (!compact && panel !is AdjustPanel.Fx) {
            keep()
            Spacer(Modifier.height(12.dp))
        }
        Column(Modifier.weight(1f, fill = !TOUCH).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            when (panel) {
                AdjustPanel.Color -> {
                    label = "Cor e luz"
                    var a by remember { mutableStateOf(act.tuned?.tune?.adjust ?: Adjust()) }
                    fun set(n: Adjust) {
                        a = n
                        act.colors(n)
                    }
                    Histogram(tab)
                    @Composable
                    fun row(name: String, v: Float, r: Float = 100f, f: (Float) -> Adjust) = LabeledSlide(name, v, -r..r, "${v.roundToInt()}", 0f) { set(f(if (kotlin.math.abs(it) < r * 0.025f) 0f else it)) }
                    row("Exposição", a.exposure) { a.copy(exposure = it) }
                    row("Brilho", a.brightness) { a.copy(brightness = it) }
                    row("Contraste", a.contrast) { a.copy(contrast = it) }
                    row("Saturação", a.saturation) { a.copy(saturation = it) }
                    row("Temperatura", a.temperature) { a.copy(temperature = it) }
                    row("Tonalidade", a.tint) { a.copy(tint = it) }
                    row("Matiz", a.hue, 180f) { a.copy(hue = it) }
                    AppButton("Restaurar", kind = Btn.GHOST, enabled = !a.isIdentity) { set(Adjust()) }
                }
                AdjustPanel.Looks -> {
                    val small = thumb(act)
                    StyleGroups(ed, groupsAt)
                    val group = ed.lookGroup
                    if (group == null) {
                        EffectTiles(ed, small, null, effectsAt)
                    } else {
                        val looks = listOf<Look?>(null) + Look.entries.filter { it.group == group }
                        StyleTiles(looks, group, small, first = looks.indexOf(look)) { l, m ->
                            val img = preview(small, l) { src -> if (l == null) src.toBitmap() else Filters.look(src, Depth.EIGHT, l).use { it.toBitmap() } }
                            // Tocar de novo no filtro escolhido tira o filtro.
                            StyleTile(m, look == l, l?.label ?: "Sem filtro", l?.help ?: Guide["Sem filtro"], img) { choose(l.takeIf { it != look }) }
                        }
                        LabeledSlide("Intensidade", k, 0f..1f, "${(k * 100).roundToInt()}%") { k = it; look?.let { l -> act.look(l, it) } }
                    }
                }
                is AdjustPanel.Fx -> {
                    val fx: Effect = panel.effect
                    label = fx.label
                    var k by remember(fx) { mutableFloatStateOf(fx.default) }
                    LaunchedEffect(fx) { act.effect(fx, k) }
                    StyleGroups(ed, groupsAt) { act.switchAdjust(AdjustPanel.Looks) }
                    EffectTiles(ed, thumb(act), fx, effectsAt)
                    LabeledSlide(fx.amountLabel, k, 0f..1f, "${(k * 100).roundToInt()}%", help = fx.help) { k = it; act.effect(fx, it) }
                }
            }
            if (compact) keep()
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton("Cancelar", Modifier.weight(1f)) { act.cancelAdjust() }
            AppButton("Aplicar", Modifier.weight(1f), kind = Btn.PRIMARY) { act.applyAdjust(label) }
        }
    }
}

/** Miniatura da camada que recebe o ajuste. */
@Composable
private fun thumb(act: Actions): SkImage? {
    val base = act.adjustBase
    return remember(base) { base?.let { b -> sample(b.layers[b.target].tiles) } }
}

/** Categorias de filtros; null = efeitos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StyleGroups(ed: Editor, at: ScrollState, leave: () -> Unit = {}) {
    val chips = @Composable {
        (LookGroup.entries + null).forEach { g ->
            val on = ed.lookGroup == g
            val name = g?.label ?: "Efeitos"
            Text(
                name,
                Modifier.hint(name, g?.help ?: Guide["Efeitos"], side = Side.LEFT).clip(RoundedCornerShape(50)).background(if (on) pal.accent else pal.ice)
                    .clickable { if (!on) { if (g != null) leave(); ed.lookGroup = g } }.padding(horizontal = 12.dp, vertical = if (TOUCH) 9.dp else 5.dp),
                color = if (on) pal.onAccent else pal.ink, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            )
        }
    }
    if (TOUCH) Row(Modifier.horizontalScroll(at), horizontalArrangement = Arrangement.spacedBy(7.dp)) { chips() }
    else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { chips() }
}

/** Faixa que rola de lado no celular; duas colunas no Windows. [at] muda de valor quando a lista troca. */
@Composable
private fun <T> StyleTiles(items: List<T>, at: Any?, small: SkImage?, scroll: ScrollState? = null, first: Int = 0, tile: @Composable (T, Modifier) -> Unit) {
    if (TOUCH) {
        // Grandes o bastante para julgar o filtro, com a foto inteira sempre que a proporção permite.
        val screen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        val tall = (screen * 0.2f).coerceIn(96.dp, 190.dp)
        val shape = small?.let { it.width.toFloat() / it.height } ?: 1f
        val w = (tall * shape).coerceIn(tall * 0.66f, 172.dp)
        val h = (w / shape).coerceIn(minOf(tall, 104.dp), tall)
        // Ao reabrir, a faixa já começa no estilo em uso.
        val from = with(LocalDensity.current) { ((w + 18.dp) * (first - 0.5f)).roundToPx() }
        key(at) { Row(Modifier.horizontalScroll(scroll ?: rememberScrollState(from.coerceAtLeast(0))), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items.forEach { tile(it, Modifier.width(w + 10.dp).height(h + 30.dp)) } } }
    } else {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { tile(it, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StyleTile(modifier: Modifier, selected: Boolean, label: String, help: Help?, img: ImageBitmap?, onClick: () -> Unit) {
    Column(
        modifier.hint(label, help, side = Side.LEFT).clip(RoundedCornerShape(10.dp)).background(if (selected) pal.ice else pal.card)
            .border(if (selected) 2.dp else 1.dp, if (selected) pal.accent else pal.line, RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(5.dp),
    ) {
        val area = (if (TOUCH) Modifier.weight(1f) else Modifier.height(108.dp)).fillMaxWidth().clip(RoundedCornerShape(7.dp))
        if (img != null) Image(img, null, area, contentScale = ContentScale.Crop) else Box(area.background(pal.ice))
        Text(label, Modifier.padding(start = 2.dp, top = 4.dp, bottom = 1.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EffectTiles(ed: Editor, small: SkImage?, current: Effect?, at: ScrollState) = StyleTiles(Effect.entries, "efeitos", small, at) { e, m ->
    val img = preview(small, e) { src -> Filters.apply(src, e, e.default, Depth.EIGHT).use { it.toBitmap() } }
    StyleTile(m, current == e, e.label, e.help, img) { if (current != e) ed.actions.switchAdjust(AdjustPanel.Fx(e)) else ed.actions.dropEffect() }
}

/** Miniatura com o estilo. No celular é calculada fora da tela principal, para a lista não travar. */
@Composable
private fun preview(small: SkImage?, key: Any?, make: (SkImage) -> ImageBitmap): ImageBitmap? {
    if (!TOUCH) return remember(small, key) { small?.let(make) }
    return produceState<ImageBitmap?>(null, small, key) { value = small?.let { withContext(oneByOne) { make(it) } } }.value
}

private val oneByOne = Dispatchers.Default.limitedParallelism(1)

private fun sample(t: Tiles): SkImage {
    val k = min(1f, (if (TOUCH) 560f else 320f) / max(t.width, t.height))
    return Depth.EIGHT.surface(max(1, (t.width * k).roundToInt()), max(1, (t.height * k).roundToInt())).use { s ->
        s.canvas.scale(k, k)
        t.draw(s.canvas, null, LINEAR)
        s.makeImageSnapshot()
    }
}

/** Histograma de uma amostra da imagem, com os três canais sobrepostos. */
@Composable
private fun Histogram(tab: Tab) {
    var data by remember { mutableStateOf<Array<IntArray>?>(null) }
    LaunchedEffect(tab.version) {
        delay(60)
        val s = tab.state
        val k = min(1f, 220f / max(s.width, s.height))
        data = Depth.EIGHT.surface(max(1, (s.width * k).roundToInt()), max(1, (s.height * k).roundToInt())).use { f ->
            f.canvas.scale(k, k)
            s.draw(f.canvas, LINEAR)
            f.makeImageSnapshot().use { Filters.histogram(it) }
        }
    }
    val p = pal
    Canvas(Modifier.hint("Gráfico de tons", side = Side.LEFT).fillMaxWidth().height(74.dp).clip(RoundedCornerShape(8.dp)).background(p.card).border(1.dp, p.line, RoundedCornerShape(8.dp))) {
        val h = data ?: return@Canvas
        val top = h.maxOf { ch -> ch.sliceArray(1..254).max() }.coerceAtLeast(1)
        listOf(Color(0xFFC8412F), Color(0xFF5B8C4A), Color(0xFF2F78A8)).forEachIndexed { i, c ->
            val path = Path().apply {
                moveTo(0f, size.height)
                for (x in 0..255) lineTo(x / 255f * size.width, size.height * (1 - 0.94f * kotlin.math.sqrt(min(1f, h[i][x] / top.toFloat()))))
                lineTo(size.width, size.height)
                close()
            }
            drawPath(path, c.copy(alpha = 0.32f))
            drawPath(path, c.copy(alpha = 0.7f), style = Stroke(1.dp.toPx()))
        }
    }
}
