package app.dionisio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dionisio.codec.CodecException
import app.dionisio.codec.Codecs
import app.dionisio.codec.ImageFormat
import app.dionisio.codec.Project
import app.dionisio.codec.SaveOptions
import app.dionisio.codec.WinBridge
import app.dionisio.docs.DocExport
import app.dionisio.docs.DocFormat
import app.dionisio.docs.PdfImport
import app.dionisio.docs.TextMode
import app.dionisio.docs.ocrText
import app.dionisio.engine.Depth
import app.dionisio.engine.DocState
import app.dionisio.engine.Resample
import app.dionisio.engine.SMOOTH
import app.dionisio.support.FileAssociations
import app.dionisio.support.Format
import app.dionisio.support.Paths
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** Botão principal; Enter também o aciona. */
@Composable
fun RowScope.Primary(ed: Editor, text: String, enabled: Boolean = true, help: Help? = Guide[text], onClick: () -> Unit) {
    SideEffect { ed.primary = if (enabled) onClick else null }
    DisposableEffect(Unit) { onDispose { ed.primary = null } }
    AppButton(text, kind = Btn.PRIMARY, enabled = enabled, help = help, onClick = onClick)
}

@Composable
fun RowScope.Cancel(ed: Editor, text: String = "Cancelar", help: Help? = Guide[text]) = AppButton(text, kind = Btn.GHOST, help = help) { ed.dialog = null }

/** Versão reduzida da imagem para prévias, com fundo opcional. */
fun reduced(s: DocState, side: Int, matte: Int? = null): ImageBitmap {
    val k = min(1f, side.toFloat() / max(s.width, s.height))
    return Depth.EIGHT.surface(max(1, (s.width * k).roundToInt()), max(1, (s.height * k).roundToInt())).use { f ->
        matte?.let { f.canvas.clear(it) }
        f.canvas.saveLayer(null, null)
        f.canvas.scale(k, k)
        s.draw(f.canvas, SMOOTH)
        f.canvas.restore()
        f.makeImageSnapshot().use { it.toComposeImageBitmap() }
    }
}

@Composable
fun Dialogs(ed: Editor) {
    val d = ed.dialog ?: return
    val scrim = if (pal.dark) Color.Black.copy(alpha = 0.55f) else Color(0xFF1F2A33).copy(alpha = 0.32f)
    Box(Modifier.fillMaxSize().background(scrim).blockInput(), contentAlignment = Alignment.Center) {
        key(d) {
            val t = ed.tab
            when (d) {
                Dialog.New -> NewSheet(ed)
                is Dialog.Save -> SaveSheet(ed, d)
                is Dialog.Error -> Message(ed, d.title, d.message)
                is Dialog.Unsaved -> UnsavedSheet(ed, d)
                is Dialog.Recover -> RecoverSheet(ed, d)
                is Dialog.Pdf -> PdfSheet(ed, d)
                Dialog.Batch -> BatchSheet(ed)
                Dialog.Preferences -> PreferencesSheet(ed)
                Dialog.Shortcuts -> ShortcutsSheet(ed)
                Dialog.Capture -> CaptureSheet(ed)
                else -> if (t != null) when (d) {
                    Dialog.Resize -> ResizeSheet(ed, t)
                    Dialog.CanvasSize -> CanvasSizeSheet(ed, t)
                    Dialog.Transform -> TransformSheet(ed, t)
                    Dialog.ExportDoc -> ExportSheet(ed, t)
                    Dialog.Print -> PrintSheet(ed, t)
                    Dialog.Ocr -> OcrSheet(ed, t)
                    Dialog.Properties -> PropertiesSheet(ed, t)
                }
            }
        }
    }
}

@Composable
private fun Message(ed: Editor, title: String, text: String) = Sheet(title, 480.dp, { ed.dialog = null }, buttons = { Primary(ed, "Entendi", help = Guide["Fechar a janela"]) { ed.dialog = null } }) { Text(text) }

// ---- Novo

private enum class Measure(val label: String) { PX("px"), CM("cm"), IN("pol") }

private fun toPx(v: Float, u: Measure, dpi: Float) = when (u) { Measure.PX -> v; Measure.CM -> v / 2.54f * dpi; Measure.IN -> v * dpi }.roundToInt().coerceIn(1, 30_000)
private fun fromPx(v: Int, u: Measure, dpi: Float) = when (u) { Measure.PX -> v.toFloat(); Measure.CM -> v / dpi * 2.54f; Measure.IN -> v / dpi }

private fun megapixels(w: Int, h: Int) = "%.1f MP".format(w.toDouble() * h / 1e6)

