package app.dionisio

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.input.TextFieldValue
import app.dionisio.codec.ImageFormat
import app.dionisio.engine.Adjust
import app.dionisio.engine.Depth
import app.dionisio.engine.Effect
import app.dionisio.engine.FileRef
import app.dionisio.engine.Look
import app.dionisio.engine.LookGroup
import app.dionisio.ui.AdjustPanel
import app.dionisio.ui.Beside
import app.dionisio.ui.Dialog
import app.dionisio.ui.Guide
import app.dionisio.ui.Hint
import app.dionisio.ui.Retouch
import app.dionisio.ui.Side
import app.dionisio.ui.Tool
import java.io.File
import java.util.TreeSet
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** As explicações que aparecem ao passar o mouse. */
class GuideTest {
    private val s = Stage(1600, 1000)
    private val ed = s.ed

    @AfterTest
    fun close() {
        Guide.onHint = null
        s.close()
    }

    private fun hover(x: Int, y: Int, waitMs: Long = 900): Hint? {
        s.pointer(PointerEventType.Move, Offset(x.toFloat(), y.toFloat()), false)
        val end = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < end) s.settle(1)
        return s.ui { ed.hints.shown }
    }

    private fun press(x: Int, y: Int) {
        for (e in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) s.pointer(e, Offset(x.toFloat(), y.toFloat()), e == PointerEventType.Press)
        s.settle()
    }

    private fun new() {
        s.ui { ed.newDocument(400, 300, Depth.EIGHT, 0xFFFFFFFF.toInt(), 96f) }
        s.settle()
    }

    @Test
    fun everythingHasAnExplanation() {
        val missing = TreeSet<String>()
        // Tamanhos prontos: quem explica é a linha "Atalhos", em volta deles.
        val seen = HashSet<String>()
        Guide.onHint = { title, explained ->
            seen += title
            if (!explained && !Regex("""\d+%""").matches(title)) missing += title
        }
        s.ui { ed.recents += "C:\\Fotos\\Lagoa.jxl" }
        s.settle()
        new()
        new()
        Tool.entries.forEach { t -> s.ui { ed.chooseTool(t) }; s.settle(2) }
        s.ui { ed.chooseTool(Tool.SELECT); ed.actions.selectAll(); ed.actions.addLayer(); ed.actions.copy(merged = true); ed.actions.lift(copy = true) }
        s.settle()
        s.ui { ed.actions.commitAll() }
        for (p in listOf(AdjustPanel.Color, AdjustPanel.Looks) + Effect.entries.map { AdjustPanel.Fx(it) }) {
            s.ui { ed.actions.openAdjust(p) }
            s.idle()
            // Só a categoria aberta mostra os estilos: passa por todas.
            if (p == AdjustPanel.Looks) for (g in LookGroup.entries + null) s.ui { ed.lookGroup = g }.also { s.idle() }
            s.ui { ed.actions.cancelAdjust() }
            s.idle()
        }
        for (x in listOf(93, 169, 245, 331, 412, 484, 550)) {
            press(x, 28)
            press(1150, 985)
        }
        val tab = s.ui { ed.tab!! }
        // Opções que só aparecem em certas situações.
        for (r in Retouch.entries) s.ui { ed.chooseTool(Tool.RETOUCH); ed.retouch = r }.also { s.settle(2) }
        s.ui { ed.chooseTool(Tool.TEXT) }
        s.click(60, 60)
        s.settle()
        s.ui { tab.text!!.value = TextFieldValue("Oi"); ed.actions.commitText() }
        s.ui { ed.actions.selectLayer(tab.state.layers.lastIndex) }
        s.settle()
        s.ui { ed.actions.openAdjust(AdjustPanel.Looks); ed.actions.look(Look.GRAY, 1f) }
        s.idle()
        s.ui { ed.actions.applyAdjust(Look.GRAY.label) }
        s.idle()
        val tune = s.ui { tab.state.layers.indexOfFirst { it.tune != null } }
        s.ui { ed.actions.selectLayer(tune) }
        s.settle()
        s.ui { ed.actions.openTune(tune) }
        s.settle()
        s.ui { ed.actions.cancelAdjust(); ed.actions.openAdjust(AdjustPanel.Color); ed.actions.colors(Adjust(brightness = 20f)) }
        s.idle()
        s.ui { ed.actions.applyAdjust("x") }
        s.idle()
        s.ui { ed.actions.openAdjust(AdjustPanel.Color) }
        s.settle()
        s.ui { ed.actions.cancelAdjust(); ed.chooseTool(Tool.STEP) }
        s.click(100, 100)
        s.settle()
        s.ui { ed.actions.commitAll(); ed.chooseTool(Tool.STRAIGHTEN) }
        s.settle()
        s.ui { ed.chooseTool(Tool.SELECT); ed.actions.flatten() }
        s.settle()
        s.ui { tab.doc.fileRef = FileRef(File("a.jpg"), ImageFormat.JPEG.id, 200_000) }
        val f = File("a.pdf")
        val dialogs = listOf(
            Dialog.New, Dialog.Save(tab), Dialog.Resize, Dialog.CanvasSize, Dialog.Transform, Dialog.ExportDoc, Dialog.Print, Dialog.Batch, Dialog.Properties, Dialog.Preferences,
            Dialog.Shortcuts, Dialog.Ocr, Dialog.Pdf(f, 3), Dialog.Error("Aviso", "Texto"), Dialog.Unsaved(listOf(tab)) {}, Dialog.Recover(listOf(f)), Dialog.Capture,
        )
        for (d in dialogs) {
            s.ui { ed.dialog = d }
            s.settle()
        }
        s.ui { ed.dialog = null; ed.about = true }
        s.settle()
        assertEquals(emptySet<String>(), missing.toSet())
        // Um item de cada menu e de cada janela: prova de que o percurso passou por todos.
        val sample = listOf(
            "Sair", "Limpar a camada", "Remover fundo", "Remover fundo de cor lisa", "Achatar imagem", "Nitidez…", "Tela cheia", "Sobre o Dionisio", "Criar", "JPEG XL", "Método", "Posição", "Ângulo exato", "Página web", "Cópias",
            "Adicionar…", "Memória", "Programa padrão para imagens", "Criar Word…", "Páginas", "Entendi", "Não salvar", "Recuperar", "LinkedIn", "Temperatura", "Sépia", "Só esta", "Fixar", "Capturar a tela…", "Apagar objeto", "Endireitar documento…", "Capturar", "Uma página que rola",
            "Pincel de desfazer", "Voltar ao começo", "Mudar o texto", "Mudar o ajuste", "Retirar este ajuste", "Tirar filtro", "Tirar efeito", "Tirar seleção", "Sem filtro", "Próximo número", "Achar a folha", "Limitar o tamanho do arquivo",
        )
        assertEquals(emptyList(), sample + Look.entries.map { it.label } + LookGroup.entries.map { it.label } + Effect.entries.map { it.label } - seen)
    }

    @Test
    fun hoverExplainsToolsAndMenus() {
        new()
        val crop = assertNotNull(hover(34, 321))
        assertEquals("Cortar", crop.title)
        assertEquals("C", crop.shortcut)
        assertTrue(crop.help!!.example.isNotEmpty())
        // Mesmo desabilitado ou sem clicar, o menu se explica.
        assertEquals("Menu Arquivo", hover(93, 28)?.title)
        press(93, 28)
        assertNull(s.ui { ed.hints.shown }, "o clique dispensa a explicação")
        assertEquals("Abrir", hover(180, 130)?.title)
        press(1150, 985)
        assertNull(hover(700, 985), "fora de um item, nada aparece")
    }

    @Test
    fun cardAvoidsTheItemAndTheOtherOptions() {
        val window = IntSize(1600, 1000)
        val card = IntSize(395, 180)
        fun place(side: Side, area: IntRect, frame: IntRect = area) =
            IntRect(Beside(Hint("", null, "", side, area, frame), 8, 2).calculatePosition(IntRect.Zero, window, LayoutDirection.Ltr, card), card)
        val dialog = IntRect(324, 200, 1274, 800)
        val format = IntRect(353, 388, 568, 485)
        assertTrue(!place(Side.RIGHT, format, dialog).overlaps(dialog), "cabe abaixo da janela")
        val tall = IntRect(225, 40, 1375, 960)
        val option = IntRect(250, 403, 835, 463)
        assertTrue(place(Side.RIGHT, option, tall).left > option.right, "vai para a borda oposta")
        for (side in Side.entries) for (x in 0..1560 step 130) for (y in 0..960 step 80) {
            val area = IntRect(x, y, x + 40, y + 40)
            val r = place(side, area)
            assertTrue(!r.overlaps(area) && r.left >= 0 && r.top >= 0 && r.right <= 1600 && r.bottom <= 1000, "$side $area $r")
        }
    }

    @Test
    fun canBeTurnedOff() {
        new()
        s.ui { ed.toggleExplain() }
        s.settle()
        val crop = assertNotNull(hover(34, 321))
        assertNull(crop.help)
        assertNull(hover(93, 28), "o menu já tem o nome escrito")
        s.ui { ed.toggleExplain() }
    }
}
