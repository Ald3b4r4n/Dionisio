package app.dionisio.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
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
import androidx.compose.material.icons.outlined.AddPhotoAlternate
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
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SaveAs
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.dionisio.android.AppContext
import app.dionisio.codec.Codecs
import app.dionisio.codec.ImageFormat
import app.dionisio.codec.Photos
import app.dionisio.codec.SaveOptions
import app.dionisio.codec.Vault
import app.dionisio.engine.Depth
import app.dionisio.engine.Effect
import app.dionisio.engine.readArgb
import app.dionisio.support.Updater
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * A tela do celular: barra de cima com menu e ações, opções da ferramenta, a imagem,
 * o painel de cores e camadas quando aberto, e a faixa de ferramentas embaixo, perto do polegar.
 */
@Composable
fun PhoneApp(ed: Editor, input: CanvasInput) {
    var menu by remember { mutableStateOf(false) }
    var tabs by remember { mutableStateOf(false) }
    BackHandler {
        when {
            ed.hints.held -> ed.hints.dismiss()
            ed.busy != null -> ed.cancelBusy()
            menu -> menu = false
            tabs -> tabs = false
            ed.dialog != null -> ed.dialog = null
            ed.about -> ed.about = false
            ed.actions.adjust != null -> ed.actions.cancelAdjust()
            ed.tab?.floating != null -> ed.actions.cancelFloating()
            ed.sidePanel -> ed.sidePanel = false
            else -> ed.requestExit()
        }
    }
    DionisioTheme(isDark(ed.theme)) {
        CompositionLocalProvider(LocalTyping provides { ed.typing += it }, LocalHints provides ed.hints, LocalExplain provides ed.explain) {
            Box(
                Modifier.fillMaxSize().background(pal.chrome).safeDrawingPadding().background(pal.desk).pointerInput(Unit) {
                    // Cartão aberto por toque longo: o próximo toque só fecha o cartão.
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            if (e.type == PointerEventType.Press && ed.hints.held) {
                                ed.hints.dismiss()
                                e.changes.forEach { it.consume() }
                            }
                        }
                    }
                },
            ) {
                Column(Modifier.fillMaxSize()) {
                    val tab = ed.tab
                    TopBar(ed, { menu = true }, { tabs = true })
                    when {
                        ed.about -> AboutScreen(ed, Modifier.weight(1f))
                        tab == null -> StartScreen(ed, Modifier.weight(1f))
                        else -> {
                            OptionsBar(ed, input)
                            Line()
                            BoxWithConstraints(Modifier.weight(1f)) {
                                val panelMax = maxHeight * 0.55f
                                Column(Modifier.fillMaxSize()) {
                                    key(tab) { CanvasArea(ed, tab, input, Modifier.weight(1f).fillMaxWidth()) }
                                    if (ed.sidePanel || ed.actions.adjust != null) {
                                        Line()
                                        key(tab) { SidePanel(ed, tab, Modifier.heightIn(max = panelMax)) }
                                    }
                                }
                                ZoomChip(tab, Modifier.align(Alignment.TopEnd).padding(8.dp))
                            }
                            Line()
                            ToolStrip(ed)
                        }
                    }
                }
                if (menu) MainMenu(ed) { menu = false }
                if (tabs) TabList(ed) { tabs = false }
                Box(Modifier.fillMaxSize().imePadding()) { Dialogs(ed) }
                GalleryState.request?.let { GalleryScreen(it) }
                Toast(ed, Modifier.align(Alignment.BottomCenter))
                BusyOverlay(ed)
                ed.hints.Watch()
                ed.hints.shown?.let { HintCard(it) }
            }
        }
    }
}

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))

