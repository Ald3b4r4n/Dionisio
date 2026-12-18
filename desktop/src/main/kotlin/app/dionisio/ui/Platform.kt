package app.dionisio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextPainter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.unit.dp
import app.dionisio.codec.WinBridge
import app.dionisio.docs.DocExport
import app.dionisio.docs.DocFormat
import app.dionisio.docs.DocOptions
import app.dionisio.docs.PageSetup
import app.dionisio.docs.Paper
import app.dionisio.docs.Printing
import app.dionisio.engine.imageFromArgb
import app.dionisio.engine.readArgb
import app.dionisio.support.FileAssociations
import app.dionisio.support.Paths
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.Image

/** Windows: mouse e teclado. */
const val TOUCH = false

const val DEFAULT_FONT = "Segoe UI"
const val SERIF_FONT = "Georgia"
const val UNDO_TIP = "Desfaça (Ctrl+Z)"
const val RELEASE_TIP = "solte o botão"
const val CLONE_TIP = "Alt + clique para marcar a origem do clone"
const val OCR_DEFAULT_LANGUAGE = "Idioma do Windows"
const val OCR_NOTE = "O reconhecimento usa o recurso do próprio Windows. A imagem não sai do computador."
const val INSTALL_NOTE = "O Dionisio fecha e o instalador assume"
const val ABOUT_APP = "Editor de imagens para Windows: as ferramentas do Paint com camadas, 16 bits por canal, JPEG XL, AVIF e HEIC, além de PDF, Word e impressão. Grátis, de código aberto, sem conta e sem anúncios. As imagens não saem do seu computador."
const val ABOUT_STACK = "Kotlin + Compose · Skia, ImageMagick, libjxl, PDFBox"

val licenses = listOf(
    License("ImageMagick 7.1.2", "Licença ImageMagick", "leitura e gravação de AVIF, TIFF, PSD, EXR, JPEG 2000 e outros; as licenças das bibliotecas incluídas (libheif, libde265, aom…) acompanham o aplicativo", "https://imagemagick.org/license/"),
    License("libjxl 0.13", "BSD de 3 cláusulas", "JPEG XL", "https://github.com/libjxl/libjxl/blob/main/LICENSE"),
    License("Apache PDFBox 3.0", "Apache 2.0", "PDF", "https://pdfbox.apache.org/"),
    License("ONNX Runtime 1.32", "MIT", "motor da IA que remove o fundo, sem internet", "https://github.com/microsoft/onnxruntime"),
    License("IS-Net (DIS)", "Apache 2.0", "modelo que reconhece pessoas e objetos, na versão do projeto rembg", "https://github.com/xuebinqin/DIS"),
    License("Skia e Skiko", "BSD e Apache 2.0", "pintura e filtros", "https://skia.org/"),
    License("Compose Multiplatform e Kotlin", "Apache 2.0", "interface", "https://github.com/JetBrains/compose-multiplatform"),
    License("Java Native Access 5", "Apache 2.0 ou LGPL 2.1", "integração com o Windows", "https://github.com/java-native-access/jna"),
)

/** Família instalada no Windows com negrito e itálico reais quando existirem. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
fun systemFamily(name: String): FontFamily = FontFamily(
    SystemFont(name, FontWeight.Normal, FontStyle.Normal),
    SystemFont(name, FontWeight.Bold, FontStyle.Normal),
    SystemFont(name, FontWeight.Normal, FontStyle.Italic),
    SystemFont(name, FontWeight.Bold, FontStyle.Italic),
)

/** Fontes instaladas, para a ferramenta Texto. */
fun fontFamilies(): List<String> {
    val m = FontMgr.default
    return (0 until m.familiesCount).map { m.getFamilyName(it) }.filter { it.isNotBlank() && !it.startsWith("@") }.distinct().sortedBy { it.lowercase() }
}

fun Image.toBitmap(): ImageBitmap = toComposeImageBitmap()

/** No Windows a tela já é desenhada pelo Skia: o canvas é o mesmo e a folha não guarda nada. */
object SkiaSheet

