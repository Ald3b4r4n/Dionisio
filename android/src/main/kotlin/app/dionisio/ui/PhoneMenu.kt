package app.dionisio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.RotateLeft
import androidx.compose.material.icons.automirrored.outlined.RotateRight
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
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SaveAs
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Wallpaper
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.dionisio.engine.Depth
import app.dionisio.engine.Effect
import java.text.Normalizer

/** Tudo o que o menu oferece, como dados: a lista e a procura usam a mesma fonte. */
private class Item(val text: String, val icon: ImageVector?, val enabled: Boolean, val checked: Boolean, val help: Help?, val run: () -> Unit)
private class Group(val title: String, val icon: ImageVector, val about: String, val items: List<Item>)

private class Items {
    val all = ArrayList<Item>()
    fun item(text: String, icon: ImageVector? = null, checked: Boolean = false, enabled: Boolean = true, help: Help? = Guide[text], onClick: () -> Unit) {
        all += Item(text, icon, enabled, checked, help, onClick)
    }
}

private val groupIcons = mapOf(
    "Arquivo" to Icons.Outlined.FolderOpen, "Editar" to Icons.Outlined.ContentCut, "Imagem" to Icons.Outlined.Crop, "Camada" to Icons.Outlined.Layers,
    "Ajustes" to Icons.Outlined.Tune, "Exibir" to Icons.Outlined.Visibility, "Ajuda" to Icons.Outlined.Info,
)
private val groupAbout = mapOf(
    "Arquivo" to "Abrir, salvar, compartilhar, PDF, imprimir", "Editar" to "Copiar, colar, seleção, inserir foto", "Imagem" to "Cortar, girar, tamanho, tirar fundo, ler texto",
    "Camada" to "Criar, duplicar, juntar", "Ajustes" to "Cor e luz, filtros e efeitos", "Exibir" to "Réguas, grade e tema claro ou escuro", "Ajuda" to "Explicações e atualização",
)