@Composable
private fun TopBar(ed: Editor, openMenu: () -> Unit, openTabs: () -> Unit) {
    val act = ed.actions
    val tab = ed.tab
    tab?.version
    val has = tab != null && act.adjust == null
    Row(Modifier.fillMaxWidth().height(56.dp).background(pal.chrome).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Icons.Outlined.Menu, "Menu", size = 48.dp, iconSize = 24.dp, side = Side.BELOW, onClick = openMenu)
        if (tab == null || ed.about) {
            Logo(28.dp)
            Spacer(Modifier.width(10.dp))
            Text("Dionisio", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        } else {
            Row(
                Modifier.weight(1f).hint(tab.title, Guide["Imagens abertas"]).clip(RoundedCornerShape(10.dp)).clickable(onClick = openTabs).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tab.doc.dirty) Box(Modifier.padding(end = 7.dp).size(7.dp).clip(CircleShape).background(pal.accent))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(tab.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text("${tab.state.width} × ${tab.state.height}" + if (ed.tabs.size > 1) " · ${ed.current + 1} de ${ed.tabs.size}" else "", style = MaterialTheme.typography.labelSmall, color = pal.soft, maxLines = 1)
                }
            }
            IconBtn(Icons.AutoMirrored.Outlined.Undo, "Desfazer", enabled = has && tab.doc.canUndo, size = 44.dp, iconSize = 22.dp) { act.undo() }
            IconBtn(Icons.AutoMirrored.Outlined.Redo, "Refazer", enabled = has && tab.doc.canRedo, size = 44.dp, iconSize = 22.dp) { act.redo() }
            IconBtn(Icons.Outlined.Palette, "Cores, camadas e histórico", selected = ed.sidePanel, size = 44.dp, iconSize = 22.dp) { ed.sidePanel = !ed.sidePanel }
            IconBtn(Icons.Outlined.Save, "Salvar", enabled = has, size = 44.dp, iconSize = 22.dp) { ed.save() }
        }
    }
}

@Composable
private fun ZoomChip(tab: Tab, modifier: Modifier) {
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(pal.panel.copy(alpha = 0.92f)).border(1.dp, pal.line, RoundedCornerShape(12.dp)), verticalAlignment = Alignment.CenterVertically) {
        Text("${(tab.zoom * 100).let { if (it < 10) "%.1f".format(it) else it.roundToInt().toString() }}%", Modifier.hint("Zoom").padding(start = 10.dp), style = MaterialTheme.typography.labelMedium)
        IconBtn(Icons.Outlined.AspectRatio, "Ajustar à tela", size = 40.dp, iconSize = 18.dp) { tab.fit(Tab.MAX_ZOOM) }
    }
}

// ---- Menu

