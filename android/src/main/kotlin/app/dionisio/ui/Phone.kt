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
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Settings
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
    var sheet by remember { mutableStateOf<PhoneSheet?>(null) }
    BackHandler {
        when {
            ed.hints.held -> ed.hints.dismiss()
            ed.busy != null -> ed.cancelBusy()
            menu -> menu = false
            tabs -> tabs = false
            sheet != null -> sheet = null
            ed.dialog != null -> ed.dialog = null
            ed.about -> ed.about = false
            ed.actions.adjust != null -> ed.actions.cancelAdjust()
            ed.tab?.floating != null -> ed.actions.cancelFloating()
            ed.tab?.text != null -> ed.actions.commitText()
            ed.tab?.crop != null || ed.tab?.quad != null -> ed.backToPreviousTool()
            ed.sidePanel -> ed.sidePanel = false
            ed.tab?.selection != null -> ed.actions.deselect()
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
                            val adjusting = ed.actions.adjust != null
                            if (!adjusting) {
                                OptionsBar(ed, input)
                                Line()
                            }
                            BoxWithConstraints(Modifier.weight(1f)) {
                                val photo = @Composable { m: Modifier ->
                                    Box(m) {
                                        key(tab) { CanvasArea(ed, tab, input, Modifier.fillMaxSize()) }
                                        ZoomChip(tab, Modifier.align(Alignment.TopEnd).padding(8.dp))
                                        if (!adjusting && !input.active) CanvasActions(ed, tab, Modifier.align(Alignment.BottomCenter).padding(10.dp))
                                    }
                                }
                                val panel = ed.sidePanel || adjusting
                                // Com o celular deitado, o painel vai para o lado e a foto fica com a altura toda.
                                if (maxWidth > maxHeight * 1.3f) Row(Modifier.fillMaxSize()) {
                                    val w = (this@BoxWithConstraints.maxWidth * 0.5f).coerceAtMost(420.dp)
                                    photo(Modifier.weight(1f).fillMaxHeight())
                                    if (panel) key(tab) { SidePanel(ed, tab, Modifier.width(w).fillMaxHeight()) }
                                } else {
                                    val panelMax = maxHeight * (if (adjusting) 0.64f else 0.55f)
                                    Column(Modifier.fillMaxSize()) {
                                        photo(Modifier.weight(1f).fillMaxWidth())
                                        if (panel) {
                                            Line()
                                            key(tab) { SidePanel(ed, tab, Modifier.heightIn(max = panelMax)) }
                                        }
                                    }
                                }
                            }
                            // Ajustando, a tela fica para a foto e as opções do ajuste.
                            if (!adjusting) {
                                Line()
                                BottomBars(ed) { sheet = it }
                            }
                        }
                    }
                }
                sheet?.let { PhoneSheetView(ed, it) { sheet = null } }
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
internal fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))

@Composable
private fun TopBar(ed: Editor, openMenu: () -> Unit, openTabs: () -> Unit) {
    val act = ed.actions
    val tab = ed.tab
    tab?.version
    val adjust = act.adjust
    Row(Modifier.fillMaxWidth().height(58.dp).background(pal.chrome).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val cell = Modifier.width(56.dp)
        if (adjust != null && !ed.about) {
            val title = when (adjust) { AdjustPanel.Color -> "Cor e luz"; AdjustPanel.Looks -> "Filtros"; is AdjustPanel.Fx -> "Efeitos" }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text("A foto só muda de vez quando você tocar em Aplicar", style = MaterialTheme.typography.labelSmall, color = pal.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            return@Row
        }
        LabelBtn(Icons.Outlined.Menu, "Menu", cell, onClick = openMenu)
        if (tab == null || ed.about) {
            Spacer(Modifier.width(6.dp))
            Logo(28.dp)
            Spacer(Modifier.width(10.dp))
            Text("Dionisio", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (!ed.about) LabelBtn(Icons.Outlined.Info, "Sobre", cell, help = Guide["Sobre o Dionisio"]) { ed.about = true }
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
            LabelBtn(Icons.AutoMirrored.Outlined.Undo, "Desfazer", cell, enabled = act.undoLabel != null) { act.undo() }
            LabelBtn(Icons.AutoMirrored.Outlined.Redo, "Refazer", cell, enabled = tab.doc.canRedo && tab.floating == null) { act.redo() }
            LabelBtn(Icons.Outlined.Save, "Salvar", cell) { ed.save() }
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
internal fun saveCopy(ed: Editor, t: Tab) = export(ed, t, "Não foi possível salvar na galeria", { Photos.add(it) }) { ed.toast("Cópia salva na galeria, no álbum Dionisio") }

/** Manda a imagem para outro aplicativo. */
internal fun share(ed: Editor, t: Tab) = export(ed, t, "Não foi possível compartilhar", {}) { f ->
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
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeCard("Preferências", Icons.Outlined.Settings, Modifier.weight(1f), Guide["Preferências"]) { ed.dialog = Dialog.Preferences }
            HomeCard("Sobre", Icons.Outlined.Info, Modifier.weight(1f), Guide["Sobre o Dionisio"]) { ed.about = true }
        }
        val update by ed.updater.state.collectAsState()
        (update as? Updater.State.Available)?.let { u -> AppButton("Versão ${u.release.version} disponível", kind = Btn.PRIMARY) { ed.about = true } }
    }
}

@Composable
private fun HomeCard(text: String, icon: ImageVector, modifier: Modifier, help: Help?, onClick: () -> Unit) {
    Row(
        modifier.hint(text, help).clip(RoundedCornerShape(14.dp)).background(pal.card).border(1.dp, pal.line, RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = pal.accent)
        Text(text, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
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
    AnimatedVisibility(text != null, modifier.padding(bottom = 128.dp, start = 16.dp, end = 16.dp), fadeIn(), fadeOut()) {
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
