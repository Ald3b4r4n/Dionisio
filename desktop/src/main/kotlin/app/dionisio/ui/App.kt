package app.dionisio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.RotateLeft
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.ScreenshotMonitor
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SaveAs
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerticalSplit
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dionisio.engine.Depth
import app.dionisio.engine.Effect
import app.dionisio.support.Updater
import java.io.File
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

fun resourceImage(name: String): ImageBitmap =
    org.jetbrains.skia.Image.makeFromEncoded(Editor::class.java.getResourceAsStream("/$name")!!.use { it.readBytes() }).toComposeImageBitmap()

private val logo: ImageBitmap by lazy { resourceImage("dionisio.png") }

/** Enquadramento fechado no prisma, para tamanhos pequenos. */
private val smallLogo: ImageBitmap by lazy { resourceImage("dionisio-pequeno.png") }

@Composable
fun Logo(size: Dp) = Image(if (size < 40.dp) smallLogo else logo, "Dionisio", Modifier.size(size), filterQuality = androidx.compose.ui.graphics.FilterQuality.High)

@Composable
fun DionisioApp(ed: Editor, input: CanvasInput) {
    DionisioTheme(isDark(ed.theme)) {
        CompositionLocalProvider(LocalTyping provides { ed.typing += it }, LocalHints provides ed.hints, LocalExplain provides ed.explain) {
            Box(Modifier.fillMaxSize().background(pal.desk)) {
                Column(Modifier.fillMaxSize()) {
                    val tab = ed.tab
                    if (!ed.fullscreen) {
                        MenuBar(ed)
                        if (ed.tabs.isNotEmpty() && !ed.about) TabStrip(ed)
                    }
                    when {
                        ed.about -> AboutScreen(ed, Modifier.weight(1f))
                        tab == null -> StartScreen(ed, Modifier.weight(1f))
                        else -> {
                            if (!ed.fullscreen) {
                                OptionsBar(ed, input)
                                HLine()
                            }
                            Row(Modifier.weight(1f)) {
                                if (!ed.fullscreen) {
                                    ToolRail(ed)
                                    Box(Modifier.width(1.dp).fillMaxHeight().background(pal.line))
                                }
                                key(tab) { CanvasArea(ed, tab, input, Modifier.weight(1f).fillMaxHeight()) }
                                if (!ed.fullscreen && (ed.sidePanel || ed.actions.adjust != null)) {
                                    Box(Modifier.width(1.dp).fillMaxHeight().background(pal.line))
                                    key(tab) { SidePanel(ed, tab) }
                                }
                            }
                            if (!ed.fullscreen) StatusBar(ed, tab, input)
                        }
                    }
                }
                Dialogs(ed)
                if (ed.dropping) DropHint()
                Toast(ed, Modifier.align(Alignment.BottomCenter))
                BusyOverlay(ed)
                ed.hints.Watch()
                ed.hints.shown?.let { HintCard(it) }
            }
        }
    }
}

@Composable
private fun HLine() = Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))

// ---- Menus

@Composable
private fun MenuTitle(text: String, openMenu: String?, setOpen: (String?) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val on = openMenu == text
    Box {
        Box(
            (if (openMenu == null) Modifier.hint("Menu $text") else Modifier).clip(RoundedCornerShape(7.dp)).background(if (on || hover) pal.ice else Color.Transparent).clickable(source, null) { setOpen(text) }.padding(horizontal = 10.dp, vertical = 5.dp),
        ) { Text(text) }
        Popup(on, { setOpen(null) }, 290.dp) { content() }
    }
}

