package app.dionisio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.dionisio.docs.DocExport
import app.dionisio.docs.DocFormat
import app.dionisio.docs.DocOptions
import app.dionisio.docs.Orientation
import app.dionisio.docs.Page
import app.dionisio.docs.PageLayout
import app.dionisio.docs.PageSetup
import app.dionisio.docs.Paper
import app.dionisio.docs.Printing
import app.dionisio.docs.Scaling
import app.dionisio.docs.TextMode
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Folhas como sairão no papel, usando a mesma diagramação da impressão e do PDF. */
@Composable
private fun PagesPreview(tabs: List<Tab>, setup: PageSetup, gray: Boolean, textOnly: Boolean, modifier: Modifier) {
    val images = remember(tabs) { tabs.take(12).map { reduced(it.state, 700, 0xFFFFFFFF.toInt()) } }
    val pages: List<Triple<Page, Int, Tab>> = remember(tabs, setup) {
        tabs.take(12).flatMapIndexed { i, t -> PageLayout.pages(setup, t.state.width, t.state.height, t.doc.dpi).map { Triple(it, i, t) } }
    }
    val total = remember(tabs, setup) { tabs.sumOf { t -> PageLayout.pages(setup, t.state.width, t.state.height, t.doc.dpi).size } }
    val p = pal
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth().weight(1f).hint("Prévia das páginas").clip(RoundedCornerShape(12.dp)).background(p.desk).padding(14.dp)) {
            val n = pages.size.coerceIn(1, 16)
            val cols = if (setup.scaling == Scaling.POSTER && tabs.size == 1) setup.posterCols else ceil(sqrt(n * size.width / size.height / (pages[0].first.width / pages[0].first.height))).toInt().coerceIn(1, n)
            val rows = (n + cols - 1) / cols
            val gap = 10.dp.toPx()
            val cw = (size.width - gap * (cols - 1)) / cols
            val ch = (size.height - gap * (rows - 1)) / rows
            pages.take(n).forEachIndexed { i, (pg, img, t) ->
                val k = min(cw / pg.width, ch / pg.height)
                val w = pg.width * k
                val h = pg.height * k
                val o = Offset((i % cols) * (cw + gap) + (cw - w) / 2, (i / cols) * (ch + gap) + (ch - h) / 2)
                drawRect(Color.Black.copy(alpha = 0.10f), o + Offset(1.5f, 3f), Size(w, h))
                drawRect(Color.White, o, Size(w, h))
                if (textOnly) textLines(o, w, h, pg.margin * k) else {
                    val s = pg.slice
                    val im = images[img]
                    val f = im.width / t.state.width.toFloat()
                    clipRect(o.x + s.dst.x * k, o.y + s.dst.y * k, o.x + (s.dst.x + s.dst.w) * k, o.y + (s.dst.y + s.dst.h) * k) {
                        drawImage(
                            im, IntOffset((s.src.x * f).roundToInt(), (s.src.y * f).roundToInt()),
                            IntSize((s.src.w * f).roundToInt().coerceIn(1, im.width), (s.src.h * f).roundToInt().coerceIn(1, im.height)),
                            IntOffset((o.x + s.dst.x * k).roundToInt(), (o.y + s.dst.y * k).roundToInt()), IntSize((s.dst.w * k).roundToInt().coerceAtLeast(1), (s.dst.h * k).roundToInt().coerceAtLeast(1)),
                            colorFilter = if (gray) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null, filterQuality = FilterQuality.Medium,
                        )
                    }
                }
                if (pg.margin > 0) drawRect(Color(0xFFA9CBDD), o + Offset(pg.margin * k, pg.margin * k), Size(w - 2 * pg.margin * k, h - 2 * pg.margin * k), style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))))
            }
        }
        Text(if (total == 1) "1 página" else "$total páginas", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = p.soft)
    }
}

private fun DrawScope.textLines(o: Offset, w: Float, h: Float, m: Float) {
    var y = o.y + m + 6
    var i = 0
    while (y < o.y + h - m - 6 && i < 34) {
        val k = if (i % 6 == 5) 0.45f else if (i % 3 == 1) 0.94f else 1f
        drawRect(Color(0xFFC3CCD2), Offset(o.x + m + 4, y), Size((w - 2 * m - 8) * k, h * 0.007f))
        y += h * if (i % 6 == 5) 0.038f else 0.022f
        i++
    }
}

