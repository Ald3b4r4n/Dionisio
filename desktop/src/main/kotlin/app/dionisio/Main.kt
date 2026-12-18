package app.dionisio

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.dionisio.support.FileAssociations
import app.dionisio.support.Paths
import app.dionisio.support.Settings
import app.dionisio.support.SingleInstance
import app.dionisio.ui.CanvasInput
import app.dionisio.ui.Dialog
import app.dionisio.ui.DionisioApp
import app.dionisio.ui.Editor
import app.dionisio.ui.frame
import app.dionisio.ui.Ivory
import app.dionisio.ui.Keys
import app.dionisio.ui.PolarNight
import app.dionisio.ui.isDark
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.awt.Frame
import java.awt.datatransfer.DataFlavor
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import javax.swing.UIManager
import kotlinx.coroutines.channels.Channel

private val incoming = Channel<List<String>>(Channel.UNLIMITED)

/** Falhas inesperadas ficam num arquivo, mostradas na próxima abertura. */
private val crashFile get() = File(Paths.dataDir, "falha.txt")

private fun installCrashLog() = Thread.setDefaultUncaughtExceptionHandler { _, e ->
    runCatching {
        val w = StringWriter()
        e.printStackTrace(PrintWriter(w))
        crashFile.writeText("Dionisio ${BuildInfo.VERSION} · ${System.getProperty("os.name")} ${System.getProperty("os.version")}\n\n$w")
    }
    e.printStackTrace()
}

private interface Dwm : com.sun.jna.Library {
    fun DwmSetWindowAttribute(hwnd: Pointer, attribute: Int, value: IntByReference, size: Int): Int
}

/** Pinta a barra de título do Windows 11 com a cor do tema. Em versões antigas o pedido é ignorado. */
private fun paintTitleBar(frame: Frame, dark: Boolean) {
    if (!Paths.isWindows) return
    runCatching {
        val dwm = Native.load("dwmapi", Dwm::class.java)
        val hwnd = Pointer(Native.getWindowID(frame))
        val p = if (dark) PolarNight else Ivory
        fun set(attribute: Int, v: Int) = dwm.DwmSetWindowAttribute(hwnd, attribute, IntByReference(v), 4)
        fun bgr(c: androidx.compose.ui.graphics.Color) = ((c.blue * 255).toInt() shl 16) or ((c.green * 255).toInt() shl 8) or (c.red * 255).toInt()
        set(20, if (dark) 1 else 0)
        set(34, bgr(p.line))
        set(35, bgr(p.chrome))
        set(36, bgr(p.ink))
    }
}

@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    val instance = SingleInstance()
    if (!instance.acquire(args.toList())) return
    if (args.isNotEmpty()) incoming.trySend(args.toList())
    installCrashLog()
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    val settings = Settings(File(Paths.dataDir, "preferencias.properties"))
    Thread { runCatching { FileAssociations.ensureRegistered() } }.apply { isDaemon = true }.start()

    application(exitProcessOnExit = true) {
        val scope = rememberCoroutineScope()
        val ed = remember { Editor(settings, scope) }
        val input = remember { CanvasInput(ed) }
        val keys = remember { Keys(ed, input) }
        val state = rememberWindowState(
            placement = if (settings.flag("janela.max", false)) WindowPlacement.Maximized else WindowPlacement.Floating,
            size = DpSize(settings.int("janela.w", 1320).dp, settings.int("janela.h", 860).dp), position = WindowPosition.PlatformDefault,
        )
        fun quit() {
            settings["janela.max"] = "${state.placement == WindowPlacement.Maximized}"
            if (state.placement == WindowPlacement.Floating) {
                settings["janela.w"] = "${state.size.width.value.toInt()}"
                settings["janela.h"] = "${state.size.height.value.toInt()}"
            }
            instance.release()
            exitApplication()
        }
        ed.onExit = ::quit

        LaunchedEffect(Unit) {
            // Restos de atualizações anteriores.
            ed.updater.cleanup()
            if (settings.flag("atualizar", true)) ed.updater.check(silent = true)
            ed.startAutosave()
            crashFile.takeIf { it.isFile }?.let { f ->
                val text = runCatching { f.readText() }.getOrDefault("")
                File(f.path + ".antiga").delete()
                f.renameTo(File(f.path + ".antiga"))
                if (ed.dialog == null && text.isNotEmpty()) ed.dialog = Dialog.Error("O Dionisio fechou por causa de um erro", "Os detalhes estão em ${f.path}.antiga\n\n" + text.lines().drop(2).take(3).joinToString("\n"))
            }
            instance.listen { incoming.trySend(it) }
            for (batch in incoming) {
                val files = batch.map { File(it.trim().removeSurrounding("\"")) }.filter { it.isFile }.map { it.absoluteFile }
                ed.about = false
                if (files.isNotEmpty()) ed.open(files)
                ed.frame?.let { f ->
                    if (f.state == Frame.ICONIFIED) f.state = Frame.NORMAL
                    f.toFront()
                    f.requestFocus()
                }
            }
        }
        LaunchedEffect(ed.fullscreen) {
            if (ed.fullscreen) state.placement = WindowPlacement.Fullscreen else if (state.placement == WindowPlacement.Fullscreen) state.placement = WindowPlacement.Floating
        }

        val title = ed.tab?.let { t -> t.version; (if (t.doc.dirty) "• " else "") + t.title + " – Dionisio" } ?: "Dionisio"
        Window({ ed.requestExit() }, state, title = title, onPreviewKeyEvent = keys::handle) {
            val dark = isDark(ed.theme)
            DisposableEffect(Unit) {
                ed.frame = window
                // Cada tamanho com o próprio enquadramento, como no .ico.
                window.iconImages = listOf(16, 20, 24, 32, 40, 48, 64, 256).map { javax.imageio.ImageIO.read(Editor::class.java.getResource("/icones/$it.png")) }
                window.minimumSize = java.awt.Dimension(900, 600)
                onDispose { ed.frame = null }
            }
            LaunchedEffect(dark) { paintTitleBar(window, dark) }
            val target = remember {
                object : DragAndDropTarget {
                    override fun onEntered(event: DragAndDropEvent) { ed.dropping = true }
                    override fun onExited(event: DragAndDropEvent) { ed.dropping = false }
                    override fun onEnded(event: DragAndDropEvent) { ed.dropping = false }
                    override fun onDrop(event: DragAndDropEvent): Boolean {
                        ed.dropping = false
                        val t = event.awtTransferable
                        if (!t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return false
                        return runCatching {
                            incoming.trySend((t.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).map { (it as File).absolutePath }).isSuccess
                        }.getOrDefault(false)
                    }
                }
            }
            Box(Modifier.fillMaxSize().dragAndDropTarget({ ed.busy == null && ed.dialog == null }, target)) { DionisioApp(ed, input) }
        }
    }
}