@Composable
private fun MenuBar(ed: Editor) {
    var open by remember { mutableStateOf<String?>(null) }
    val act = ed.actions
    val tab = ed.tab
    tab?.version
    // O ajuste aberto precisa ser decidido antes de outra operação.
    val has = tab != null && act.adjust == null
    fun run(f: () -> Unit): () -> Unit = { open = null; f() }
    Row(Modifier.fillMaxWidth().height(42.dp).background(pal.chrome).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(24.dp)
        Spacer(Modifier.width(8.dp))
        MenuTitle("Arquivo", open, { open = it }) {
            MenuRow("Novo…", Icons.Outlined.NoteAdd, "Ctrl+N", onClick = run { ed.dialog = Dialog.New })
            MenuRow("Abrir…", Icons.Outlined.FileOpen, "Ctrl+O", onClick = run(ed::openDialog))
            MenuRow("Digitalizar…", Icons.Outlined.DocumentScanner, onClick = run(act::scan))
            MenuRow("Capturar a tela…", Icons.Outlined.ScreenshotMonitor, "F8", onClick = run { ed.dialog = Dialog.Capture })
            MenuLine()
            MenuRow("Salvar", Icons.Outlined.Save, "Ctrl+S", enabled = has, onClick = run { ed.save() })
            MenuRow("Salvar como…", Icons.Outlined.SaveAs, "Ctrl+Shift+S", enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Save(tab!!) })
            MenuRow("Exportar documento (PDF, Word…)", Icons.AutoMirrored.Outlined.Article, "Ctrl+E", enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.ExportDoc })
            MenuRow("Imprimir…", Icons.Outlined.Print, "Ctrl+P", enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Print })
            MenuLine()
            MenuRow("Converter vários arquivos…", Icons.Outlined.PhotoLibrary, onClick = run { ed.dialog = Dialog.Batch })
            MenuRow("Papel de parede: preencher", Icons.Outlined.Wallpaper, enabled = has, onClick = run { act.wallpaper("fill") })
            MenuRow("Papel de parede: centralizar", enabled = has, onClick = run { act.wallpaper("center") })
            MenuRow("Papel de parede: lado a lado", enabled = has, onClick = run { act.wallpaper("tile") })
            MenuLine()
            MenuRow("Propriedades da imagem…", Icons.Outlined.Info, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Properties })
            MenuRow("Preferências…", Icons.Outlined.Settings, "Ctrl+,", onClick = run { ed.dialog = Dialog.Preferences })
            MenuRow("Fechar imagem", Icons.Outlined.Close, "Ctrl+W", enabled = has, onClick = run { ed.close(tab!!) })
            MenuRow("Sair", onClick = run { ed.requestExit() })
        }
        MenuTitle("Editar", open, { open = it }) {
            MenuRow(tab?.doc?.undoLabel?.let { "Desfazer: $it" } ?: "Desfazer", Icons.AutoMirrored.Outlined.Undo, "Ctrl+Z", enabled = has && tab.doc.canUndo, onClick = run(act::undo))
            MenuRow(tab?.doc?.redoLabel?.let { "Refazer: $it" } ?: "Refazer", Icons.AutoMirrored.Outlined.Redo, "Ctrl+Y", enabled = has && tab.doc.canRedo, onClick = run(act::redo))
            MenuLine()
            MenuRow("Recortar", Icons.Outlined.ContentCut, "Ctrl+X", enabled = has, onClick = run(act::cut))
            MenuRow("Copiar", Icons.Outlined.ContentCopy, "Ctrl+C", enabled = has, onClick = run { act.copy() })
            MenuRow("Copiar todas as camadas", shortcut = "Ctrl+Shift+C", enabled = has, onClick = run { act.copy(merged = true) })
            MenuRow("Colar", Icons.Outlined.ContentPaste, "Ctrl+V", onClick = run { act.paste() })
            MenuRow("Colar como nova imagem", shortcut = "Ctrl+Shift+V", onClick = run { act.paste(asNew = true) })
            MenuRow("Inserir imagem de um arquivo…", Icons.Outlined.PhotoLibrary, enabled = has, onClick = run { ed.pickImages("Inserir imagem").firstOrNull()?.let(act::insert) })
            MenuLine()
            MenuRow("Selecionar tudo", shortcut = "Ctrl+A", enabled = has, onClick = run(act::selectAll))
            MenuRow("Inverter seleção", shortcut = "Ctrl+Shift+I", enabled = has && tab.selection != null, onClick = run(act::invertSelection))
            MenuRow("Tirar seleção", shortcut = "Ctrl+D", enabled = has && tab.selection != null, onClick = run(act::deselect))
            MenuRow("Apagar seleção", Icons.Outlined.DeleteOutline, "Del", enabled = has && (tab.selection != null || tab.floating != null), onClick = run(act::deleteSelection))
            MenuRow("Limpar a camada", enabled = has, onClick = run(act::clearImage))
        }
        MenuTitle("Imagem", open, { open = it }) {
            MenuRow("Redimensionar…", Icons.Outlined.PhotoSizeSelectLarge, "Ctrl+R", enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Resize })
            MenuRow("Tamanho da tela…", Icons.Outlined.AspectRatio, "Ctrl+Shift+R", enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.CanvasSize })
            MenuRow("Cortar na seleção", Icons.Outlined.Crop, "Ctrl+Shift+X", enabled = has && (tab.selection != null || tab.crop != null), onClick = run(act::crop))
            MenuLine()
            MenuRow("Girar 90° à direita", Icons.AutoMirrored.Outlined.RotateRight, "Ctrl+→", enabled = has, onClick = run { act.rotate(1) })
            MenuRow("Girar 90° à esquerda", Icons.AutoMirrored.Outlined.RotateLeft, "Ctrl+←", enabled = has, onClick = run { act.rotate(-1) })
            MenuRow("Girar 180°", enabled = has, onClick = run { act.rotate(2) })
            MenuRow("Inverter na horizontal", Icons.Outlined.Flip, enabled = has, onClick = run { act.flip(true) })
            MenuRow("Inverter na vertical", enabled = has, onClick = run { act.flip(false) })
            MenuRow("Girar e inclinar…", Icons.Outlined.Transform, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Transform })
            MenuLine()
            MenuRow("Apagar objeto", Icons.Outlined.Healing, enabled = has, onClick = run(act::removeObjectMenu))
            MenuRow("Endireitar documento…", Icons.Outlined.DocumentScanner, enabled = has, onClick = run { ed.chooseTool(Tool.STRAIGHTEN) })
            MenuRow("Remover fundo", Icons.Outlined.PersonOutline, enabled = has, onClick = run(act::cutOut))
            MenuRow("Remover fundo de cor lisa", Icons.Outlined.AutoFixHigh, enabled = has, onClick = run(act::removeBackground))
            MenuRow("Reconhecer texto (OCR)…", Icons.Outlined.TextFields, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Ocr })
            MenuLine()
            Depth.entries.forEach { d -> MenuRow(d.label, checked = tab?.doc?.depth == d, enabled = has, help = d.help, onClick = run { act.convertDepth(d) }) }
        }
        MenuTitle("Camada", open, { open = it }) {
            MenuRow("Nova camada", Icons.Outlined.Add, "Ctrl+Shift+N", enabled = has, onClick = run(act::addLayer))
            MenuRow("Duplicar camada", Icons.Outlined.ContentCopy, "Ctrl+J", enabled = has, onClick = run(act::duplicateLayer))
            MenuRow("Excluir camada", Icons.Outlined.DeleteOutline, enabled = has && tab.state.layers.size > 1, onClick = run(act::deleteLayer))
            MenuLine()
            MenuRow("Mesclar com a de baixo", shortcut = "Ctrl+M", enabled = has && tab.state.active > 0, onClick = run(act::mergeDown))
            MenuRow("Achatar imagem", Icons.Outlined.Layers, enabled = has && tab.state.layers.size > 1, onClick = run(act::flatten))
        }
        MenuTitle("Ajustes", open, { open = it }) {
            MenuRow("Cor e luz…", Icons.Outlined.Tune, "Ctrl+L", enabled = has, onClick = run { act.openAdjust(AdjustPanel.Color) })
            MenuRow("Filtros…", Icons.Outlined.FilterVintage, "Ctrl+K", enabled = has, onClick = run { act.openAdjust(AdjustPanel.Looks) })
            MenuRow("Níveis automáticos", Icons.Outlined.AutoAwesome, enabled = has, onClick = run(act::autoLevels))
            MenuRow("Inverter cores", Icons.Outlined.InvertColors, "Ctrl+I", enabled = has, onClick = run(act::invertColors))
            MenuLine()
            Effect.entries.forEach { e -> MenuRow("${e.label}…", enabled = has, help = e.help, onClick = run { act.openAdjust(AdjustPanel.Fx(e)) }) }
        }
        MenuTitle("Exibir", open, { open = it }) {
            MenuRow("Ampliar", Icons.Outlined.Add, "Ctrl++", enabled = has, onClick = run { tab!!.zoomStep(true) })
            MenuRow("Reduzir", Icons.Outlined.Remove, "Ctrl+-", enabled = has, onClick = run { tab!!.zoomStep(false) })
            MenuRow("Tamanho real (100%)", shortcut = "Ctrl+1", enabled = has, onClick = run { tab!!.zoomTo(1f) })
            MenuRow("Ajustar à janela", shortcut = "Ctrl+0", enabled = has, onClick = run { tab!!.fit(Tab.MAX_ZOOM) })
            MenuLine()
            MenuRow("Réguas", checked = ed.rulers, onClick = run(ed::toggleRulers))
            MenuRow("Grade de pixels (a partir de 800%)", checked = ed.grid, onClick = run(ed::toggleGrid))
            MenuRow("Painel lateral", shortcut = "F7", checked = ed.sidePanel, onClick = run(ed::togglePanel))
            MenuRow("Tela cheia", Icons.Outlined.Fullscreen, "F11", enabled = has, onClick = run { ed.fullscreen = true })
            MenuLine()
            ThemeMode.entries.forEach { m -> MenuRow("Tema: ${m.label}", checked = ed.theme == m, onClick = run { ed.chooseTheme(m) }) }
        }
        MenuTitle("Ajuda", open, { open = it }) {
            MenuRow("Atalhos do teclado", Icons.Outlined.Keyboard, "F1", onClick = run { ed.dialog = Dialog.Shortcuts })
            MenuRow("Explicações ao passar o mouse", checked = ed.explain, onClick = run(ed::toggleExplain))
            MenuRow("Verificar atualização", onClick = run { act.cancelAdjust(); ed.about = true; ed.updater.check() })
            MenuRow("Sobre o Dionisio", Icons.Outlined.Info, onClick = run { act.cancelAdjust(); ed.about = true })
        }
        Spacer(Modifier.weight(1f))
        val update by ed.updater.state.collectAsState()
        (update as? Updater.State.Available)?.let { u ->
            if (!ed.about) AppButton("Versão ${u.release.version} disponível") { ed.about = true }
            Spacer(Modifier.width(8.dp))
        }
        if (tab != null && !ed.about) {
            IconBtn(Icons.AutoMirrored.Outlined.Undo, "Desfazer (Ctrl+Z)", enabled = has && tab.doc.canUndo) { act.undo() }
            IconBtn(Icons.AutoMirrored.Outlined.Redo, "Refazer (Ctrl+Y)", enabled = has && tab.doc.canRedo) { act.redo() }
            VLine()
            IconBtn(Icons.Outlined.Save, "Salvar (Ctrl+S)", enabled = has) { ed.save() }
            IconBtn(Icons.AutoMirrored.Outlined.Article, "PDF, Word e outros documentos (Ctrl+E)", enabled = has) { act.commitAll(); ed.dialog = Dialog.ExportDoc }
            IconBtn(Icons.Outlined.Print, "Imprimir (Ctrl+P)", enabled = has) { act.commitAll(); ed.dialog = Dialog.Print }
            VLine()
            IconBtn(Icons.Outlined.Tune, "Cor e luz (Ctrl+L)", enabled = has) { act.openAdjust(AdjustPanel.Color) }
            IconBtn(Icons.Outlined.FilterVintage, "Filtros (Ctrl+K)", enabled = has) { act.openAdjust(AdjustPanel.Looks) }
            VLine()
            IconBtn(Icons.Outlined.VerticalSplit, "Painel lateral (F7)") { ed.togglePanel() }
        }
    }
}