@Composable
private fun NewSheet(ed: Editor) {
    var w by remember { mutableIntStateOf(ed.settings.int("novo.w", 1280)) }
    var h by remember { mutableIntStateOf(ed.settings.int("novo.h", 720)) }
    var dpi by remember { mutableFloatStateOf(ed.settings.int("novo.dpi", 96).toFloat()) }
    var unit by remember { mutableStateOf(Measure.PX) }
    var depth by remember { mutableStateOf(Depth.EIGHT) }
    var back by remember { mutableIntStateOf(0) }
    Sheet("Nova imagem", 520.dp, { ed.dialog = null }, buttons = {
        Text("$w × $h px · ${megapixels(w, h)}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = pal.soft)
        Cancel(ed)
        Primary(ed, "Criar") {
            ed.settings["novo.w"] = "$w"
            ed.settings["novo.h"] = "$h"
            ed.settings["novo.dpi"] = "${dpi.roundToInt()}"
            ed.dialog = null
            ed.newDocument(w, h, depth, when (back) { 0 -> 0xFFFFFFFF.toInt(); 1 -> ed.color2; else -> null }, dpi)
        }
    }) {
        for (row in presets.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { p ->
                Choice(p.w == w && p.h == h, Modifier.weight(1f), p.label, onClick = { w = p.w; h = p.h; dpi = p.dpi }) {
                    Text(p.label, style = MaterialTheme.typography.labelLarge)
                    Text(p.about, style = MaterialTheme.typography.labelSmall, color = pal.soft)
                }
            }
        }
        LabeledRow("Tamanho", help = Guide["Tamanho da imagem"]) {
            val dec = if (unit == Measure.PX) 0 else 2
            NumberField(fromPx(w, unit, dpi), 0.01f..30_000f, Modifier.width(96.dp), decimals = dec) { w = toPx(it, unit, dpi) }
            Text("×", Modifier.padding(horizontal = 8.dp), color = pal.soft)
            NumberField(fromPx(h, unit, dpi), 0.01f..30_000f, Modifier.width(96.dp), decimals = dec) { h = toPx(it, unit, dpi) }
            Spacer(Modifier.width(10.dp))
            Segmented(Measure.entries.map { it to it.label }, unit) { unit = it }
        }
        LabeledRow("Resolução") { NumberField(dpi, 10f..2400f, Modifier.width(110.dp), "dpi") { dpi = it } }
        LabeledRow("Fundo") { Segmented(listOf(0 to "Branco", 1 to "Cor 2", 2 to "Transparente"), back, help = { Guide[listOf("Fundo branco", "Fundo na Cor 2 do painel", "Fundo transparente")[it]] }) { back = it } }
        LabeledRow("Cor", help = Guide["Profundidade de cor"]) { Segmented(Depth.entries.map { it to it.label }, depth, help = { it.help }) { depth = it } }
        if (w.toLong() * h > 120_000_000) Text("Uma imagem deste tamanho pede bastante memória.", style = MaterialTheme.typography.bodySmall, color = pal.danger)
    }
}

// ---- Salvar como

@Composable
private fun FormatGrid(selected: ImageFormat?, onSelect: (ImageFormat) -> Unit) {
    @Composable
    fun rows(list: List<ImageFormat>, n: Int) = list.chunked(n).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { f ->
                Choice(f == selected, Modifier.weight(1f), f.label, f.help, { onSelect(f) }) {
                    Text(f.label, style = MaterialTheme.typography.labelLarge)
                    if (n <= 4) Text(f.about, style = MaterialTheme.typography.labelSmall, color = pal.soft, maxLines = 3, minLines = 3)
                }
            }
            repeat(n - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    SectionTitle("Nova geração")
    rows(ImageFormat.entries.filter { it.modern }, 4)
    SectionTitle("Clássicos e especializados")
    rows(ImageFormat.entries.filter { !it.modern }, 6)
}

@Composable
private fun QualityRows(f: ImageFormat, quality: Int, lossless: Boolean, onQuality: (Int) -> Unit, onLossless: (Boolean) -> Unit) {
    if (f.lossless) Toggle("Sem perda", lossless, Modifier.fillMaxWidth(), "Guarda cada pixel exatamente como está") { onLossless(it) }
    if (f.quality && !(f.lossless && lossless)) LabeledSlide("Qualidade", quality.toFloat(), 1f..100f, "$quality") { onQuality(it.roundToInt()) }
}

@Composable
private fun SaveSheet(ed: Editor, d: Dialog.Save) {
    val t = d.tab
    val st = t.state
    val start = ImageFormat.byId(t.doc.fileRef?.formatId ?: ed.settings["formato"].ifEmpty { null })
    val extras = st.layers.count { !it.plain }
    // Com camadas, o projeto é a escolha que não perde nada. Numa foto aberta que só ganhou textos e ajustes, vale o formato dela.
    var project by remember { mutableStateOf(st.layers.size > 1 && (start == null || t.doc.fileRef == null || st.layers.size - extras > 1)) }
    var f by remember { mutableStateOf(start ?: ImageFormat.PNG) }
    var quality by remember(f) { mutableIntStateOf(ed.settings.int("qualidade.${f.id}", 92)) }
    var lossless by remember(f) { mutableStateOf(f.lossless && ed.settings.flag("semperda.${f.id}", false)) }
    var deep by remember { mutableStateOf(true) }
    val sixteen = t.doc.depth == Depth.SIXTEEN && f.maxBits > 8
    val options = SaveOptions(quality, lossless, sixteen && deep)
    var limited by remember { mutableStateOf(t.doc.fileRef?.maxBytes != null) }
    var limit by remember { mutableIntStateOf(t.doc.fileRef?.maxBytes?.let { (it / 1000).toInt() } ?: ed.settings.int("limite.kb", 200)) }
    var mega by remember { mutableStateOf(limit >= 1000) }
    // 1 KB = 1000 bytes: cabe tanto em sites que contam assim quanto nos que contam 1024.
    val max = if (limited && f.quality && !project) limit * 1000L else null
    val size by produceState<Result<Pair<Long, Codecs.Fit?>>?>(null, f, options, project, max) {
        value = null
        if (project) return@produceState
        delay(if (max == null) 400 else 700)
        value = withContext(Dispatchers.IO) {
            runCatching {
                runInterruptible {
                    if (max == null) Codecs.measure(st, t.doc.depth, t.doc.dpi, f, options) to null
                    else (Codecs.fit(st, t.doc.depth, t.doc.dpi, f, options, max) ?: throw CodecException("A imagem não cabe nesse limite. Aumente um pouco.")).let { it.bytes.size.toLong() to it }
                }
            }
        }
    }
    val fit = size?.getOrNull()?.second
    Sheet("Salvar como", 760.dp, { ed.dialog = null }, buttons = {
        val text = when {
            project -> "Projeto editável do Dionisio"
            size == null -> if (max == null) "Calculando o tamanho…" else "Procurando a melhor qualidade que cabe…"
            size!!.isSuccess -> "Tamanho do arquivo: ${Format.bytes(size!!.getOrThrow().first)}" + (fit?.let { " · qualidade ${it.quality}" } ?: "")
            else -> size!!.exceptionOrNull()?.message ?: "Não foi possível calcular o tamanho"
        }
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = if (size?.isFailure == true) pal.danger else pal.soft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Cancel(ed)
        Primary(ed, "Salvar…", max == null || fit != null, Guide["Gravar o arquivo"]) {
            val ext = if (project) Project.EXT else f.ext
            val file = ed.pickSave("Salvar como", ed.baseName(t), ext) ?: return@Primary
            ed.dialog = null
            if (project) ed.saveProject(t, file, d.then) else {
                if (max != null) ed.settings["limite.kb"] = "$limit"
                ed.saveImage(t, file, f, options, d.then, max, fit)
            }
        }
    }) {
        Choice(project, Modifier.fillMaxWidth(), "Projeto do Dionisio", onClick = { project = true }) {
            Text("Projeto do Dionisio (.${Project.EXT})", style = MaterialTheme.typography.labelLarge)
            Text("Guarda camadas, transparência e 16 bits para continuar editando depois", style = MaterialTheme.typography.labelSmall, color = pal.soft)
        }
        FormatGrid(f.takeIf { !project }) { f = it; project = false }
        if (!project) {
            if (f.quality) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Toggle("Limitar o tamanho do arquivo", limited, Modifier.weight(1f), "Acha sozinho a melhor qualidade que cabe no limite") { limited = it }
                if (limited) {
                    NumberField(if (mega) limit / 1000f else limit.toFloat(), (if (mega) 0.1f else 5f)..(if (mega) 100f else 99_000f), Modifier.width(96.dp), decimals = if (mega) 1 else 0) { limit = (if (mega) it * 1000 else it).roundToInt() }
                    Segmented(listOf(false to "KB", true to "MB"), mega, help = { Guide["Limitar o tamanho do arquivo"] }) {
                        // Trocar a unidade mantém o número digitado: 2 KB vira 2 MB.
                        if (it != mega) limit = (if (it) limit * 1000L else limit / 1000L).coerceIn(5, 100_000).toInt()
                        mega = it
                    }
                }
            }
            if (max == null) QualityRows(f, quality, lossless, { quality = it }, { lossless = it })
            if (sixteen) Toggle("Manter 16 bits por canal", deep, Modifier.fillMaxWidth(), "Mais tons nos degradês e margem para novos ajustes") { deep = it }
            val notes = listOfNotNull(
                (if (st.layers.size - extras > 1) "As ${st.layers.size} camadas serão juntadas neste arquivo." else "Textos e ajustes passam a fazer parte da imagem. Para mudá-los outro dia, salve também como projeto.").takeIf { st.layers.size > 1 },
                fit?.takeIf { it.width != st.width || it.height != st.height }?.let { "Para caber, o arquivo terá ${it.width} × ${it.height} px. A imagem aberta continua com o tamanho atual." },
                "${f.label} não guarda transparência: as áreas vazias ficam brancas.".takeIf { !f.alpha && !st.layers.any { it.background && it.visible } },
                "O documento tem 16 bits e ${f.label} grava 8.".takeIf { t.doc.depth == Depth.SIXTEEN && f.maxBits == 8 },
            )
            if (notes.isNotEmpty()) Text(notes.joinToString(" "), style = MaterialTheme.typography.bodySmall, color = pal.soft)
        }
    }
}

// ---- Captura de tela

@Composable
private fun CaptureSheet(ed: Editor) {
    var kind by remember { mutableStateOf(CaptureKind.PART) }
    var wait by remember { mutableIntStateOf(0) }
    Sheet("Capturar a tela", 520.dp, { ed.dialog = null }, buttons = {
        Text("O Dionisio se esconde sozinho durante a captura", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = pal.soft)
        Cancel(ed)
        Primary(ed, "Capturar") { ed.capture.start(kind, wait) }
    }) {
        CaptureKind.entries.forEach { k ->
            Choice(k == kind, Modifier.fillMaxWidth(), k.label, k.help, { kind = k }) {
                Text(k.label, style = MaterialTheme.typography.labelLarge)
                Text(k.about, style = MaterialTheme.typography.labelSmall, color = pal.soft)
            }
        }
        LabeledRow("Esperar antes") { Segmented(listOf(0 to "Não", 3 to "3 s", 5 to "5 s", 10 to "10 s"), wait, help = { Guide["Esperar antes"] }) { wait = it } }
    }
}

// ---- Tamanho

@Composable
private fun ResizeSheet(ed: Editor, t: Tab) {
    val w0 = t.state.width
    val h0 = t.state.height
    var w by remember { mutableIntStateOf(w0) }
    var h by remember { mutableIntStateOf(h0) }
    var lock by remember { mutableStateOf(true) }
    var percent by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf(Resample.BEST) }
    fun setW(v: Int) {
        w = v.coerceIn(1, 30_000)
        if (lock) h = (w.toLong() * h0 / w0.toDouble()).roundToInt().coerceIn(1, 30_000)
    }
    fun setH(v: Int) {
        h = v.coerceIn(1, 30_000)
        if (lock) w = (h.toLong() * w0 / h0.toDouble()).roundToInt().coerceIn(1, 30_000)
    }
    Sheet("Redimensionar", 480.dp, { ed.dialog = null }, buttons = {
        Text("De $w0 × $h0 para $w × $h px", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = pal.soft)
        Cancel(ed)
        Primary(ed, "Redimensionar", w != w0 || h != h0) { ed.dialog = null; ed.actions.resize(w, h, q) }
    }) {
        LabeledRow("Medida") { Segmented(listOf(false to "Pixels", true to "Porcentagem"), percent) { percent = it } }
        LabeledRow("Tamanho", help = Guide["Redimensionar"]) {
            if (percent) {
                NumberField(w * 100f / w0, 0.1f..10_000f, Modifier.width(96.dp), "%", decimals = 1) { setW((w0 * it / 100).roundToInt()) }
                Text("×", Modifier.padding(horizontal = 8.dp), color = pal.soft)
                NumberField(h * 100f / h0, 0.1f..10_000f, Modifier.width(96.dp), "%", decimals = 1) { setH((h0 * it / 100).roundToInt()) }
            } else {
                NumberField(w.toFloat(), 1f..30_000f, Modifier.width(96.dp), "px") { setW(it.roundToInt()) }
                Text("×", Modifier.padding(horizontal = 8.dp), color = pal.soft)
                NumberField(h.toFloat(), 1f..30_000f, Modifier.width(96.dp), "px") { setH(it.roundToInt()) }
            }
            Spacer(Modifier.width(8.dp))
            IconBtn(if (lock) Icons.Outlined.Link else Icons.Outlined.LinkOff, "Manter a proporção", selected = lock) { lock = !lock; if (lock) setW(w) }
        }
        LabeledRow("Atalhos") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(25, 50, 75, 150, 200).forEach { p -> AppButton("$p%") { lock = true; setW((w0 * p / 100f).roundToInt()) } }
            }
        }
        LabeledRow("Método") { Picker(Resample.entries, q, Modifier.weight(1f), { it.label }, help = { it.help }) { q = it } }
    }
}