@Composable
private fun SetupFields(s: PageSetup, papers: List<Paper>, onChange: (PageSetup) -> Unit) {
    LabeledRow("Papel") { Picker(papers, s.paper, Modifier.weight(1f), { it.label }, help = { it.help }) { onChange(s.copy(paper = it)) } }
    if (s.paper != Paper.IMAGE) {
        LabeledRow("Orientação") { Segmented(Orientation.entries.map { it to it.label }, s.orientation, help = { it.help }) { onChange(s.copy(orientation = it)) } }
        LabeledRow("Tamanho", help = Guide["Tamanho na página"]) { Picker(Scaling.entries, s.scaling, Modifier.weight(1f), { it.label }, help = { it.help }) { onChange(s.copy(scaling = it)) } }
        if (s.scaling == Scaling.PERCENT) LabeledRow("Escala") { NumberField(s.percent.toFloat(), 1f..2000f, Modifier.width(100.dp), "%") { onChange(s.copy(percent = it.roundToInt())) } }
        if (s.scaling == Scaling.POSTER) LabeledRow("Folhas") {
            NumberField(s.posterCols.toFloat(), 1f..10f, Modifier.width(74.dp)) { onChange(s.copy(posterCols = it.roundToInt())) }
            Text("×", Modifier.padding(horizontal = 8.dp), color = pal.soft)
            NumberField(s.posterRows.toFloat(), 1f..10f, Modifier.width(74.dp)) { onChange(s.copy(posterRows = it.roundToInt())) }
        }
        if (s.scaling != Scaling.FILL) Toggle("Centralizar na página", s.center) { onChange(s.copy(center = it)) }
    }
    LabeledRow("Margem") { NumberField(s.marginMm, 0f..100f, Modifier.width(100.dp), "mm") { onChange(s.copy(marginMm = it)) } }
}

@Composable
private fun WhichImages(ed: Editor, all: Boolean, onChange: (Boolean) -> Unit) {
    if (ed.tabs.size > 1) LabeledRow("Imagens") { Segmented(listOf(false to "Só esta", true to "Todas as abas (${ed.tabs.size})"), all, onSelect = onChange) }
}