private fun menuGroups(ed: Editor, close: () -> Unit): List<Group> {
    val act = ed.actions
    val tab = ed.tab
    val has = tab != null && act.adjust == null
    fun run(f: () -> Unit): () -> Unit = { close(); f() }
    return buildList {
        fun group(title: String, f: Items.() -> Unit) = add(Group(title, groupIcons.getValue(title), groupAbout.getValue(title), Items().apply(f).all))
        group("Arquivo") {
            item("Novo…", Icons.Outlined.NoteAdd, onClick = run { ed.dialog = Dialog.New })
            item("Abrir…", Icons.Outlined.FileOpen, onClick = run(ed::openDialog))
            item("Fotografar documento", Icons.Outlined.PhotoCamera, onClick = run(act::scan))
            item("Salvar", Icons.Outlined.Save, enabled = has, onClick = run { ed.save() })
            item("Salvar como…", Icons.Outlined.SaveAs, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Save(tab!!) })
            item("Salvar cópia na galeria", Icons.Outlined.AddPhotoAlternate, enabled = has, onClick = run { saveCopy(ed, tab!!) })
            item("Compartilhar", Icons.Outlined.Share, enabled = has, onClick = run { share(ed, tab!!) })
            item("Exportar documento (PDF, Word…)", Icons.AutoMirrored.Outlined.Article, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.ExportDoc })
            item("Imprimir…", Icons.Outlined.Print, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Print })
            item("Converter vários arquivos…", Icons.Outlined.PhotoLibrary, onClick = run { ed.dialog = Dialog.Batch })
            item("Usar como papel de parede", Icons.Outlined.Wallpaper, enabled = has, onClick = run { act.wallpaper("fill") })
            item("Propriedades da imagem…", Icons.Outlined.Info, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Properties })
            item("Fechar imagem", Icons.Outlined.Close, enabled = has, onClick = run { ed.close(tab!!) })
        }
        group("Editar") {
            item("Recortar", Icons.Outlined.ContentCut, enabled = has, onClick = run(act::cut))
            item("Copiar", Icons.Outlined.ContentCopy, enabled = has, onClick = run { act.copy() })
            item("Copiar todas as camadas", enabled = has, onClick = run { act.copy(merged = true) })
            item("Colar", Icons.Outlined.ContentPaste, onClick = run { act.paste() })
            item("Colar como nova imagem", onClick = run { act.paste(asNew = true) })
            item("Inserir imagem de um arquivo…", Icons.Outlined.PhotoLibrary, enabled = has, onClick = run { ed.pickImages("Inserir imagem", multiple = false) { act.insert(it.first()) } })
            item("Selecionar tudo", enabled = has, onClick = run(act::selectAll))
            item("Inverter seleção", enabled = has && tab.selection != null, onClick = run(act::invertSelection))
            item("Tirar seleção", enabled = has && tab.selection != null, onClick = run(act::deselect))
            item("Apagar seleção", Icons.Outlined.DeleteOutline, enabled = has && (tab.selection != null || tab.floating != null), onClick = run(act::deleteSelection))
            item("Limpar a camada", enabled = has, onClick = run(act::clearImage))
        }
        group("Imagem") {
            item("Redimensionar…", Icons.Outlined.PhotoSizeSelectLarge, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Resize })
            item("Tamanho da tela…", Icons.Outlined.AspectRatio, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.CanvasSize })
            item("Cortar na seleção", Icons.Outlined.Crop, enabled = has && (tab.selection != null || tab.crop != null), onClick = run(act::crop))
            item("Girar 90° à direita", Icons.AutoMirrored.Outlined.RotateRight, enabled = has, onClick = run { act.rotate(1) })
            item("Girar 90° à esquerda", Icons.AutoMirrored.Outlined.RotateLeft, enabled = has, onClick = run { act.rotate(-1) })
            item("Girar 180°", enabled = has, onClick = run { act.rotate(2) })
            item("Inverter na horizontal", Icons.Outlined.Flip, enabled = has, onClick = run { act.flip(true) })
            item("Inverter na vertical", enabled = has, onClick = run { act.flip(false) })
            item("Girar e inclinar…", Icons.Outlined.Transform, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Transform })
            item("Apagar objeto", Icons.Outlined.Healing, enabled = has, onClick = run(act::removeObjectMenu))
            item("Endireitar documento…", Icons.Outlined.DocumentScanner, enabled = has, onClick = run { ed.chooseTool(Tool.STRAIGHTEN) })
            item("Remover fundo", Icons.Outlined.PersonOutline, enabled = has, onClick = run(act::cutOut))
            item("Remover fundo de cor lisa", Icons.Outlined.AutoFixHigh, enabled = has, onClick = run(act::removeBackground))
            item("Reconhecer texto (OCR)…", Icons.Outlined.TextFields, enabled = has, onClick = run { act.commitAll(); ed.dialog = Dialog.Ocr })
            Depth.entries.forEach { d -> item(d.label, checked = tab?.doc?.depth == d, enabled = has, help = d.help, onClick = run { act.convertDepth(d) }) }
        }
        group("Camada") {
            item("Nova camada", Icons.Outlined.Add, enabled = has, onClick = run(act::addLayer))
            item("Duplicar camada", Icons.Outlined.ContentCopy, enabled = has, onClick = run(act::duplicateLayer))
            item("Excluir camada", Icons.Outlined.DeleteOutline, enabled = has && tab.state.layers.size > 1, onClick = run(act::deleteLayer))
            item("Mesclar com a de baixo", enabled = has && tab.state.active > 0, onClick = run(act::mergeDown))
            item("Achatar imagem", Icons.Outlined.Layers, enabled = has && tab.state.layers.size > 1, onClick = run(act::flatten))
        }
        group("Ajustes") {
            item("Cor e luz…", Icons.Outlined.Tune, enabled = has, onClick = run { act.openAdjust(AdjustPanel.Color) })
            item("Filtros…", Icons.Outlined.FilterVintage, enabled = has, onClick = run { act.openAdjust(AdjustPanel.Looks) })
            item("Níveis automáticos", Icons.Outlined.AutoAwesome, enabled = has, onClick = run(act::autoLevels))
            item("Inverter cores", Icons.Outlined.InvertColors, enabled = has, onClick = run(act::invertColors))
            Effect.entries.forEach { e -> item("${e.label}…", enabled = has, help = e.help, onClick = run { act.openAdjust(AdjustPanel.Fx(e)) }) }
        }
        group("Exibir") {
            item("Réguas", checked = ed.rulers, onClick = run(ed::toggleRulers))
            item("Grade de pixels (a partir de 800%)", checked = ed.grid, onClick = run(ed::toggleGrid))
            ThemeMode.entries.forEach { m -> item("Tema: ${m.label}", checked = ed.theme == m, onClick = run { ed.chooseTheme(m) }) }
        }
        group("Ajuda") {
            item("Explicações ao tocar e segurar", checked = ed.explain, onClick = run(ed::toggleExplain))
            item("Verificar atualização", onClick = run { act.cancelAdjust(); ed.about = true; ed.updater.check() })
        }
    }
}