@Composable
fun rememberSkiaSheet() = SkiaSheet

@Suppress("UNUSED_PARAMETER")
fun DrawScope.drawSkia(sheet: SkiaSheet, block: (org.jetbrains.skia.Canvas) -> Unit) = drawIntoCanvas { block(it.skiaCanvas) }

/** Pinta o texto diagramado pelo Compose numa imagem do motor. */
fun paintText(c: org.jetbrains.skia.Canvas, layout: TextLayoutResult) = TextPainter.paint(c.asComposeCanvas(), layout)

fun Modifier.cursorIcon(id: Int): Modifier = pointerHoverIcon(PointerIcon(java.awt.Cursor(id)), overrideDescendants = false)

// ---- Arquivos

/** Janela principal, dona das caixas de arquivo. */
var Editor.frame: Frame?
    get() = (host as WindowsHost).frame
    set(v) {
        (host as WindowsHost).frame = v
    }

fun platformHost(ed: Editor): Host = WindowsHost(ed)

val Editor.capture: Capture get() = (host as WindowsHost).capture

class WindowsHost(private val ed: Editor) : Host {
    var frame: Frame? = null
    val capture by lazy { Capture(ed) }

    private fun nativeDialog(title: String, mode: Int, name: String, multiple: Boolean = false): List<File> {
        val d = FileDialog(frame, title, mode)
        ed.settings["pasta"].takeIf { it.isNotEmpty() && File(it).isDirectory }?.let { d.directory = it }
        d.file = name
        d.isMultipleMode = multiple
        d.isVisible = true
        if (d.file == null) return emptyList()
        d.directory?.let { ed.settings["pasta"] = it }
        return d.files?.toList().orEmpty()
    }

    // No Windows o filtro do FileDialog é o próprio nome com curingas.
    override fun pickImages(title: String, multiple: Boolean, done: (List<File>) -> Unit) =
        done(nativeDialog(title, FileDialog.LOAD, app.dionisio.codec.Codecs.filterPatterns.joinToString(";") + ";*.${app.dionisio.codec.Project.EXT};*.pdf", multiple))

    override fun pickSave(title: String, name: String, ext: String, done: (File) -> Unit) {
        val f = nativeDialog(title, FileDialog.SAVE, "$name.$ext").firstOrNull() ?: return
        done(if (f.extension.equals(ext, true)) f else File(f.path + ".$ext"))
    }

    override fun pickFolder(title: String, initial: File?, done: (File) -> Unit) {
        val c = javax.swing.JFileChooser(initial?.takeIf { it.isDirectory } ?: Paths.pictures)
        c.fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
        c.dialogTitle = title
        if (c.showDialog(frame, "Selecionar") == javax.swing.JFileChooser.APPROVE_OPTION) done(c.selectedFile)
    }

    /** Pastas abrem no Explorer; arquivos de documento abrem no programa padrão. */
    override fun openExternal(f: File) {
        Thread {
            runCatching {
                when {
                    f.isDirectory || f.extension.lowercase() in setOf("pdf", "docx", "odt", "pptx", "rtf", "html", "txt") -> java.awt.Desktop.getDesktop().open(f)
                    else -> ProcessBuilder("explorer.exe", "/select,", f.absolutePath).start()
                }
            }
        }.start()
    }
}

// ---- Área de transferência

object Clip {
    private class ImageClip(private val image: BufferedImage, private val png: ByteArray) : Transferable {
        // PNG primeiro: mantém a transparência nos programas que o entendem.
        override fun getTransferDataFlavors() = arrayOf(PNG, DataFlavor.imageFlavor)
        override fun isDataFlavorSupported(f: DataFlavor) = f in transferDataFlavors
        override fun getTransferData(f: DataFlavor): Any = when (f) {
            PNG -> ByteArrayInputStream(png)
            DataFlavor.imageFlavor -> image
            else -> throw UnsupportedFlavorException(f)
        }
    }

    private val PNG = DataFlavor("image/png", "PNG")

