package app.dionisio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextLayoutResult
import app.dionisio.codec.CodecException
import app.dionisio.codec.Codecs
import app.dionisio.codec.ImageFormat
import app.dionisio.codec.Project
import app.dionisio.codec.SaveOptions
import app.dionisio.docs.PdfImport
import app.dionisio.engine.BrushKind
import app.dionisio.engine.Depth
import app.dionisio.engine.DocState
import app.dionisio.engine.Document
import app.dionisio.engine.Geometry
import app.dionisio.engine.Effect
import app.dionisio.engine.FileRef
import app.dionisio.engine.Memory
import app.dionisio.engine.ShapeKind
import app.dionisio.engine.ShapeStyle
import app.dionisio.support.Format
import app.dionisio.support.Paths
import app.dionisio.support.Settings
import app.dionisio.support.Updater
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Point
import org.jetbrains.skia.Rect

enum class Tool(val label: String, val key: String) {
    SELECT("Seleção retangular", "S"),
    LASSO("Seleção livre", "L"),
    WAND("Varinha mágica", "W"),
    CROP("Cortar", "C"),
    STRAIGHTEN("Endireitar documento", "Q"),
    PENCIL("Lápis", "P"),
    BRUSH("Pincéis", "B"),
    ERASER("Borracha", "E"),
    FILL("Balde de tinta", "F"),
    GRADIENT("Degradê", "G"),
    PICKER("Conta-gotas", "I"),
    TEXT("Texto", "T"),
    SHAPE("Formas", "U"),
    STEP("Números em sequência", "N"),
    RETOUCH("Retoque", "R"),
    ZOOM("Lupa", "Z"),
    HAND("Mover a visão", "H"),
}

enum class Retouch(val label: String, val about: String) {
    REMOVE("Apagar objeto", "Pinte por cima do que deve sumir e solte"),
    BLUR("Desfocar", "Suaviza a área pintada"),
    PIXELATE("Pixelar", "Esconde rostos, placas e textos"),
    CLONE("Clonar", "Alt + clique marca a origem"),
    RESTORE("Pincel de desfazer", "Só onde você pintar volta a ser como era"),
}

enum class ThemeMode(val label: String) { SYSTEM("Do sistema"), LIGHT("Marfim"), DARK("Noite polar") }

data class TextStyleOptions(
    val font: String = "Segoe UI",
    val size: Int = 32,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val align: Int = 0,
    val background: Boolean = false,
)

sealed interface Dialog {
    data object New : Dialog
    data class Save(val tab: Tab, val then: (() -> Unit)? = null) : Dialog
    data object Resize : Dialog
    data object CanvasSize : Dialog
    data object Transform : Dialog
    data object ExportDoc : Dialog
    data object Print : Dialog
    data object Batch : Dialog
    data object Ocr : Dialog
    data object Properties : Dialog
    data object Preferences : Dialog
    data object Shortcuts : Dialog
    data object Capture : Dialog
    data class Pdf(val file: File, val pages: Int) : Dialog
    data class Unsaved(val tabs: List<Tab>, val then: () -> Unit) : Dialog
    data class Recover(val items: List<File>) : Dialog
    data class Error(val title: String, val message: String) : Dialog
}

/** Painel de ajuste com prévia ao vivo na tela. */
sealed interface AdjustPanel {
    data object Color : AdjustPanel
    data object Looks : AdjustPanel
    data class Fx(val effect: Effect) : AdjustPanel
}

class Busy(val label: String, val job: Job?)

/**
 * Estado do aplicativo: abas, arquivos, ferramentas e preferências. As operações sobre a imagem
 * ficam em Actions.kt. Roda na thread da interface, exceto o que passa por [busy].
 */
class Editor(val settings: Settings, val scope: CoroutineScope) {
    var frame: Frame? = null
    var onExit: () -> Unit = {}
    val updater = Updater(scope) { onExit() }

    val tabs = mutableStateListOf<Tab>()
    var current by mutableIntStateOf(-1)
    val tab: Tab? get() = tabs.getOrNull(current)