/** PDF, Word e os outros documentos. */
@Composable
fun ExportSheet(ed: Editor, t: Tab) {
    val st = ed.settings
    var f by remember { mutableStateOf(DocFormat.entries.firstOrNull { it.name == st["doc.formato"] } ?: DocFormat.PDF) }
    var text by remember { mutableStateOf(TextMode.entries.firstOrNull { it.name == st["doc.texto"] } ?: TextMode.IMAGE) }
    var setup by remember { mutableStateOf(PageSetup()) }
    var all by remember { mutableStateOf(false) }
    var compact by remember { mutableStateOf(false) }
    var quality by remember { mutableIntStateOf(88) }
    val langs = ocrLanguages()
    var lang by remember { mutableStateOf(langs[0]) }
    val modes = when {
        f == DocFormat.PDF -> listOf(TextMode.IMAGE, TextMode.IMAGE_TEXT)
        f.editableText && f != DocFormat.TXT -> TextMode.entries
        else -> listOf(TextMode.IMAGE)
    }
    val mode = text.takeIf { it in modes } ?: modes[0]
    val tabs = if (all) ed.tabs.toList() else listOf(t)
    val textOnly = f == DocFormat.TXT || mode == TextMode.TEXT
    Sheet("Exportar documento", 920.dp, { ed.dialog = null }, scroll = false, buttons = {
        Cancel(ed)
        Primary(ed, "Exportar ${f.label}…", help = Guide["Exportar"]) {
            val file = ed.pickSave("Exportar ${f.label}", ed.baseName(t), f.ext) ?: return@Primary
            st["doc.formato"] = f.name
            st["doc.texto"] = mode.name
            val o = DocOptions(f, setup, mode, lang.first, if (compact) quality else 0, ed.baseName(t))
            ed.dialog = null
            ed.busy("Exportando ${f.label}…", "Não foi possível exportar", { DocExport.export(tabs.map { it.doc }, file, o, ed::busyLabel) }) {
                ed.toast("Exportado: ${file.name}")
                if (st.flag("doc.abrir", true)) runCatching { java.awt.Desktop.getDesktop().open(file) }
            }
        }
    }) {
        Row(Modifier.height(500.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Column(Modifier.weight(1.25f).verticalScroll(rememberScrollState()).padding(end = 4.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                for (row in DocFormat.entries.chunked(4)) Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { d ->
                        Choice(d == f, Modifier.weight(1f), d.label, d.help, { f = d }) {
                            Text(d.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            Text(d.about, style = MaterialTheme.typography.labelSmall, color = pal.soft, minLines = 2, maxLines = 2)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
                WhichImages(ed, all) { all = it }
                if (modes.size > 1) {
                    SectionTitle("Conteúdo")
                    modes.forEach { m ->
                        Choice(m == mode, Modifier.fillMaxWidth(), m.label, m.help, { text = m }) {
                            Text(if (f == DocFormat.PDF && m == TextMode.IMAGE_TEXT) "PDF pesquisável" else m.label, style = MaterialTheme.typography.labelLarge)
                            Text(if (f == DocFormat.PDF && m == TextMode.IMAGE_TEXT) "Reconhece o texto (OCR) e o deixa selecionável sobre a imagem" else m.about, style = MaterialTheme.typography.labelSmall, color = pal.soft)
                        }
                    }
                }
                if (f == DocFormat.TXT || mode != TextMode.IMAGE) LabeledRow("Idioma") { Picker(langs, lang, Modifier.weight(1f), { it.second }) { lang = it } }
                if (f.paged) {
                    SectionTitle("Página")
                    SetupFields(setup, Paper.entries) { setup = it }
                }
                if (f != DocFormat.TXT && mode != TextMode.TEXT) {
                    Toggle("Reduzir o arquivo", compact, Modifier.fillMaxWidth(), "Grava a imagem em JPEG em vez de sem perda") { compact = it }
                    if (compact) LabeledSlide("Qualidade", quality.toFloat(), 30f..100f, "$quality") { quality = it.roundToInt() }
                }
                var open by remember { mutableStateOf(st.flag("doc.abrir", true)) }
                Toggle("Abrir o arquivo depois de exportar", open) { open = it; st["doc.abrir"] = "$it" }
            }
            val shown = if (f.paged) setup else PageSetup(paper = Paper.IMAGE, marginMm = 0f)
            PagesPreview(tabs, shown, false, textOnly, Modifier.weight(1f))
        }
    }
}

@Composable
fun PrintSheet(ed: Editor, t: Tab) {
    val printers by produceState<List<javax.print.PrintService>?>(null) { value = withContext(Dispatchers.IO) { runCatching { Printing.printers() }.getOrDefault(emptyList()) } }
    var chosen by remember { mutableStateOf<javax.print.PrintService?>(null) }
    var setup by remember { mutableStateOf(PageSetup()) }
    var copies by remember { mutableIntStateOf(1) }
    var gray by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    val service = chosen ?: printers?.firstOrNull()
    val tabs = if (all) ed.tabs.toList() else listOf(t)
    fun toPdf() {
        val file = ed.pickSave("Salvar em PDF", ed.baseName(t), "pdf") ?: return
        ed.dialog = null
        ed.busy("Gravando o PDF…", "Não foi possível gravar o PDF", { DocExport.export(tabs.map { it.doc }, file, DocOptions(DocFormat.PDF, setup, title = ed.baseName(t))) }) { ed.toast("PDF salvo: ${file.name}") }
    }
    Sheet("Imprimir", 860.dp, { ed.dialog = null }, scroll = false, buttons = {
        AppButton("Salvar em PDF", kind = Btn.GHOST) { toPdf() }
        Spacer(Modifier.weight(1f))
        Cancel(ed)
        Primary(ed, "Imprimir", service != null) {
            val s = service!!
            // A impressora virtual do Windows deita as páginas em paisagem e recomprime: gravar direto sai melhor.
            if (!gray && s.name == "Microsoft Print to PDF") return@Primary toPdf()
            ed.dialog = null
            ed.busy("Enviando para ${s.name}…", "Impressão", { Printing.print(tabs.map { it.doc }, setup, s, copies, gray, "Dionisio - ${t.title}") }) { ed.toast("Enviado para ${s.name}") }
        }
    }) {
        Row(Modifier.height(430.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Column(Modifier.weight(1.1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                val list = printers
                when {
                    list == null -> Text("Procurando impressoras…", color = pal.soft)
                    list.isEmpty() -> Text("Nenhuma impressora instalada no Windows.", color = pal.danger)
                    else -> LabeledRow("Impressora") { Picker(list, service!!, Modifier.weight(1f), { it.name }) { chosen = it } }
                }
                WhichImages(ed, all) { all = it }
                LabeledRow("Cópias") { NumberField(copies.toFloat(), 1f..99f, Modifier.width(80.dp)) { copies = it.roundToInt() } }
                LabeledRow("Cor", help = Guide["Cor da impressão"]) { Segmented(listOf(false to "Colorida", true to "Tons de cinza"), gray) { gray = it } }
                SetupFields(setup, Paper.entries.filter { it != Paper.IMAGE }) { setup = it }
            }
            PagesPreview(tabs, setup, gray, false, Modifier.weight(1f))
        }
    }
}