@Composable
private fun CanvasSizeSheet(ed: Editor, t: Tab) {
    val w0 = t.state.width
    val h0 = t.state.height
    var w by remember { mutableIntStateOf(w0) }
    var h by remember { mutableIntStateOf(h0) }
    var ax by remember { mutableIntStateOf(1) }
    var ay by remember { mutableIntStateOf(1) }
    Sheet("Tamanho da tela", 460.dp, { ed.dialog = null }, buttons = {
        Cancel(ed)
        Primary(ed, "Aplicar", w != w0 || h != h0) { ed.dialog = null; ed.actions.canvasSize(w, h, (w - w0) * ax / 2, (h - h0) * ay / 2) }
    }) {
        Text("Aumenta ou reduz a área de desenho sem esticar a imagem. No fundo, a área nova recebe a Cor 2.", color = pal.soft)
        LabeledRow("Tamanho", help = Guide["Novo tamanho da tela"]) {
            NumberField(w.toFloat(), 1f..30_000f, Modifier.width(96.dp), "px") { w = it.roundToInt() }
            Text("×", Modifier.padding(horizontal = 8.dp), color = pal.soft)
            NumberField(h.toFloat(), 1f..30_000f, Modifier.width(96.dp), "px") { h = it.roundToInt() }
        }
        LabeledRow("Posição") {
            Column(Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, pal.line, RoundedCornerShape(10.dp)).padding(4.dp)) {
                for (y in 0..2) Row {
                    for (x in 0..2) {
                        val on = x == ax && y == ay
                        Box(Modifier.padding(2.dp).size(32.dp, 26.dp).clip(RoundedCornerShape(6.dp)).background(if (on) pal.accent else pal.ice).clickable { ax = x; ay = y })
                    }
                }
            }
            Text("Onde a imagem atual fica dentro do novo tamanho", Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodySmall, color = pal.soft)
        }
    }
}