// ---- Abas

@Composable
private fun TabStrip(ed: Editor) {
    Row(Modifier.fillMaxWidth().height(36.dp).background(pal.chrome).padding(start = 10.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
        ed.tabs.forEachIndexed { i, t ->
            key(t) {
                t.version
                val on = i == ed.current
                val shape = RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp)
                Row(
                    Modifier.hint(t.title, Guide["Imagem aberta"]).padding(end = 3.dp).height(if (on) 33.dp else 31.dp).clip(shape).background(if (on) pal.panel else Color.Transparent)
                        .clickable { ed.select(i) }.pointerInput(t) {
                            // Botão do meio fecha a aba.
                            awaitPointerEventScope {
                                while (true) {
                                    val e = awaitPointerEvent()
                                    if (e.type == PointerEventType.Press && e.buttons.isTertiaryPressed) ed.close(t)
                                }
                            }
                        }.padding(start = 13.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (t.doc.dirty) Box(Modifier.padding(end = 7.dp).size(6.dp).clip(CircleShape).background(pal.accent))
                    Text(t.title, Modifier.widthIn(max = 210.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (on) pal.ink else pal.soft, style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    Spacer(Modifier.width(6.dp))
                    IconBtn(Icons.Outlined.Close, "Fechar", size = 22.dp, iconSize = 13.dp, tint = pal.soft) { ed.close(t) }
                }
            }
        }
        Box(Modifier.height(33.dp), contentAlignment = Alignment.Center) { IconBtn(Icons.Outlined.Add, "Nova imagem (Ctrl+N)", size = 28.dp, iconSize = 17.dp, tint = pal.soft) { ed.dialog = Dialog.New } }
    }
}

// ---- Barra de status

@Composable
private fun StatusBar(ed: Editor, tab: Tab, input: CanvasInput) {
    tab.version
    HLine()
    Row(Modifier.fillMaxWidth().height(32.dp).background(pal.panel).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val st = MaterialTheme.typography.labelMedium
        val size = input.resizing ?: (tab.state.width to tab.state.height)
        Text("${size.first} × ${size.second} px", Modifier.hint("Medidas da imagem", side = Side.ABOVE), style = st)
        VLine(14.dp)
        Text(if (tab.doc.depth == Depth.SIXTEEN) "16 bits" else "8 bits", Modifier.hint("Profundidade de cor", side = Side.ABOVE), style = st, color = pal.soft)
        VLine(14.dp)
        Text("${tab.doc.dpi.roundToInt()} dpi", Modifier.hint("Pontos por polegada", side = Side.ABOVE), style = st, color = pal.soft)
        val box = tab.selection?.bounds ?: tab.crop
        if (box != null) {
            VLine(14.dp)
            Text("Seleção ${box.width.roundToInt()} × ${box.height.roundToInt()}", Modifier.hint("Área marcada", side = Side.ABOVE), style = st, color = pal.soft)
        }
        ed.cursor?.takeIf { it.x >= 0 && it.y >= 0 && it.x < tab.state.width && it.y < tab.state.height }?.let {
            VLine(14.dp)
            Text("${floor(it.x).toInt()}, ${floor(it.y).toInt()}", Modifier.hint("Posição do mouse", side = Side.ABOVE), style = st, color = pal.soft)
        }
        Spacer(Modifier.weight(1f))
        Text("${(tab.zoom * 100).let { if (it < 10) "%.1f".format(it) else it.roundToInt().toString() }}%", style = st)
        Spacer(Modifier.width(8.dp))
        IconBtn(Icons.Outlined.Remove, "Reduzir (Ctrl+-)", side = Side.ABOVE, size = 24.dp, iconSize = 15.dp) { tab.zoomStep(false) }
        val lo = ln(Tab.MIN_ZOOM)
        val hi = ln(Tab.MAX_ZOOM)
        Slide((ln(tab.zoom) - lo) / (hi - lo), 0f..1f, Modifier.hint("Zoom", side = Side.ABOVE).width(130.dp)) { tab.zoomTo(2.718281828f.pow(lo + it * (hi - lo))) }
        IconBtn(Icons.Outlined.Add, "Ampliar (Ctrl++)", side = Side.ABOVE, size = 24.dp, iconSize = 15.dp) { tab.zoomStep(true) }
        IconBtn(Icons.Outlined.AspectRatio, "Ajustar à janela (Ctrl+0)", side = Side.ABOVE, size = 26.dp, iconSize = 16.dp) { tab.fit(Tab.MAX_ZOOM) }
    }
}

// ---- Tela inicial

class Preset(val label: String, val w: Int, val h: Int, val about: String, val dpi: Float = 96f)

val presets = listOf(
    Preset("Tela em branco", 1280, 720, "1280 × 720"),
    Preset("Full HD", 1920, 1080, "1920 × 1080"),
    Preset("4K", 3840, 2160, "3840 × 2160"),
    Preset("Quadrado", 1080, 1080, "1080 × 1080"),
    Preset("Vertical", 1080, 1920, "1080 × 1920"),
    Preset("Folha A4", 2480, 3508, "300 dpi", 300f),
)

@Composable
private fun StartScreen(ed: Editor, modifier: Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(28.dp).widthIn(max = 980.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(heroBrush).padding(34.dp), verticalAlignment = Alignment.CenterVertically) {
                Logo(116.dp)
                Spacer(Modifier.width(30.dp))
                Column(Modifier.weight(1f)) {
                    Text("Dionisio", style = MaterialTheme.typography.headlineMedium.copy(fontSize = androidx.compose.ui.unit.TextUnit(38f, androidx.compose.ui.unit.TextUnitType.Sp), lineHeight = androidx.compose.ui.unit.TextUnit(44f, androidx.compose.ui.unit.TextUnitType.Sp)), color = Color(0xFFFFFDF8))
                    Text("Pinte, corte e converta. Do JPEG XL ao Word.", style = MaterialTheme.typography.bodyLarge, color = Color(0xFFE4EEF3))
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroButton("Abrir imagem", Icons.Outlined.FileOpen, true, onClick = ed::openDialog)
                        HeroButton("Colar", Icons.Outlined.ContentPaste, false, Guide["Colar como imagem"]) { ed.actions.paste(asNew = true) }
                        HeroButton("Capturar a tela", Icons.Outlined.ScreenshotMonitor, false) { ed.dialog = Dialog.Capture }
                        HeroButton("Converter vários", Icons.Outlined.PhotoLibrary, false) { ed.dialog = Dialog.Batch }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Começar do zero", Modifier.weight(1f))
                    AppButton("Outro tamanho…", kind = Btn.GHOST) { ed.dialog = Dialog.New }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    presets.forEach { p ->
                        Column(
                            Modifier.weight(1f).hint(p.label).clip(RoundedCornerShape(14.dp)).background(pal.card).border(1.dp, pal.line, RoundedCornerShape(14.dp))
                                .clickable { ed.newDocument(p.w, p.h, Depth.EIGHT, 0xFFFFFFFF.toInt(), p.dpi) }.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.height(58.dp), contentAlignment = Alignment.Center) {
                                val k = 52f / maxOf(p.w, p.h)
                                Box(Modifier.size((p.w * k).dp, (p.h * k).dp).clip(RoundedCornerShape(3.dp)).background(pal.ice).border(1.dp, pal.iceStrong, RoundedCornerShape(3.dp)))
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(p.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            Text(p.about, style = MaterialTheme.typography.labelSmall, color = pal.soft, maxLines = 1)
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Recentes")
                if (ed.recents.isEmpty()) Text("Arraste uma imagem para cá ou use Abrir imagem. Os arquivos que você abrir aparecem nesta lista.", color = pal.soft)
                for (row in ed.recents.take(6).chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { path -> RecentRow(ed, File(path), Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HeroButton(text: String, icon: ImageVector, main: Boolean, help: Help? = Guide[text], onClick: () -> Unit) {
    val fg = if (main) Color(0xFF1F4459) else Color(0xFFFFFDF8)
    Row(
        Modifier.hint(text, help).clip(RoundedCornerShape(10.dp)).background(if (main) Color(0xFFFFFDF8) else Color.White.copy(alpha = 0.14f)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = fg)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

@Composable
private fun RecentRow(ed: Editor, f: File, modifier: Modifier) {
    Row(
        modifier.hint(f.name, Guide["Arquivo recente"]).clip(RoundedCornerShape(11.dp)).background(pal.card).border(1.dp, pal.line, RoundedCornerShape(11.dp)).clickable {
            if (f.isFile) ed.open(listOf(f)) else {
                ed.forget(f.path)
                ed.toast("${f.name} não está mais nessa pasta")
            }
        }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp, 30.dp).clip(RoundedCornerShape(7.dp)).background(pal.ice), contentAlignment = Alignment.Center) {
            Text(f.extension.uppercase().take(4).let { if (it == "DION") "PROJ" else it }, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = pal.accent)
        }
        Column(Modifier.weight(1f).padding(start = 11.dp)) {
            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(f.parent.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = pal.soft)
        }
        IconBtn(Icons.Outlined.Close, "Tirar da lista", size = 26.dp, iconSize = 14.dp, tint = pal.faint) { ed.forget(f.path) }
    }
}

// ---- Avisos

@Composable
private fun DropHint() {
    Box(Modifier.fillMaxSize().background(pal.desk.copy(alpha = 0.86f)).padding(26.dp).border(2.dp, pal.accent, RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.FileOpen, null, Modifier.size(44.dp), tint = pal.accent)
            Spacer(Modifier.height(12.dp))
            Text("Solte para abrir", style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun Toast(ed: Editor, modifier: Modifier) {
    val text = ed.message
    var last by remember { mutableStateOf("") }
    if (text != null) last = text
    LaunchedEffect(text) {
        if (text != null) {
            delay(2500L + text.length * 35L)
            if (ed.message == text) ed.message = null
        }
    }
    AnimatedVisibility(text != null, modifier.padding(bottom = 52.dp), fadeIn(), fadeOut()) {
        Text(last, Modifier.widthIn(max = 560.dp).clip(RoundedCornerShape(11.dp)).background(pal.ink).clickable { ed.message = null }.padding(horizontal = 18.dp, vertical = 10.dp), color = pal.card)
    }
}

@Composable
private fun BusyOverlay(ed: Editor) {
    val b = ed.busy ?: return
    var show by remember { mutableStateOf(false) }
    // Operações rápidas não piscam a tela.
    LaunchedEffect(Unit) {
        delay(300)
        show = true
    }
    Box(Modifier.fillMaxSize().background(if (show) pal.desk.copy(alpha = 0.55f) else Color.Transparent).blockInput(), contentAlignment = Alignment.Center) {
        if (show) Row(Modifier.clip(RoundedCornerShape(14.dp)).background(pal.panel).border(1.dp, pal.line, RoundedCornerShape(14.dp)).padding(horizontal = 22.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(22.dp), color = pal.accent, trackColor = pal.ice, strokeWidth = 2.5.dp)
            Text(b.label, Modifier.padding(horizontal = 16.dp).widthIn(max = 360.dp))
            AppButton("Cancelar", kind = Btn.GHOST) { ed.cancelBusy() }
        }
    }
}

/** Impede que cliques e rolagem cheguem ao que está embaixo. */
fun Modifier.blockInput(onClick: () -> Unit = {}) = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent()
            if (e.type == PointerEventType.Press && e.changes.none { it.isConsumed }) onClick()
            e.changes.forEach { it.consume() }
        }
    }
}