@Composable
private fun MainMenu(ed: Editor, close: () -> Unit) {
    val act = ed.actions
    val tab = ed.tab
    tab?.version
    val has = tab != null && act.adjust == null
    fun run(f: () -> Unit): () -> Unit = { close(); f() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)).blockInput(close)) {
        Column(
            Modifier.fillMaxHeight().widthIn(max = 360.dp).fillMaxWidth(0.86f).background(pal.panel).blockInput().verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
        ) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Logo(30.dp)
                Spacer(Modifier.width(10.dp))
                Text("Dionisio", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconBtn(Icons.Outlined.Close, "Fechar o menu", onClick = close)
            }
            Group("Arquivo") {
                MenuRow("Novo…", Icons.Outlined.NoteAdd, onClick = run { ed.dialog = Dialog.New })
                MenuRow("Abrir…", Icons.Outlined.FileOpen, onClick = run(ed::openDialog))
                MenuRow("Fotografar documento", Icons.Outlined.PhotoCamera, onClick = run(act::scan))
                MenuRow("Salvar", Icons.Outlined.Save, enabled = has, onClick = run { ed.save() })
                MenuRow("Salvar como…", Icons.Outlined.SaveAs, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Save(tab!!) })
                MenuRow("Salvar cópia na galeria", Icons.Outlined.AddPhotoAlternate, enabled = has, onClick = run { saveCopy(ed, tab!!) })
                MenuRow("Compartilhar", Icons.Outlined.Share, enabled = has, onClick = run { share(ed, tab!!) })
                MenuRow("Exportar documento (PDF, Word…)", Icons.AutoMirrored.Outlined.Article, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.ExportDoc })
                MenuRow("Imprimir…", Icons.Outlined.Print, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Print })
                MenuRow("Converter vários arquivos…", Icons.Outlined.PhotoLibrary, onClick = run { ed.dialog = Dialog.Batch })
                MenuRow("Usar como papel de parede", Icons.Outlined.Wallpaper, enabled = has, onClick = run { act.wallpaper("fill") })
                MenuRow("Propriedades da imagem…", Icons.Outlined.Info, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Properties })
                MenuRow("Fechar imagem", Icons.Outlined.Close, enabled = has, onClick = run { ed.close(tab!!) })
            }
            Group("Editar") {
                MenuRow("Recortar", Icons.Outlined.ContentCut, enabled = has, onClick = run(act::cut))
                MenuRow("Copiar", Icons.Outlined.ContentCopy, enabled = has, onClick = run { act.copy() })
                MenuRow("Copiar todas as camadas", enabled = has, onClick = run { act.copy(merged = true) })
                MenuRow("Colar", Icons.Outlined.ContentPaste, onClick = run { act.paste() })
                MenuRow("Colar como nova imagem", onClick = run { act.paste(asNew = true) })
                MenuRow("Inserir imagem de um arquivo…", Icons.Outlined.PhotoLibrary, enabled = has, onClick = run { ed.pickImages("Inserir imagem", multiple = false) { act.insert(it.first()) } })
                MenuRow("Selecionar tudo", enabled = has, onClick = run(act::selectAll))
                MenuRow("Inverter seleção", enabled = has && tab.selection != null, onClick = run(act::invertSelection))
                MenuRow("Tirar seleção", enabled = has && tab.selection != null, onClick = run(act::deselect))
                MenuRow("Apagar seleção", Icons.Outlined.DeleteOutline, enabled = has && (tab.selection != null || tab.floating != null), onClick = run(act::deleteSelection))
                MenuRow("Limpar a camada", enabled = has, onClick = run(act::clearImage))
            }
            Group("Imagem") {
                MenuRow("Redimensionar…", Icons.Outlined.PhotoSizeSelectLarge, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Resize })
                MenuRow("Tamanho da tela…", Icons.Outlined.AspectRatio, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.CanvasSize })
                MenuRow("Cortar na seleção", Icons.Outlined.Crop, enabled = has && (tab.selection != null || tab.crop != null), onClick = run(act::crop))
                MenuRow("Girar 90° à direita", Icons.AutoMirrored.Outlined.RotateRight, enabled = has, onClick = run { act.rotate(1) })
                MenuRow("Girar 90° à esquerda", Icons.AutoMirrored.Outlined.RotateLeft, enabled = has, onClick = run { act.rotate(-1) })
                MenuRow("Girar 180°", enabled = has, onClick = run { act.rotate(2) })
                MenuRow("Inverter na horizontal", Icons.Outlined.Flip, enabled = has, onClick = run { act.flip(true) })
                MenuRow("Inverter na vertical", enabled = has, onClick = run { act.flip(false) })
                MenuRow("Girar e inclinar…", Icons.Outlined.Transform, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Transform })
                MenuRow("Apagar objeto", Icons.Outlined.Healing, enabled = has, onClick = run(act::removeObjectMenu))
                MenuRow("Endireitar documento…", Icons.Outlined.DocumentScanner, enabled = has, onClick = run { ed.chooseTool(Tool.STRAIGHTEN) })
                MenuRow("Remover fundo", Icons.Outlined.PersonOutline, enabled = has, onClick = run(act::cutOut))
                MenuRow("Remover fundo de cor lisa", Icons.Outlined.AutoFixHigh, enabled = has, onClick = run(act::removeBackground))
                MenuRow("Reconhecer texto (OCR)…", Icons.Outlined.TextFields, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Ocr })
                Depth.entries.forEach { d -> MenuRow(d.label, checked = tab?.doc?.depth == d, enabled = has, help = d.help, onClick = run { act.convertDepth(d) }) }
            }
            Group("Camada") {
                MenuRow("Nova camada", Icons.Outlined.Add, enabled = has, onClick = run(act::addLayer))
                MenuRow("Duplicar camada", Icons.Outlined.ContentCopy, enabled = has, onClick = run(act::duplicateLayer))
                MenuRow("Excluir camada", Icons.Outlined.DeleteOutline, enabled = has && tab.state.layers.size > 1, onClick = run(act::deleteLayer))
                MenuRow("Mesclar com a de baixo", enabled = has && tab.state.active > 0, onClick = run(act::mergeDown))
                MenuRow("Achatar imagem", Icons.Outlined.Layers, enabled = has && tab.state.layers.size > 1, onClick = run(act::flatten))
            }
            Group("Ajustes") {
                MenuRow("Cor e luz…", Icons.Outlined.Tune, enabled = has, onClick = run { act.openAdjust(AdjustPanel.Color) })
                MenuRow("Filtros…", Icons.Outlined.FilterVintage, enabled = has, onClick = run { act.openAdjust(AdjustPanel.Looks) })
                MenuRow("Níveis automáticos", Icons.Outlined.AutoAwesome, enabled = has, onClick = run(act::autoLevels))
                MenuRow("Inverter cores", Icons.Outlined.InvertColors, enabled = has, onClick = run(act::invertColors))
                Effect.entries.forEach { e -> MenuRow("${e.label}…", enabled = has, help = e.help, onClick = run { act.openAdjust(AdjustPanel.Fx(e)) }) }
            }
            Group("Exibir") {
                MenuRow("Réguas", checked = ed.rulers, onClick = run(ed::toggleRulers))
                MenuRow("Grade de pixels (a partir de 800%)", checked = ed.grid, onClick = run(ed::toggleGrid))
                ThemeMode.entries.forEach { m -> MenuRow("Tema: ${m.label}", checked = ed.theme == m, onClick = run { ed.chooseTheme(m) }) }
            }
            Group("Ajuda") {
                MenuRow("Explicações ao tocar e segurar", checked = ed.explain, onClick = run(ed::toggleExplain))
                MenuRow("Preferências…", Icons.Outlined.Settings, onClick = run { ed.dialog = Dialog.Preferences })
                MenuRow("Verificar atualização", onClick = run { act.cancelAdjust(); ed.about = true; ed.updater.check() })
                MenuRow("Sobre o Dionisio", Icons.Outlined.Info, onClick = run { act.cancelAdjust(); ed.about = true })
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(title == "Arquivo") }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = pal.accent)
            Text(if (open) "−" else "+", style = MaterialTheme.typography.titleMedium, color = pal.soft)
        }
        if (open) Column(Modifier.padding(horizontal = 8.dp), content = content)
        Line()
    }
}