    /** Trocável nos testes, para não mexer na área de transferência da pessoa. */
    var clipboard: () -> java.awt.datatransfer.Clipboard = { Toolkit.getDefaultToolkit().systemClipboard }

    /** Cópia interna sem perda (16 bits), válida enquanto a área de transferência for nossa. */
    private var internalClip: Pair<Transferable, Image>? = null

    fun putImage(img: Image) {
        val px = img.readArgb()
        val opaque = px.all { it ushr 24 == 255 }
        val b = BufferedImage(img.width, img.height, if (opaque) BufferedImage.TYPE_INT_RGB else BufferedImage.TYPE_INT_ARGB)
        b.setRGB(0, 0, img.width, img.height, px, 0, img.width)
        val clip = ImageClip(b, img.encodeToData(EncodedImageFormat.PNG, 100, 3)!!.bytes)
        clipboard().setContents(clip, null)
        internalClip = clip to img
    }

    fun putText(s: String) = clipboard().setContents(StringSelection(s), null)

    fun read(): ClipContent {
        val content = runCatching { clipboard().getContents(null) }.getOrNull() ?: return ClipContent.Empty
        val img = internalClip?.takeIf { it.first === content }?.second ?: runCatching {
            when {
                content.isDataFlavorSupported(PNG) -> (content.getTransferData(PNG) as InputStream).use { Image.makeFromEncoded(it.readBytes()) }
                content.isDataFlavorSupported(DataFlavor.imageFlavor) -> fromAwt(content.getTransferData(DataFlavor.imageFlavor) as java.awt.Image)
                else -> null
            }
        }.getOrNull()
        if (img != null) return ClipContent.Picture(img)
        if (content.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
            val files = runCatching { (content.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).filterIsInstance<File>() }.getOrDefault(emptyList()).filter { it.isFile }
            if (files.isNotEmpty()) return ClipContent.Files(files)
        }
        return ClipContent.NoImage
    }

    private fun fromAwt(a: java.awt.Image): Image {
        val w = a.getWidth(null)
        val h = a.getHeight(null)
        val b = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        b.createGraphics().apply { drawImage(a, 0, 0, null); dispose() }
        val px = b.getRGB(0, 0, w, h, null, 0, w)
        // Alguns programas entregam alfa zerado numa imagem opaca.
        if (px.all { it ushr 24 == 0 }) for (i in px.indices) px[i] = px[i] or 0xFF000000.toInt()
        return imageFromArgb(w, h, px)
    }
}

/** Scanner e papel de parede, pelo Windows. */
object Device {
    fun scan(target: File): Boolean = WinBridge.scan(target)
    fun setWallpaper(image: File, style: String) = WinBridge.setWallpaper(image, style)
}

// ---- Janelas que só existem no Windows

@Composable
fun PlatformSheet(ed: Editor, d: Dialog) {
    when (d) {
        Dialog.Capture -> CaptureSheet(ed)
        Dialog.Shortcuts -> ShortcutsSheet(ed)
        Dialog.Print -> ed.tab?.let { PrintSheet(ed, it) }
        else -> {}
    }
}

@Composable
fun PlatformPreferences(ed: Editor) {
    var check by remember { mutableStateOf(ed.settings.flag("atualizar", true)) }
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

@Composable
private fun PrintSheet(ed: Editor, t: Tab) {
    val printers by produceState<List<javax.print.PrintService>?>(null) { value = withContext(Dispatchers.IO) { runCatching { Printing.printers() }.getOrDefault(emptyList()) } }
    var chosen by remember { mutableStateOf<javax.print.PrintService?>(null) }
    var setup by remember { mutableStateOf(PageSetup()) }
    var copies by remember { mutableIntStateOf(1) }
    var gray by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    val service = chosen ?: printers?.firstOrNull()
    val tabs = if (all) ed.tabs.toList() else listOf(t)
    fun toPdf() = ed.pickSave("Salvar em PDF", ed.baseName(t), "pdf") { file ->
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
        SplitPane(430.dp, 1.1f, { PagesPreview(tabs, setup, gray, false, it) }) { left ->
            Column(left.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(11.dp)) {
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
        }
    }
}
