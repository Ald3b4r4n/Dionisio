package app.dionisio

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import app.dionisio.codec.Codecs
import app.dionisio.engine.Depth
import app.dionisio.engine.ShapeKind
import app.dionisio.support.Settings
import app.dionisio.ui.AdjustPanel
import app.dionisio.ui.CanvasInput
import app.dionisio.ui.Dialog
import app.dionisio.ui.DionisioApp
import app.dionisio.ui.Editor
import app.dionisio.ui.Keys
import app.dionisio.ui.Retouch
import app.dionisio.ui.Tab
import app.dionisio.ui.ThemeMode
import app.dionisio.ui.Tool
import java.io.File
import java.nio.file.Files
import javax.swing.SwingUtilities
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.swing.Swing
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Point

private fun scene(w: Int, h: Int, scale: Float, ed: Editor, input: CanvasInput) =
    ImageComposeScene(w, h, Density(scale), Dispatchers.Swing) { DionisioApp(ed, input) }

/** A interface real desenhada fora da tela, com ponteiro simulado: serve às capturas e aos testes de uso. */
class Stage(val w: Int, val h: Int, dark: Boolean = false, val scale: Float = 1.25f) : AutoCloseable {
    private val tmp = Files.createTempDirectory("dionisio-shots").toFile()
    val settings = Settings(File(tmp, "p.properties")).also { it["tema"] = (if (dark) ThemeMode.DARK else ThemeMode.LIGHT).name }
    val ed: Editor = ui { Editor(settings, CoroutineScope(SupervisorJob() + Dispatchers.Swing)) }
    val input: CanvasInput = CanvasInput(ed)
    val keys = Keys(ed, input)
    private val scene: ImageComposeScene = ui { scene(w, h, scale, ed, input) }
    private var now = 0L

    init {
        settle()
    }

    fun <T> ui(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var r: Result<T>? = null
        SwingUtilities.invokeAndWait { r = runCatching(block) }
        return r!!.getOrThrow()
    }

    fun settle(frames: Int = 6, stepMs: Long = 60) = repeat(frames) {
        now += stepMs * 1_000_000
        ui { scene.render(now).close() }
        Thread.sleep(8)
    }

    /** Espera terminar o que roda em segundo plano. */
    fun idle() {
        val end = System.currentTimeMillis() + 120_000
        settle(3)
        while (ui { ed.busy != null } && System.currentTimeMillis() < end) {
            Thread.sleep(30)
            settle(1)
        }
        settle()
    }

    fun pointer(type: PointerEventType, at: Offset, pressed: Boolean, right: Boolean = false) = ui {
        now += 16_000_000
        scene.sendPointerEvent(
            type, at, timeMillis = now / 1_000_000, buttons = PointerButtons(isPrimaryPressed = pressed && !right, isSecondaryPressed = pressed && right),
            button = if (type == PointerEventType.Move) null else if (right) PointerButton.Secondary else PointerButton.Primary,
        )
        scene.render(now).close()
    }

    /** Canto da área de desenho na janela, medido pelo ponteiro. */
    private fun board(): Offset = ui {
        val t = ed.tab!!
        val side = if (ed.sidePanel || ed.actions.adjust != null) 289f else 0f
        val vw = t.viewport.width
        val vh = t.viewport.height
        Offset(w - side * scale - vw, h - 33f * scale - vh)
    }

    fun screen(x: Float, y: Float): Offset = board() + ui { ed.tab!!.toScreen(x, y) }

    /** Arrasta o ponteiro por pontos do documento, como uma pessoa faria. */
    fun drag(vararg pts: Pair<Number, Number>, steps: Int = 12, right: Boolean = false) {
        val p = pts.map { screen(it.first.toFloat(), it.second.toFloat()) }
        pointer(PointerEventType.Move, p[0], false)
        pointer(PointerEventType.Press, p[0], true, right)
        for (i in 1 until p.size) for (k in 1..steps) pointer(PointerEventType.Move, p[i - 1] + (p[i] - p[i - 1]) * (k / steps.toFloat()), true, right)
        pointer(PointerEventType.Release, p.last(), false, right)
        Thread.sleep(5)
    }