@Composable
private fun TransformSheet(ed: Editor, t: Tab) {
    var a by remember { mutableFloatStateOf(0f) }
    var kx by remember { mutableFloatStateOf(0f) }
    var ky by remember { mutableFloatStateOf(0f) }
    val img = remember { reduced(t.state, 420) }
    Sheet("Girar e inclinar", 480.dp, { ed.dialog = null }, buttons = {
        Cancel(ed)
        Primary(ed, "Aplicar", a != 0f || kx != 0f || ky != 0f) { ed.dialog = null; ed.actions.transform(a, kx, ky) }
    }) {
        Canvas(Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(10.dp)).background(pal.desk)) {
            val k = min(size.width / img.width, size.height / img.height) * 0.62f
            drawIntoCanvas {
                val c = it.skiaCanvas
                c.save()
                c.translate(size.width / 2, size.height / 2)
                c.rotate(a)
                c.skew(kotlin.math.tan(Math.toRadians(kx.toDouble())).toFloat(), kotlin.math.tan(Math.toRadians(ky.toDouble())).toFloat())
                c.scale(k, k)
                c.translate(-img.width / 2f, -img.height / 2f)
                it.drawImage(img, androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.graphics.Paint())
                c.restore()
            }
        }
        LabeledSlide("Ângulo", a, -180f..180f, "%.1f°".format(a), 0f) { a = if (kotlin.math.abs(it) < 1.2f) 0f else (it * 2).roundToInt() / 2f }
        LabeledRow("Ângulo exato") { NumberField(a, -360f..360f, Modifier.width(110.dp), "°", decimals = 2) { a = it } }
        LabeledSlide("Inclinação horizontal", kx, -60f..60f, "${kx.roundToInt()}°", 0f) { kx = it.roundToInt().toFloat() }
        LabeledSlide("Inclinação vertical", ky, -60f..60f, "${ky.roundToInt()}°", 0f) { ky = it.roundToInt().toFloat() }
    }
}