/** Lista das imagens abertas, para trocar de uma para outra. */
@Composable
private fun TabList(ed: Editor, close: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)).blockInput(close), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.padding(top = 60.dp, start = 12.dp, end = 12.dp).widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(pal.panel).blockInput().padding(8.dp)) {
            ed.tabs.forEachIndexed { i, t ->
                key(t) {
                    t.version
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (i == ed.current) pal.ice else Color.Transparent).clickable { ed.select(i); close() }.padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (t.doc.dirty) Box(Modifier.padding(end = 8.dp).size(7.dp).clip(CircleShape).background(pal.accent))
                        Text(t.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconBtn(Icons.Outlined.Close, "Fechar", size = 44.dp, iconSize = 18.dp, tint = pal.soft) { ed.close(t); if (ed.tabs.isEmpty()) close() }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton("Nova imagem", icon = Icons.Outlined.NoteAdd) { close(); ed.dialog = Dialog.New }
                AppButton("Abrir…", icon = Icons.Outlined.FileOpen) { close(); ed.openDialog() }
            }
        }
    }
}

/** Foto nova no álbum Dionisio da galeria, sem mexer na original. */
private fun saveCopy(ed: Editor, t: Tab) = export(ed, t, "Não foi possível salvar na galeria", { Photos.add(it) }) { ed.toast("Cópia salva na galeria, no álbum Dionisio") }

/** Manda a imagem para outro aplicativo. */
private fun share(ed: Editor, t: Tab) = export(ed, t, "Não foi possível compartilhar", {}) { f ->
    val act = AppContext.activity ?: return@export
    val uri = FileProvider.getUriForFile(act, act.packageName + ".files", f)
    val i = Intent(Intent.ACTION_SEND).setType(Vault.mime(f.extension)).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    act.startActivity(Intent.createChooser(i, "Compartilhar ${f.name}"))
}

/** Gera um arquivo comum: JPEG quando a imagem é opaca, PNG quando tem transparência. */
private fun export(ed: Editor, t: Tab, error: String, work: (File) -> Unit, done: (File) -> Unit) {
    ed.actions.commitAll()
    val state = t.state
    ed.busy("Preparando a imagem…", error, {
        val dir = File(AppContext.app.cacheDir, "compartilhar").apply { mkdirs() }
        dir.listFiles()?.filter { !it.name.startsWith("copia-") }?.forEach { it.delete() }
        val opaque = state.flatten(Depth.EIGHT).use { img -> img.readArgb().all { it ushr 24 == 255 } }
        val f = File(dir, ed.baseName(t) + if (opaque) ".jpg" else ".png")
        Codecs.save(state, t.doc.depth, t.doc.dpi, f, if (opaque) ImageFormat.JPEG else ImageFormat.PNG, SaveOptions(quality = 92))
        work(f)
        f
    }, done)
}

// ---- Tela inicial