    fun click(x: Number, y: Number, right: Boolean = false) {
        val p = screen(x.toFloat(), y.toFloat())
        pointer(PointerEventType.Move, p, false)
        pointer(PointerEventType.Press, p, true, right)
        pointer(PointerEventType.Release, p, false, right)
        // Evita que dois cliques distantes contem como duplo.
        Thread.sleep(360)
    }

    fun shot(file: File) {
        idle()
        ui {
            now += 400_000_000
            scene.render(now).close()
            now += 400_000_000
            scene.render(now).use { file.writeBytes(it.encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        }
    }

    override fun close() {
        ui { scene.close() }
        tmp.deleteRecursively()
    }
}

/** Folha escrita, fotografada de lado sobre uma mesa. */
private fun sheetPhoto(): org.jetbrains.skia.Image = Depth.EIGHT.surface(1200, 1000).use { f ->
    val c = f.canvas
    val p = org.jetbrains.skia.Paint().apply { isAntiAlias = true }
    c.clear(0xFF5A4638.toInt())
    val quad = listOf(Point(372.5f, 265.4f), Point(789.1f, 110.1f), Point(1068.3f, 799.4f), Point(311.6f, 943.2f))
    c.save()
    // Da folha para a foto: o inverso da correção.
    val m = app.dionisio.engine.Geometry.perspective(quad, 600f, 848.6f).mat
    c.concat(org.jetbrains.skia.Matrix33(
        m[4] * m[8] - m[5] * m[7], m[2] * m[7] - m[1] * m[8], m[1] * m[5] - m[2] * m[4],
        m[5] * m[6] - m[3] * m[8], m[0] * m[8] - m[2] * m[6], m[2] * m[3] - m[0] * m[5],
        m[3] * m[7] - m[4] * m[6], m[1] * m[6] - m[0] * m[7], m[0] * m[4] - m[1] * m[3],
    ))
    p.color = 0xFFF6F3EC.toInt()
    c.drawRect(org.jetbrains.skia.Rect(0f, 0f, 600f, 848f), p)
    p.color = 0xFF1F2A33.toInt()
    val face = org.jetbrains.skia.FontMgr.default.matchFamilyStyle("Georgia", org.jetbrains.skia.FontStyle.NORMAL)
    c.drawString("Contrato de aluguel", 60f, 110f, org.jetbrains.skia.Font(face, 40f), p)
    val text = listOf("As partes combinam o aluguel da casa descrita abaixo,", "pelo prazo de doze meses, a contar da assinatura.", "", "O valor é pago até o dia 5 de cada mês, por Pix ou", "boleto. O atraso gera multa de 2%.", "", "A casa é entregue pintada e limpa, e deve voltar do", "mesmo jeito no fim do prazo.")
    text.forEachIndexed { i, t -> c.drawString(t, 60f, 180f + i * 34, org.jetbrains.skia.Font(face, 19f), p) }
    for (x in listOf(60f, 340f)) c.drawRect(org.jetbrains.skia.Rect(x, 720f, x + 200, 722f), p)
    c.restore()
    f.makeImageSnapshot()
}

/** Funções da versão 1.2. */
private fun news(out: File, photo: File) {
    Stage(1600, 1000).use { s ->
        val ed = s.ed
        s.ui { ed.open(listOf(photo.absoluteFile)) }
        s.idle()
        s.ui { ed.actions.cutOut() }
        s.idle()
        s.shot(File(out, "recorte.png"))
        s.ui { ed.message = null; ed.actions.undo() }
        // Barco, reflexo, corda e estaca, pintados em três vezes.
        s.ui { ed.chooseTool(Tool.RETOUCH); ed.retouch = Retouch.REMOVE; ed.size = 80 }
        val boat = arrayOf(625 to 600, 615 to 690, 640 to 780, 700 to 800, 830 to 790, 850 to 700, 760 to 640, 640 to 600, 680 to 720, 800 to 740, 700 to 670)
        s.drag(*boat, steps = 8)
        s.shot(File(out, "apagar-1.png"))
        s.ui { ed.size = 50 }
        s.drag(930 to 760, 922 to 905)
        s.idle()
        s.ui { ed.size = 24 }
        s.drag(855 to 735, 880 to 790, 910 to 835, 900 to 895)
        s.shot(File(out, "apagar-2.png"))
        s.ui { ed.actions.openAdjust(AdjustPanel.Color); ed.actions.colors(app.dionisio.engine.Adjust(temperature = 40f, saturation = 25f)) }
        s.idle()
        s.ui { ed.actions.applyAdjust("Cor e luz") }
        s.idle()
        s.ui { ed.actions.openTune(1) }
        s.shot(File(out, "ajuste.png"))
        s.ui { ed.actions.cancelAdjust(); ed.chooseTool(Tool.STEP); ed.color1 = 0xFFC8412F.toInt() }
        s.click(180, 480)
        s.click(450, 480)
        s.click(850, 360)
        s.shot(File(out, "numeros.png"))
        s.ui { ed.actions.commitAll(); ed.dialog = Dialog.Capture }
        s.shot(File(out, "captura.png"))
        s.ui { ed.tab!!.doc.fileRef = app.dionisio.engine.FileRef(File("lagoa.jpg"), app.dionisio.codec.ImageFormat.JPEG.id, 200_000); ed.actions.flatten(); ed.dialog = Dialog.Save(ed.tab!!) }
        s.settle(40)
        s.pointer(PointerEventType.Move, Offset(1150f, 985f), false)
        Thread.sleep(5000)
        s.shot(File(out, "limite.png"))
        s.ui { ed.dialog = null; ed.add(app.dionisio.engine.Document.fromImage(sheetPhoto(), Depth.EIGHT, "Contrato", true)); ed.chooseTool(Tool.STRAIGHTEN) }
        s.shot(File(out, "endireitar-1.png"))
        s.ui { ed.actions.straighten() }
        s.shot(File(out, "endireitar-2.png"))
    }
    Stage(1125, 750).use { s ->
        s.ui { s.ed.open(listOf(photo.absoluteFile)) }
        s.idle()
        s.ui { s.ed.chooseTool(Tool.RETOUCH) }
        s.shot(File(out, "janela-pequena.png"))
    }
}

fun main(args: Array<String>) {
    val out = File(args.firstOrNull() ?: "build/screenshots").apply { mkdirs() }
    val photo = File(System.getProperty("dionisio.sample") ?: "docs/sample/lagoa.jpg")
    var code = 0
    try {
        Stage(1600, 1000).use { s ->
            val ed = s.ed
            s.ui { listOf("Lagoa glacial.jxl", "Convite.dionisio", "Recibo março.pdf", "Retrato.heic").forEach { ed.recents += "C:\\Users\\voce\\Pictures\\$it" } }
            s.shot(File(out, "inicio.png"))

            fun open(): Tab {
                s.ui { ed.open(listOf(photo.absoluteFile)) }
                s.idle()
                return ed.tab!!
            }
            var t = open()
            val w = t.state.width
            val h = t.state.height
            // Desenhos de verdade, feitos com o ponteiro.
            s.ui { ed.actions.addLayer(); ed.chooseTool(Tool.TEXT); ed.color1 = 0xFFFFFDF8.toInt(); ed.color2 = 0xFF2F5D78.toInt(); ed.textStyle = ed.textStyle.copy(font = "Georgia", size = w / 20) }
            s.click(w * 0.14, h * 0.60)
            s.settle()
            s.ui { t.text!!.value = androidx.compose.ui.text.input.TextFieldValue("Barco da vila") }
            s.settle()
            s.ui { ed.actions.commitText(); ed.chooseTool(Tool.SHAPE); ed.shape = ShapeKind.ARROW_LINE; ed.size = w / 200 }
            s.drag(w * 0.43 to h * 0.635, w * 0.555 to h * 0.66)
            s.ui { ed.actions.commitAll(); ed.shape = ShapeKind.OVAL; ed.shapeStyle = ed.shapeStyle.copy(fill = app.dionisio.engine.FillKind.NONE, stroke = app.dionisio.engine.StrokeKind.DASHED) }
            s.drag(w * 0.565 to h * 0.53, w * 0.885 to h * 0.82)
            s.settle()
            s.shot(File(out, "editor.png"))

            // Explicações ao passar o mouse: em uma ferramenta e em um item de menu.
            fun hover(x: Int, y: Int) {
                s.pointer(PointerEventType.Move, Offset(x.toFloat(), y.toFloat()), false)
                val end = System.currentTimeMillis() + 900
                while (System.currentTimeMillis() < end) s.settle(1)
            }
            fun press(x: Int, y: Int) {
                for (e in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) s.pointer(e, Offset(x.toFloat(), y.toFloat()), e == PointerEventType.Press)
                s.settle(20)
            }
            hover(34, 321)
            s.shot(File(out, "ajuda-ferramenta.png"))
            press(93, 28)
            hover(200, 330)
            s.shot(File(out, "ajuda-menu.png"))
            press(1150, 985)

            s.ui { ed.actions.commitAll(); ed.actions.selectLayer(0); ed.lookGroup = app.dionisio.engine.LookGroup.CINEMA; ed.actions.openAdjust(AdjustPanel.Looks) }
            s.idle()
            s.shot(File(out, "filtros.png"))
            s.ui { ed.actions.cancelAdjust(); ed.actions.openAdjust(AdjustPanel.Color) }
            s.idle()
            s.shot(File(out, "cor-e-luz.png"))
            s.ui { ed.actions.cancelAdjust(); ed.chooseTool(Tool.CROP); t = ed.tab!!; t.crop = org.jetbrains.skia.Rect(w * 0.18f, h * 0.2f, w * 0.82f, h * 0.9f) }
            s.shot(File(out, "corte.png"))
            s.ui { ed.backToPreviousTool(); ed.dialog = Dialog.Save(ed.tab!!) }
            Thread.sleep(600)
            s.settle(40)
            press(460, 470)
            s.pointer(PointerEventType.Move, Offset(1150f, 985f), false)
            Thread.sleep(6000)
            s.shot(File(out, "salvar.png"))
            s.ui { ed.dialog = Dialog.ExportDoc }
            s.settle(20)
            Thread.sleep(2500)
            s.shot(File(out, "exportar.png"))
            s.ui { ed.dialog = Dialog.Print }
            s.settle(20)
            Thread.sleep(2500)
            s.shot(File(out, "imprimir.png"))
            for ((n, d) in listOf("novo" to Dialog.New, "redimensionar" to Dialog.Resize, "tela" to Dialog.CanvasSize, "girar" to Dialog.Transform, "lote" to Dialog.Batch, "propriedades" to Dialog.Properties, "preferencias" to Dialog.Preferences, "atalhos" to Dialog.Shortcuts)) {
                s.ui { ed.dialog = d }
                s.shot(File(out, "$n.png"))
            }
            s.ui { ed.dialog = null; ed.chooseTool(Tool.TEXT) }
            s.shot(File(out, "barra-texto.png"))
            s.ui { ed.chooseTool(Tool.SELECT); ed.actions.selectAll() }
            s.shot(File(out, "selecao.png"))
            s.ui { ed.about = true }
            s.shot(File(out, "sobre.png"))
        }
        Stage(1600, 1000, dark = true).use { s ->
            s.ui { s.ed.open(listOf(photo.absoluteFile)) }
            s.idle()
            s.ui { s.ed.chooseTool(Tool.SHAPE) }
            s.shot(File(out, "editor-escuro.png"))
            s.ui { s.ed.about = true }
            s.shot(File(out, "sobre-escuro.png"))
        }
        news(out, photo)
        // Sobre inteiro, como página.
        Stage(1100, 2100).use { s ->
            s.ui { s.ed.about = true }
            s.shot(File(out, "sobre-completo.png"))
        }
        println("Capturas em ${out.absolutePath}; codecs ${Codecs.available}, ${Depth.EIGHT}, ${Point(0f, 0f)}")
    } catch (e: Throwable) {
        e.printStackTrace()
        code = 1
    }
    exitProcess(code)
}