// ---- PDF de entrada

@Composable
private fun PdfSheet(ed: Editor, d: Dialog.Pdf) {
    var range by remember { mutableStateOf(if (d.pages == 1) "1" else "1-${min(d.pages, 10)}") }
    var dpi by remember { mutableFloatStateOf(200f) }
    val pages = range.split(',', ';').flatMap { p ->
        val n = p.trim().split('-').map { it.trim().toIntOrNull() }
        when {
            n.size == 1 && n[0] != null -> listOf(n[0]!!)
            n.size == 2 && n[0] != null && n[1] != null && n[1]!! - n[0]!! < 5000 -> (n[0]!!..n[1]!!).toList()
            else -> emptyList()
        }
    }.filter { it in 1..d.pages }.distinct()
    Sheet("Abrir PDF", 470.dp, { ed.dialog = null }, buttons = {
        Text(if (pages.size == 1) "1 página" else "${pages.size} páginas", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = pal.soft)
        Cancel(ed)
        Primary(ed, "Abrir", pages.size in 1..40, Guide["Abrir as páginas"]) {
            ed.dialog = null
            ed.busy("Abrindo ${d.file.name}…", "Não foi possível abrir o PDF", {
                pages.mapIndexed { i, p ->
                    ed.busyLabel("Abrindo a página ${i + 1} de ${pages.size}…")
                    PdfImport.render(d.file, p - 1, dpi)
                }
            }) { list -> list.forEach(ed::add) }
        }
    }) {
        Text("${d.file.name} tem ${if (d.pages == 1) "1 página" else "${d.pages} páginas"}. Cada página escolhida abre em uma aba.", color = pal.soft)
        LabeledRow("Páginas") { Field(range, Modifier.weight(1f), placeholder = "1-3, 5") { range = it } }
        LabeledRow("Resolução") {
            NumberField(dpi, 36f..1200f, Modifier.width(110.dp), "dpi") { dpi = it }
            Text("300 para imprimir, 150 para a tela", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodySmall, color = pal.soft)
        }
        if (pages.size > 40) Text("Abra até 40 páginas por vez.", color = pal.danger)
    }
}

