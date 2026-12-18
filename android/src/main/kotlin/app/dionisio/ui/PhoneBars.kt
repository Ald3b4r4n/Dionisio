package app.dionisio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.RotateLeft
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Listas que sobem da parte de baixo da tela. */
enum class PhoneSheet { TOOLS, IMAGE }

/** Ferramentas com nome e, embaixo, os assuntos do aplicativo. Com pouca altura, tudo numa faixa só. */
@Composable
fun BottomBars(ed: Editor, open: (PhoneSheet) -> Unit) {
    val act = ed.actions
    val low = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 520.dp
    @Composable
    fun areas(cell: Modifier) {
        LabelBtn(Icons.Outlined.Apps, "Ferramentas", cell, help = Guide["Todas as ferramentas"]) { open(PhoneSheet.TOOLS) }
        LabelBtn(Icons.Outlined.FilterVintage, "Filtros", cell) { act.openAdjust(AdjustPanel.Looks) }
        LabelBtn(Icons.Outlined.Tune, "Cor e luz", cell) { act.openAdjust(AdjustPanel.Color) }
        LabelBtn(Icons.Outlined.PhotoSizeSelectLarge, "Imagem", cell, help = Guide["Funções da imagem"]) { open(PhoneSheet.IMAGE) }
        LabelBtn(Icons.Outlined.Layers, "Camadas", cell, selected = ed.sidePanel, help = Guide["Cores, camadas e histórico"]) { ed.layersFirst = true; ed.sidePanel = !ed.sidePanel }
    }
    if (low) {
        Row(Modifier.fillMaxWidth().background(pal.chrome), verticalAlignment = Alignment.CenterVertically) {
            areas(Modifier.width(66.dp))
            ToolStrip(ed, Modifier.weight(1f))
        }
    } else {
        ToolStrip(ed)
        Line()
        Row(Modifier.fillMaxWidth().background(pal.chrome).padding(horizontal = 4.dp, vertical = 3.dp)) { areas(Modifier.weight(1f)) }
    }
}