    // Ferramentas e estilos
    var tool by mutableStateOf(Tool.BRUSH)
        private set
    private var previousTool = Tool.BRUSH
    var color1 by mutableIntStateOf(0xFF1F2A33.toInt())
    var color2 by mutableIntStateOf(0xFFFFFFFF.toInt())
    var editingSecond by mutableStateOf(false)
    var brush by mutableStateOf(BrushKind.ROUND)
    private val sizes = mutableStateListOf<Int>().apply {
        Tool.entries.forEach {
            val default = when (it) { Tool.PENCIL -> 1; Tool.SHAPE -> 5; Tool.RETOUCH -> 60; Tool.STEP -> 44; else -> 18 }
            add(settings.int("tamanho.${it.name}", default).coerceIn(1, MAX_SIZE))
        }
    }
    var size: Int
        get() = sizes[tool.ordinal]
        set(v) {
            sizes[tool.ordinal] = v.coerceIn(1, MAX_SIZE)
            settings["tamanho.${tool.name}"] = "${sizes[tool.ordinal]}"
        }
    var opacity by mutableStateOf(1f)
    var tolerance by mutableStateOf(0.12f)
    var contiguous by mutableStateOf(true)
    var transparentSelection by mutableStateOf(false)
    var shape by mutableStateOf(ShapeKind.RECT)
    var shapeStyle by mutableStateOf(ShapeStyle())
    var retouch by mutableStateOf(Retouch.REMOVE)

    /** Pincel de desfazer: volta só a última mudança, em vez do começo. */
    var restoreLast by mutableStateOf(false)
    var stepNumber by mutableIntStateOf(1)
    var strength by mutableStateOf(0.4f)
    var cloneSource by mutableStateOf<Point?>(null)
    var cloneOffset: Point? = null
    var gradientToTransparent by mutableStateOf(false)
    var gradientRadial by mutableStateOf(false)
    var cropRatio by mutableStateOf<Float?>(null)

    /** Proporção da folha endireitada; null = a medida pelos cantos. */
    var sheetRatio by mutableStateOf<Float?>(null)
    var textStyle by mutableStateOf(TextStyleOptions())
    val customColors = mutableStateListOf<Int>().apply { addAll(settings.list("cores").mapNotNull { it.toLongOrNull(16)?.toInt() }) }

    // Interface
    var dialog by mutableStateOf<Dialog?>(null)
    var about by mutableStateOf(false)
    var dropping by mutableStateOf(false)

    /** Botão principal do diálogo aberto, acionado também por Enter. */
    var primary: (() -> Unit)? = null
    var busy by mutableStateOf<Busy?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    var fullscreen by mutableStateOf(false)
    var grid by mutableStateOf(settings.flag("grade", true))
    var rulers by mutableStateOf(settings.flag("reguas", true))
    var explain by mutableStateOf(settings.flag("explicacoes", true))
    val hints = Hints()
    var theme by mutableStateOf(ThemeMode.entries.firstOrNull { it.name == settings["tema"] } ?: ThemeMode.LIGHT)
    var sidePanel by mutableStateOf(settings.flag("painel", true))
    var cursor by mutableStateOf<Point?>(null)
    val recents = mutableStateListOf<String>().apply { addAll(settings.list("recentes")) }

    /** Campos de texto com foco: atalhos de uma tecla ficam desligados. */
    var typing by mutableIntStateOf(0)

    /** Diagrama o texto em pixels do documento; fornecido pela tela. */
    var measureText: ((TextEdit) -> TextLayoutResult)? = null

    val actions = Actions(this)
    val capture = Capture(this)
    private val recoveryDir = File(Paths.dataDir, "recuperacao")

    fun toast(text: String) {
        message = text
    }

    fun toggleRulers() {
        rulers = !rulers
        settings["reguas"] = "$rulers"
    }

    fun toggleExplain() {
        explain = !explain
        settings["explicacoes"] = "$explain"
    }

    fun toggleGrid() {
        grid = !grid
        settings["grade"] = "$grid"
    }

    fun togglePanel() {
        sidePanel = !sidePanel
        settings["painel"] = "$sidePanel"
    }

    fun chooseTheme(m: ThemeMode) {
        theme = m
        settings["tema"] = m.name
    }

    fun fail(title: String, e: Throwable) {
        if (e is CancellationException) return
        val msg = when (e) {
            is OutOfMemoryError -> "Memória insuficiente para esta operação. Feche outras imagens ou reduza o tamanho."
            is CodecException -> e.message!!
            else -> e.message ?: e.toString()
        }
        dialog = Dialog.Error(title, msg)
    }