// ---- Arquivos não salvos e recuperação

@Composable
private fun UnsavedSheet(ed: Editor, d: Dialog.Unsaved) {
    fun saveAll(list: List<Tab>) {
        val t = list.firstOrNull() ?: return d.then()
        ed.select(ed.tabs.indexOf(t))
        ed.save(t) { saveAll(list.drop(1)) }
    }
    Sheet("Salvar as alterações?", 470.dp, { ed.dialog = null }, buttons = {
        AppButton("Não salvar", kind = Btn.DANGER) { ed.dialog = null; d.then() }
        Spacer(Modifier.weight(1f))
        Cancel(ed)
        Primary(ed, if (d.tabs.size == 1) "Salvar" else "Salvar tudo") { ed.dialog = null; saveAll(d.tabs) }
    }) {
        if (d.tabs.size == 1) Text("\"${d.tabs[0].title}\" tem alterações que ainda não foram salvas.") else {
            Text("Estas imagens têm alterações que ainda não foram salvas:")
            d.tabs.take(8).forEach { Text("• ${it.title}", color = pal.soft) }
            if (d.tabs.size > 8) Text("e mais ${d.tabs.size - 8}", color = pal.soft)
        }
    }
}

@Composable
private fun RecoverSheet(ed: Editor, d: Dialog.Recover) {
    Sheet("Recuperar imagens", 470.dp, {}, buttons = {
        AppButton("Descartar", kind = Btn.DANGER, help = Guide["Descartar as cópias"]) { ed.dialog = null; ed.discardRecovery(d.items) }
        Spacer(Modifier.weight(1f))
        Primary(ed, "Recuperar") { ed.dialog = null; ed.recover(d.items) }
    }) {
        Text("O Dionisio foi encerrado sem salvar estas imagens. Há uma cópia automática de cada uma:")
        d.items.take(8).forEach { Text("• ${ed.recoveryName(it)}", color = pal.soft) }
    }
}

// ---- Conversão em lote