/** Botões sobre a imagem para o que está em andamento: ficam à vista, sem procurar em barra nem menu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CanvasActions(ed: Editor, tab: Tab, modifier: Modifier) {
    val act = ed.actions
    tab.version
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            tab.text != null -> Chip("Fixar", Icons.Outlined.Check, true) { act.commitText() }
            tab.floating != null -> {
                Chip("Fixar", Icons.Outlined.Check, true) { act.commitFloating() }
                Chip("Descartar", Icons.Outlined.Close) { act.cancelFloating() }
            }
            tab.crop != null -> {
                Chip("Cortar", Icons.Outlined.Check, true) { act.crop() }
                Chip("Cancelar", Icons.Outlined.Close) { ed.backToPreviousTool() }
            }
            tab.quad != null -> {
                Chip("Endireitar", Icons.Outlined.Check, true) { act.straighten() }
                Chip("Cancelar", Icons.Outlined.Close) { ed.backToPreviousTool() }
            }
            else -> {
                if (tab.selection != null) Chip("Tirar seleção", Icons.Outlined.Close, true) { act.deselect() }
                if (act.filter != null) Chip("Tirar filtro", Icons.Outlined.Close) { act.removeFilter() }
            }
        }
    }
}

@Composable
private fun Chip(text: String, icon: ImageVector, main: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.hint(text, side = Side.ABOVE).clip(shape).background(if (main) pal.accent else pal.panel).border(1.dp, if (main) pal.accent else pal.line, shape)
            .clickable(onClick = onClick).padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (main) pal.onAccent else pal.ink
        Icon(icon, null, Modifier.size(18.dp), tint = c)
        Text(text, Modifier.padding(start = 7.dp), style = MaterialTheme.typography.labelLarge, color = c, maxLines = 1)
    }
}

private class Tile(val text: String, val icon: ImageVector, val help: Help?, val on: Boolean = false, val run: () -> Unit)

@Composable
fun PhoneSheetView(ed: Editor, sheet: PhoneSheet, close: () -> Unit) {
    val act = ed.actions
    fun dialog(d: Dialog): () -> Unit = { act.commitAll(); ed.dialog = d }
    fun tile(text: String, icon: ImageVector, run: () -> Unit) = Tile(text, icon, Guide[text], run = run)
    val sections = when (sheet) {
        PhoneSheet.TOOLS -> toolSections.map { (title, tools) -> title to tools.map { t -> Tile(t.label, t.icon, t.help, ed.tool == t) { ed.chooseTool(t) } } }
        PhoneSheet.IMAGE -> listOf(
            "Cortar e girar" to listOf(
                Tile("Cortar", Tool.CROP.icon, Tool.CROP.help) { ed.chooseTool(Tool.CROP) },
                tile("Girar 90° à esquerda", Icons.AutoMirrored.Outlined.RotateLeft) { act.rotate(-1) },
                tile("Girar 90° à direita", Icons.AutoMirrored.Outlined.RotateRight) { act.rotate(1) },
                tile("Inverter na horizontal", Icons.Outlined.Flip) { act.flip(true) },
                tile("Girar e inclinar", Icons.Outlined.Transform, dialog(Dialog.Transform)),
                Tile("Mudar tamanho", Icons.Outlined.PhotoSizeSelectLarge, Guide["Redimensionar"], run = dialog(Dialog.Resize)),
                tile("Tamanho da tela", Icons.Outlined.AspectRatio, dialog(Dialog.CanvasSize)),
                tile("Endireitar documento", Icons.Outlined.DocumentScanner) { ed.chooseTool(Tool.STRAIGHTEN) },
            ),
            "Melhorar e limpar" to listOf(
                tile("Remover fundo", Icons.Outlined.PersonOutline, act::cutOut),
                tile("Apagar objeto", Icons.Outlined.Healing, act::removeObjectMenu),
                tile("Níveis automáticos", Icons.Outlined.AutoAwesome, act::autoLevels),
                tile("Inserir imagem de um arquivo", Icons.Outlined.AddPhotoAlternate) { ed.pickImages("Inserir imagem", multiple = false) { act.insert(it.first()) } },
            ),
            "Documento e texto" to listOf(
                tile("Reconhecer texto (OCR)", Icons.Outlined.TextFields, dialog(Dialog.Ocr)),
                tile("Exportar documento (PDF, Word…)", Icons.AutoMirrored.Outlined.Article, dialog(Dialog.ExportDoc)),
                tile("Imprimir", Icons.Outlined.Print, dialog(Dialog.Print)),
                tile("Compartilhar", Icons.Outlined.Share) { ed.tab?.let { share(ed, it) } },
            ),
        )
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)).blockInput(close), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight(0.86f).wrapContentHeight(Alignment.Bottom).clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(pal.panel).blockInput().padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (sheet == PhoneSheet.TOOLS) "Todas as ferramentas" else "Funções da imagem", Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleMedium)
                IconBtn(Icons.Outlined.Close, "Fechar", size = 44.dp, onClick = close)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sections.forEach { (title, tiles) ->
                    Text(title, Modifier.padding(start = 4.dp, top = 8.dp), style = MaterialTheme.typography.labelMedium, color = pal.soft)
                    tiles.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { TileView(it, Modifier.weight(1f)) { close(); it.run() } }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TileView(t: Tile, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.hint(t.text, t.help, side = Side.ABOVE).clip(RoundedCornerShape(12.dp)).background(if (t.on) pal.accent else pal.ice).clickable(onClick = onClick).height(78.dp).padding(horizontal = 4.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val c = if (t.on) pal.onAccent else pal.ink
        Icon(t.icon, null, Modifier.size(24.dp), tint = c)
        Text(t.text.substringBefore(" ("), Modifier.padding(top = 5.dp), style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp), color = c, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