@Composable
private fun StartScreen(ed: Editor, modifier: Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(heroBrush).padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(64.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("Dionisio", style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp), color = Color(0xFFFFFDF8))
                    Text("Pinte, corte e converta. Do JPEG XL ao Word.", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFE4EEF3))
                }
            }
            Spacer(Modifier.height(18.dp))
            HeroButton("Abrir imagem", Icons.Outlined.FileOpen, true, Modifier.fillMaxWidth(), onClick = ed::openDialog)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroButton("Colar", Icons.Outlined.ContentPaste, false, Modifier.weight(1f), Guide["Colar como imagem"]) { ed.actions.paste(asNew = true) }
                HeroButton("Fotografar", Icons.Outlined.PhotoCamera, false, Modifier.weight(1f), Guide["Fotografar documento"]) { ed.actions.scan() }
            }
            Spacer(Modifier.height(8.dp))
            HeroButton("Converter vários", Icons.Outlined.PhotoLibrary, false, Modifier.fillMaxWidth()) { ed.dialog = Dialog.Batch }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Começar do zero", Modifier.weight(1f))
                AppButton("Outro tamanho…", kind = Btn.GHOST) { ed.dialog = Dialog.New }
            }
            presets.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { p ->
                        Row(
                            Modifier.weight(1f).hint(p.label).clip(RoundedCornerShape(14.dp)).background(pal.card).border(1.dp, pal.line, RoundedCornerShape(14.dp))
                                .clickable { ed.newDocument(p.w, p.h, Depth.EIGHT, 0xFFFFFFFF.toInt(), p.dpi) }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val k = 30f / maxOf(p.w, p.h)
                            Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                                Box(Modifier.size((p.w * k).dp, (p.h * k).dp).clip(RoundedCornerShape(3.dp)).background(pal.ice).border(1.dp, pal.iceStrong, RoundedCornerShape(3.dp)))
                            }
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(p.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(p.about, style = MaterialTheme.typography.labelSmall, color = pal.soft, maxLines = 1)
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Recentes")
            if (ed.recents.isEmpty()) Text("As imagens que você abrir aparecem nesta lista. Também dá para compartilhar uma foto da galeria com o Dionisio.", color = pal.soft)
            ed.recents.take(8).forEach { path -> RecentRow(ed, File(path)) }
        }
        val update by ed.updater.state.collectAsState()
        (update as? Updater.State.Available)?.let { u -> AppButton("Versão ${u.release.version} disponível", kind = Btn.PRIMARY) { ed.about = true } }
    }
}

@Composable
private fun HeroButton(text: String, icon: ImageVector, main: Boolean, modifier: Modifier, help: Help? = Guide[text], onClick: () -> Unit) {
    val fg = if (main) Color(0xFF1F4459) else Color(0xFFFFFDF8)
    Row(
        modifier.hint(text, help).clip(RoundedCornerShape(12.dp)).background(if (main) Color(0xFFFFFDF8) else Color.White.copy(alpha = 0.14f)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = fg)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

@Composable
private fun RecentRow(ed: Editor, f: File) {
    Row(
        Modifier.fillMaxWidth().hint(f.name, Guide["Arquivo recente"]).clip(RoundedCornerShape(12.dp)).background(pal.card).border(1.dp, pal.line, RoundedCornerShape(12.dp)).clickable {
            val ready = Vault.refresh(f)
            if (ready != null) ed.open(listOf(ready)) else {
                ed.forget(f.path)
                ed.toast("${f.name} não pode mais ser aberto daqui. Use Abrir imagem.")
            }
        }.padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp, 30.dp).clip(RoundedCornerShape(7.dp)).background(pal.ice), contentAlignment = Alignment.Center) {
            Text(f.extension.uppercase().take(4).let { if (it == "DION") "PROJ" else it }, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = pal.accent)
        }
        val place = remember(f) { Vault.placeOf(f) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (place != null) Text(place, style = MaterialTheme.typography.labelSmall, color = pal.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconBtn(Icons.Outlined.Close, "Tirar da lista", size = 44.dp, iconSize = 16.dp, tint = pal.faint) { ed.forget(f.path) }
    }
}

// ---- Avisos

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
    AnimatedVisibility(text != null, modifier.padding(bottom = 84.dp, start = 16.dp, end = 16.dp), fadeIn(), fadeOut()) {
        Text(last, Modifier.widthIn(max = 560.dp).clip(RoundedCornerShape(12.dp)).background(pal.ink).clickable { ed.message = null }.padding(horizontal = 18.dp, vertical = 12.dp), color = pal.card)
    }
}

@Composable
private fun BusyOverlay(ed: Editor) {
    val b = ed.busy ?: return
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(300)
        show = true
    }
    Box(Modifier.fillMaxSize().background(if (show) pal.desk.copy(alpha = 0.6f) else Color.Transparent).blockInput(), contentAlignment = Alignment.Center) {
        if (show) Column(
            Modifier.padding(24.dp).clip(RoundedCornerShape(16.dp)).background(pal.panel).border(1.dp, pal.line, RoundedCornerShape(16.dp)).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(Modifier.size(28.dp), color = pal.accent, trackColor = pal.ice, strokeWidth = 3.dp)
            Text(b.label, Modifier.padding(vertical = 14.dp))
            AppButton("Cancelar", kind = Btn.GHOST) { ed.cancelBusy() }
        }
    }
}