@Composable
private fun BatchSheet(ed: Editor) {
    val files = remember { mutableStateListOf<File>() }
    var f by remember { mutableStateOf(ImageFormat.JXL) }
    var quality by remember(f) { mutableIntStateOf(ed.settings.int("qualidade.${f.id}", 90)) }
    var lossless by remember(f) { mutableStateOf(false) }
    var repack by remember { mutableStateOf(true) }
    var out by remember { mutableStateOf<File?>(null) }
    val dir = out ?: files.firstOrNull()?.parentFile
    val repackable = (f == ImageFormat.JXL && files.any { ImageFormat.byFile(it) == ImageFormat.JPEG }) || (f == ImageFormat.JPEG && files.any { ImageFormat.byFile(it) == ImageFormat.JXL })
    Sheet("Converter vários arquivos", 760.dp, { ed.dialog = null }, buttons = {
        Text(dir?.let { "Salvar em ${it.path}" } ?: "Adicione as imagens a converter", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = pal.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        AppButton("Pasta…", icon = Icons.Outlined.FolderOpen, kind = Btn.GHOST, enabled = files.isNotEmpty()) { ed.pickFolder("Pasta de destino", dir)?.let { out = it } }
        Cancel(ed)
        Primary(ed, if (files.size < 2) "Converter" else "Converter ${files.size}", files.isNotEmpty(), Guide["Converter"]) {
            val list = files.toList()
            val target = dir!!
            val o = SaveOptions(quality, lossless)
            ed.dialog = null
            ed.busy("Convertendo…", "Conversão", {
                val errors = ArrayList<String>()
                var before = 0L
                var after = 0L
                list.forEachIndexed { i, file ->
                    if (Thread.interrupted()) throw InterruptedException()
                    ed.busyLabel("Convertendo ${i + 1} de ${list.size}: ${file.name}")
                    runCatching { Codecs.convert(file, target, f, o, repack) }
                        .onSuccess { before += file.length(); after += it.length() }
                        .onFailure { if (it is InterruptedException) throw it; errors += "${file.name}: ${it.message}" }
                }
                Triple(errors, before, after)
            }) { (errors, before, after) ->
                val ok = list.size - errors.size
                val text = "$ok de ${list.size} convertidos · ${Format.bytes(before)} para ${Format.bytes(after)}"
                if (errors.isEmpty()) ed.toast(text) else ed.dialog = Dialog.Error("Conversão concluída com erros", text + "\n\n" + errors.joinToString("\n"))
                if (ok > 0) ed.openExternal(target)
            }
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(if (files.isEmpty()) "Imagens" else "Imagens (${files.size})", Modifier.weight(1f))
            if (files.isNotEmpty()) AppButton("Limpar", kind = Btn.GHOST) { files.clear() }
            AppButton("Adicionar…", icon = Icons.Outlined.Add) { ed.pickImages("Escolher imagens").filter { it !in files && !it.extension.equals("pdf", true) && !it.extension.equals(Project.EXT, true) }.let(files::addAll) }
        }
        if (files.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(pal.card).border(1.dp, pal.line, RoundedCornerShape(10.dp)).padding(vertical = 4.dp)) {
            files.take(6).forEach { file ->
                Row(Modifier.padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(file.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Format.bytes(file.length()), style = MaterialTheme.typography.bodySmall, color = pal.soft)
                    IconBtn(Icons.Outlined.Close, "Tirar da lista", size = 26.dp, iconSize = 13.dp, tint = pal.faint) { files.remove(file) }
                }
            }
            if (files.size > 6) Text("e mais ${files.size - 6}", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = pal.soft)
        }
        FormatGrid(f) { f = it }
        if (repackable) Toggle(
            if (f == ImageFormat.JXL) "Compactar JPG sem recomprimir" else "Recuperar o JPG original", repack, Modifier.fillMaxWidth(),
            if (f == ImageFormat.JXL) "Fica cerca de 20% menor e volta a ser o mesmo JPG quando você quiser" else "Vale para JXL criado a partir de um JPG",
        ) { repack = it }
        QualityRows(f, quality, lossless, { quality = it }, { lossless = it })
        Text("Os originais não são alterados. Se já houver um arquivo com o mesmo nome, o novo recebe um número.", style = MaterialTheme.typography.bodySmall, color = pal.soft)
    }
}

// ---- Reconhecimento de texto

@Composable
fun ocrLanguages(): List<Pair<String, String>> {
    val list by produceState(listOf("" to "Idioma do Windows")) {
        value = value + withContext(Dispatchers.IO) { runCatching { WinBridge.ocrLanguages() }.getOrDefault(emptyList()) }
    }
    return list
}

@Composable
private fun OcrSheet(ed: Editor, t: Tab) {
    val langs = ocrLanguages()
    var lang by remember { mutableStateOf(langs[0]) }
    var text by remember { mutableStateOf("") }
    val state by produceState("Lendo o texto…", lang) {
        value = "Lendo o texto…"
        val r = withContext(Dispatchers.IO) {
            runCatching {
                val img = t.selection?.let { ed.actions.selectionImage(t, true) } ?: t.state.flatten(Depth.EIGHT, 0xFFFFFFFF.toInt())
                img.use { ocrText(DocExport.recognize(it, lang.first)) }
            }
        }
        text = r.getOrDefault("")
        value = r.exceptionOrNull()?.message ?: if (text.isBlank()) "Nenhum texto foi reconhecido." else ""
    }
    Sheet("Reconhecer texto", 620.dp, { ed.dialog = null }, scroll = false, buttons = {
        Cancel(ed, "Fechar", Guide["Fechar a janela"])
        AppButton("Salvar em TXT…", enabled = text.isNotBlank()) {
            ed.pickSave("Salvar texto", ed.baseName(t), "txt")?.let { f -> runCatching { f.writeText(text.replace("\n", "\r\n")) }.onSuccess { ed.toast("Salvo em ${f.name}") }.onFailure { ed.fail("Não foi possível salvar", it) } }
        }
        AppButton("Criar Word…", enabled = text.isNotBlank()) { ed.settings["doc.formato"] = DocFormat.DOCX.name; ed.settings["doc.texto"] = TextMode.TEXT.name; ed.dialog = Dialog.ExportDoc }
        AppButton("Copiar", icon = Icons.Outlined.ContentCopy, kind = Btn.PRIMARY, enabled = text.isNotBlank(), help = Guide["Copiar o texto"]) { ed.actions.copyText(text) }
    }) {
        LabeledRow("Idioma") { Picker(langs, lang, Modifier.weight(1f), { it.second }) { lang = it } }
        if (state.isNotEmpty()) Text(state, color = pal.soft)
        Column(Modifier.weight(1f, fill = false).heightIn(min = 180.dp, max = 420.dp)) {
            Field(text, Modifier.fillMaxSize(), singleLine = false) { text = it }
        }
        Text("O reconhecimento usa o recurso do próprio Windows. A imagem não sai do computador.", style = MaterialTheme.typography.bodySmall, color = pal.soft)
    }
}

// ---- Propriedades, preferências e atalhos

@Composable
private fun PropertiesSheet(ed: Editor, t: Tab) {
    t.version
    val st = t.state
    var dpi by remember { mutableFloatStateOf(t.doc.dpi) }
    Sheet("Propriedades da imagem", 480.dp, { ed.dialog = null }, buttons = {
        Primary(ed, "Fechar", help = Guide["Fechar a janela"]) { ed.dialog = null }
    }) {
        @Composable
        fun info(a: String, b: String, help: Help? = Guide[a]) = LabeledRow(a, help = help) { Text(b, Modifier.weight(1f)) }
        val ref = t.doc.fileRef
        info("Arquivo", ref?.file?.path ?: "Ainda não foi salvo")
        if (ref != null) info("No disco", "${Format.bytes(ref.file.length())} · ${ImageFormat.byId(ref.formatId)?.label ?: "Projeto do Dionisio"}")
        info("Dimensões", "${st.width} × ${st.height} px · ${megapixels(st.width, st.height)}")
        info("Impressa", "%.1f × %.1f cm".format(st.width / dpi * 2.54, st.height / dpi * 2.54))
        info("Cor", "${t.doc.depth.label}, sRGB", Guide["Cor da imagem"])
        info("Camadas", "${st.layers.size}", Guide["Quantas camadas"])
        info("Memória", Format.bytes(t.doc.retainedBytes()) + " com o histórico")
        LabeledRow("Resolução") {
            NumberField(dpi, 10f..2400f, Modifier.width(110.dp), "dpi") {
                dpi = it
                if (t.doc.dpi != it) {
                    t.doc.dpi = it
                    t.doc.markDirty()
                    t.changed()
                }
            }
            Text("Muda o tamanho impresso, não os pixels", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodySmall, color = pal.soft)
        }
    }
}

@Composable
private fun PreferencesSheet(ed: Editor) {
    var check by remember { mutableStateOf(ed.settings.flag("atualizar", true)) }
    Sheet("Preferências", 520.dp, { ed.dialog = null }, buttons = { Primary(ed, "Concluído", help = Guide["Fechar a janela"]) { ed.dialog = null } }) {
        SectionTitle("Aparência")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemeMode.entries.forEach { m ->
                Choice(ed.theme == m, Modifier.weight(1f), m.label, m.help, { ed.chooseTheme(m) }) {
                    val pair = when (m) { ThemeMode.LIGHT -> Ivory to Ivory; ThemeMode.DARK -> PolarNight to PolarNight; ThemeMode.SYSTEM -> Ivory to PolarNight }
                    Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(7.dp)).border(1.dp, pal.line, RoundedCornerShape(7.dp))) {
                        pair.toList().forEach { p ->
                            Column(Modifier.weight(1f)) {
                                Box(Modifier.fillMaxWidth().height(12.dp).background(p.chrome))
                                Box(Modifier.fillMaxSize().background(p.desk), contentAlignment = Alignment.Center) { Box(Modifier.size(22.dp, 14.dp).background(p.card).border(1.dp, p.accent)) }
                            }
                        }
                    }
                    Text(m.label, Modifier.padding(top = 7.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Toggle("Réguas", ed.rulers, Modifier.fillMaxWidth(), "Medidas em pixels ao redor da imagem") { ed.toggleRulers() }
        Toggle("Grade de pixels", ed.grid, Modifier.fillMaxWidth(), "Aparece a partir de 800% de zoom") { ed.toggleGrid() }
        Toggle("Painel lateral", ed.sidePanel, Modifier.fillMaxWidth(), "Cores, camadas e histórico") { ed.togglePanel() }
        Toggle("Explicações ao passar o mouse", ed.explain, Modifier.fillMaxWidth(), "Diz o que cada função faz, como usar e um exemplo") { ed.toggleExplain() }
        SectionTitle("Windows")
        Toggle("Procurar atualização ao abrir", check, Modifier.fillMaxWidth(), "Consulta a última versão publicada no GitHub") { check = it; ed.settings["atualizar"] = "$it" }
        Row(Modifier.hint("Programa padrão para imagens", side = Side.RIGHT), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Programa padrão para imagens")
                Text(if (Paths.installed) "O Windows abre as Configurações para você escolher os formatos" else "Disponível na versão instalada", style = MaterialTheme.typography.bodySmall, color = pal.soft)
            }
            AppButton("Escolher…", enabled = Paths.installed, help = Guide["Programa padrão para imagens"]) {
                FileAssociations.register(Paths.appExe!!).onSuccess { FileAssociations.openDefaultAppsSettings() }.onFailure { ed.fail("Não foi possível registrar", it) }
            }
        }
    }
}

@Composable
private fun ShortcutsSheet(ed: Editor) {
    Sheet("Atalhos do teclado", 860.dp, { ed.dialog = null }, buttons = { Primary(ed, "Fechar", help = Guide["Fechar a janela"]) { ed.dialog = null } }) {
        Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            listOf(listOf(0, 5), listOf(1, 2), listOf(3, 4)).forEach { col ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    col.forEach { i ->
                        val (title, items) = shortcutList[i]
                        SectionTitle(title, Modifier.padding(top = 6.dp))
                        items.forEach { (k, what) ->
                            Column(Modifier.padding(bottom = 2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(k, Modifier.clip(RoundedCornerShape(5.dp)).background(pal.ice).padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = pal.accent)
                                    Text(what, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