    /** Roda [work] fora da interface, bloqueando a edição. [done] volta na thread da interface. */
    fun <T> busy(label: String, title: String = "Não foi possível concluir", work: () -> T, done: (T) -> Unit = {}) {
        if (busy != null) return
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val r = runInterruptible(Dispatchers.IO) { work() }
                busy = null
                done(r)
            } catch (e: CancellationException) {
                busy = null
                throw e
            } catch (e: Throwable) {
                busy = null
                fail(title, e)
            }
        }
        busy = Busy(label, job)
        job.start()
    }

    /** Atualiza o texto do andamento; pode ser chamado de qualquer thread. */
    fun busyLabel(text: String) {
        scope.launch { busy = busy?.let { Busy(text, it.job) } }
    }

    fun cancelBusy() {
        busy?.job?.cancel()
    }

    fun chooseTool(t: Tool) {
        if (t == tool) return
        actions.commitAll()
        if (tool != Tool.PICKER) previousTool = tool
        tool = t
        tab?.let { tab ->
            frameFor(tab, tab.selection?.bounds)
            if (t == Tool.CROP || t == Tool.STRAIGHTEN) tab.selection = null
            tab.changed()
        }
    }

    /** Coloca na aba a moldura que a ferramenta atual usa: a de corte ou os quatro cantos da folha. */
    fun frameFor(tab: Tab, area: Rect? = null) {
        val w = tab.state.width.toFloat()
        val h = tab.state.height.toFloat()
        tab.crop = if (tool == Tool.CROP) area ?: Rect(0f, 0f, w, h) else null
        tab.quad = if (tool == Tool.STRAIGHTEN) Geometry.findSheet(tab.state) ?: listOf(Point(w * 0.1f, h * 0.1f), Point(w * 0.9f, h * 0.1f), Point(w * 0.9f, h * 0.9f), Point(w * 0.1f, h * 0.9f)) else null
    }

    fun backToPreviousTool() = chooseTool(previousTool)

    // ---- Abas e arquivos

    fun add(doc: Document): Tab {
        actions.commitAll()
        val t = Tab(doc)
        // A tela em branco intocada dá lugar ao arquivo aberto.
        val blank = tab?.takeIf { doc.fileRef != null && it.doc.fileRef == null && !it.doc.dirty && !it.doc.canUndo && it.doc.title == UNTITLED }
        if (blank != null) {
            tabs[current] = t
        } else {
            tabs += t
            current = tabs.lastIndex
        }
        frameFor(t)
        about = false
        Memory.hint()
        return t
    }

    fun newDocument(w: Int, h: Int, depth: Depth, color: Int?, dpi: Float) {
        runCatching { add(Document.blank(w, h, depth, color, UNTITLED, dpi)) }.onFailure { fail("Não foi possível criar a imagem", it) }
    }

    fun select(i: Int) {
        if (i == current) return
        actions.commitAll()
        current = i
    }

    private fun remember(f: File) {
        recents.remove(f.path)
        recents.add(0, f.path)
        while (recents.size > 12) recents.removeAt(recents.lastIndex)
        settings.setList("recentes", recents)
    }

    fun forget(path: String) {
        recents.remove(path)
        settings.setList("recentes", recents)
    }

    fun open(files: List<File>) {
        val list = files.filter { f ->
            val i = tabs.indexOfFirst { it.doc.fileRef?.file == f }
            if (i >= 0) select(i)
            i < 0
        }
        if (list.isEmpty()) return
        val pdf = list.firstOrNull { it.extension.equals("pdf", true) }
        if (pdf != null) {
            busy("Lendo ${pdf.name}…", "Não foi possível abrir o PDF", { PdfImport.pageCount(pdf) }) { n -> dialog = Dialog.Pdf(pdf, n) }
            return
        }
        busy(if (list.size == 1) "Abrindo ${list[0].name}…" else "Abrindo ${list.size} imagens…", "Não foi possível abrir", {
            list.map { f ->
                runCatching { if (f.extension.equals(Project.EXT, true)) Codecs.Opened(Project.open(f), null) else Codecs.open(f) }.map { f to it }
            }
        }) { results ->
            val errors = ArrayList<String>()
            results.forEach { r ->
                r.onSuccess { (f, o) ->
                    add(o.document)
                    remember(f)
                    o.notice?.let(::toast)
                }.onFailure { errors += it.message ?: "$it" }
            }
            if (errors.isNotEmpty()) dialog = Dialog.Error("Não foi possível abrir", errors.joinToString("\n\n"))
        }
    }

    private fun nativeDialog(title: String, mode: Int, name: String, multiple: Boolean = false): List<File> {
        val d = FileDialog(frame, title, mode)
        settings["pasta"].takeIf { it.isNotEmpty() && File(it).isDirectory }?.let { d.directory = it }
        d.file = name
        d.isMultipleMode = multiple
        d.isVisible = true
        if (d.file == null) return emptyList()
        d.directory?.let { settings["pasta"] = it }
        return d.files?.toList().orEmpty()
    }

    // No Windows o filtro do FileDialog é o próprio nome com curingas.
    fun pickImages(title: String): List<File> = nativeDialog(title, FileDialog.LOAD, Codecs.filterPatterns.joinToString(";") + ";*.${Project.EXT};*.pdf", true)

    fun openDialog() = open(pickImages("Abrir imagem"))

    fun pickSave(title: String, name: String, ext: String): File? {
        val f = nativeDialog(title, FileDialog.SAVE, "$name.$ext").firstOrNull() ?: return null
        return if (f.extension.equals(ext, true)) f else File(f.path + ".$ext")
    }

    fun pickFolder(title: String, initial: File?): File? {
        val c = javax.swing.JFileChooser(initial?.takeIf { it.isDirectory } ?: Paths.pictures)
        c.fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
        c.dialogTitle = title
        return if (c.showDialog(frame, "Selecionar") == javax.swing.JFileChooser.APPROVE_OPTION) c.selectedFile else null
    }

    fun baseName(t: Tab): String = t.title.let { n ->
        val ext = File(n).extension.lowercase()
        if (ext.isNotEmpty() && (ext in Codecs.openable || ext == Project.EXT || ext == "pdf")) n.substringBeforeLast('.') else n
    }

    /** Grava no mesmo arquivo quando o formato preserva o documento; senão abre "Salvar como". */
    fun save(t: Tab? = tab, then: (() -> Unit)? = null) {
        t ?: return
        actions.commitAll()
        val ref = t.doc.fileRef
        val fmt = ImageFormat.byId(ref?.formatId)
        when {
            ref == null -> dialog = Dialog.Save(t, then)
            ref.formatId == Project.EXT -> saveProject(t, ref.file, then)
            // Camadas se perderiam em silêncio numa gravação direta.
            fmt == null || t.state.layers.size > 1 -> dialog = Dialog.Save(t, then)
            else -> {
                val lossless = fmt.lossless && settings.flag("semperda.${fmt.id}", false)
                saveImage(t, ref.file, fmt, SaveOptions(settings.int("qualidade.${fmt.id}", 92), lossless, t.doc.depth == Depth.SIXTEEN), then, ref.maxBytes)
            }
        }
    }

    fun saveProject(t: Tab, file: File, then: (() -> Unit)?) {
        val state = t.state
        busy("Salvando ${file.name}…", "Não foi possível salvar", { Project.save(t.doc, state, file) }) { finishSave(t, file, Project.EXT, then) }
    }

    /** Com [maxBytes], o arquivo respeita esse limite; [ready] é o resultado já calculado para ele. */
    fun saveImage(t: Tab, file: File, f: ImageFormat, o: SaveOptions, then: (() -> Unit)?, maxBytes: Long? = null, ready: Codecs.Fit? = null) {
        val state = t.state
        settings["formato"] = f.id
        if (maxBytes == null) {
            settings["qualidade.${f.id}"] = "${o.quality}"
            settings["semperda.${f.id}"] = "${o.lossless}"
        }
        busy("Salvando ${file.name}…", "Não foi possível salvar", {
            if (maxBytes == null) {
                Codecs.save(state, t.doc.depth, t.doc.dpi, file, f, o)
            } else {
                val fit = ready ?: Codecs.fit(state, t.doc.depth, t.doc.dpi, f, o, maxBytes) ?: throw CodecException("A imagem não cabe em ${Format.bytes(maxBytes)}. Escolha um limite maior.")
                Codecs.atomicWrite(file) { it.writeBytes(fit.bytes) }
            }
            file.length()
        }) { finishSave(t, file, f.id, then, " · ${Format.bytes(it)}", maxBytes) }
    }

    private fun finishSave(t: Tab, file: File, id: String, then: (() -> Unit)?, extra: String = "", maxBytes: Long? = null) {
        t.doc.fileRef = FileRef(file, id, maxBytes)
        t.doc.markSaved()
        t.changed()
        dropRecovery(t)
        remember(file)
        toast("Salvo em ${file.name}$extra")
        then?.invoke()
    }

    fun close(t: Tab) {
        actions.commitAll()
        if (t.doc.dirty) dialog = Dialog.Unsaved(listOf(t)) { discard(t) } else discard(t)
    }

    fun discard(t: Tab) {
        val i = tabs.indexOf(t)
        if (i < 0) return
        dropRecovery(t)
        tabs.removeAt(i)
        current = if (tabs.isEmpty()) -1 else min(if (i < current) current - 1 else current, tabs.lastIndex)
        Memory.hint(true)
    }

    fun requestExit(then: () -> Unit = onExit) {
        actions.commitAll()
        val leave = {
            tabs.toList().forEach(::dropRecovery)
            then()
        }
        val dirty = tabs.filter { it.doc.dirty }
        if (dirty.isEmpty()) leave() else dialog = Dialog.Unsaved(dirty, leave)
    }

    // ---- Recuperação automática

    fun startAutosave() {
        val found = recoveryDir.listFiles { f -> f.extension == Project.EXT }?.toList().orEmpty()
        if (found.isNotEmpty()) dialog = Dialog.Recover(found)
        scope.launch {
            while (true) {
                delay(45_000)
                for (t in tabs.toList()) autosave(t)
            }
        }
    }

    suspend fun autosave(t: Tab) {
        val s = t.state
        if (!t.doc.dirty || t.transient || t.floating != null || t.recoveredState === s || busy != null) return
        val f = t.recovery ?: File(recoveryDir, "${System.currentTimeMillis()}-${t.doc.id}.${Project.EXT}").also { t.recovery = it }
        withContext(Dispatchers.IO) {
            runCatching {
                Project.save(t.doc, s, f)
                File(f.path + ".nome").writeText(t.title)
            }
        }.onSuccess { t.recoveredState = s }
        // Fechada ou salva enquanto gravava: a cópia não serve mais.
        if (t.recovery !== f) discardRecovery(listOf(f))
    }

    internal fun dropRecovery(t: Tab) {
        t.recovery?.let { discardRecovery(listOf(it)) }
        t.recovery = null
        t.recoveredState = null
    }

    fun recoveryName(f: File) = runCatching { File(f.path + ".nome").readText() }.getOrDefault(f.name)

    fun recover(files: List<File>) = busy("Recuperando…", "Não foi possível recuperar", { files.map { f -> f to runCatching { Project.open(f) }.getOrNull() } }) { list ->
        list.forEach { (f, doc) ->
            if (doc != null) {
                doc.title = recoveryName(f).substringBeforeLast('.') + " (recuperado)"
                doc.fileRef = null
                doc.markDirty()
                add(doc).recovery = f
            } else {
                discardRecovery(listOf(f))
            }
        }
        if (list.any { it.second == null }) toast("Parte dos arquivos estava incompleta e não pôde ser recuperada")
    }

    fun discardRecovery(files: List<File>) = files.forEach {
        it.delete()
        File(it.path + ".nome").delete()
    }

    fun openExternal(f: File) {
        Thread { runCatching { if (f.isDirectory) java.awt.Desktop.getDesktop().open(f) else ProcessBuilder("explorer.exe", "/select,", f.absolutePath).start() } }.start()
    }

    fun addCustomColor(c: Int) {
        val v = c or 0xFF000000.toInt()
        customColors.remove(v)
        customColors.add(0, v)
        while (customColors.size > 12) customColors.removeAt(customColors.lastIndex)
        settings.setList("cores", customColors.map { "%08x".format(it) })
    }

    companion object {
        const val UNTITLED = "Sem título"
        const val MAX_SIZE = 500
    }
}