private val accents = Regex("\\p{Mn}+")
private fun plain(t: String) = accents.replace(Normalizer.normalize(t, Normalizer.Form.NFD), "").lowercase()

/** Cada palavra escrita precisa aparecer no nome ou na explicação; nomes vêm antes. */
private fun search(items: List<Item>, q: String): List<Item> {
    val words = plain(q).split(' ').filter { it.isNotBlank() }
    return items.filter { i -> plain(i.text + " " + i.help?.what.orEmpty()).let { t -> words.all { it in t } } }.sortedBy { i -> if (words.all { it in plain(i.text) }) 0 else 1 }
}

@Composable
fun MainMenu(ed: Editor, close: () -> Unit) {
    val act = ed.actions
    ed.tab?.version
    val groups = menuGroups(ed, close)
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)).blockInput(close)) {
        Column(Modifier.fillMaxHeight().widthIn(max = 380.dp).fillMaxWidth(0.9f).background(pal.panel).blockInput().imePadding()) {
            Row(Modifier.padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Logo(30.dp)
                Spacer(Modifier.width(10.dp))
                Text("Dionisio", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconBtn(Icons.Outlined.Close, "Fechar o menu", size = 44.dp, onClick = close)
            }
            Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp).hint("Procurar uma função"), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, Modifier.padding(end = 8.dp).size(20.dp), tint = pal.soft)
                Field(query, Modifier.weight(1f), placeholder = "Procurar uma função") { query = it }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                if (query.isNotBlank()) {
                    val tools = Tool.entries.map { t -> Item(t.label, t.icon, ed.tab != null, false, t.help) { close(); ed.chooseTool(t) } }
                    val last = listOf(
                        Item("Preferências", Icons.Outlined.Settings, true, false, Guide["Preferências"]) { close(); ed.dialog = Dialog.Preferences },
                        Item("Sobre o Dionisio", Icons.Outlined.Info, true, false, Guide["Sobre o Dionisio"]) { close(); act.cancelAdjust(); ed.about = true },
                    )
                    val found = search(tools + groups.flatMap { it.items } + last, query)
                    found.forEach { i -> MenuRow(i.text, i.icon, checked = i.checked, enabled = i.enabled, help = i.help, onClick = i.run) }
                    if (found.isEmpty()) Text("Nada com esse nome. Tente outra palavra.", Modifier.padding(18.dp), color = pal.soft)
                } else groups.forEach { g ->
                    val on = open == g.title
                    Row(Modifier.fillMaxWidth().hint(g.title, Guide["Menu ${g.title}"]).clickable { open = if (on) null else g.title }.padding(horizontal = 18.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(g.icon, null, Modifier.size(22.dp), tint = pal.accent)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(g.title, style = MaterialTheme.typography.titleSmall)
                            Text(g.about, style = MaterialTheme.typography.bodySmall, color = pal.soft, maxLines = 2)
                        }
                        Icon(if (on) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, Modifier.size(20.dp), tint = pal.soft)
                    }
                    if (on) Column(Modifier.padding(horizontal = 8.dp)) {
                        if (ed.tab == null && g.items.any { !it.enabled }) Text("Abra uma imagem para usar o que está apagado.", Modifier.padding(start = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = pal.accent)
                        g.items.forEach { i -> MenuRow(i.text, i.icon, checked = i.checked, enabled = i.enabled, help = i.help, onClick = i.run) }
                    }
                    Line()
                }
            }
            // Fora da lista que rola: sempre à vista.
            Line()
            Column(Modifier.background(pal.chrome).padding(vertical = 4.dp)) {
                MenuRow("Preferências…", Icons.Outlined.Settings) { close(); ed.dialog = Dialog.Preferences }
                MenuRow("Sobre o Dionisio", Icons.Outlined.Info) { close(); act.cancelAdjust(); ed.about = true }
            }
        }
    }
}
