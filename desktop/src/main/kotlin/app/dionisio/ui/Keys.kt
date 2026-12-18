package app.dionisio.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlin.math.max

val shortcutList: List<Pair<String, List<Pair<String, String>>>> = listOf(
    "Ferramentas" to Tool.entries.map { it.key to it.label },
    "Pintura" to listOf(
        "[ e ]" to "Diminuir e aumentar o tamanho", "X" to "Trocar Cor 1 e Cor 2", "D" to "Preto e branco",
        "Shift" to "Reta, quadrado, círculo e ângulos de 45°", "Shift + clique" to "Reta a partir do último traço", "Alt + clique" to "Marcar a origem do clone",
        "Enter" to "Fixar o objeto, o corte ou o polígono", "Esc" to "Cancelar", "Setas" to "Mover 1 px (com Shift, 10 px)",
    ),
    "Arquivo" to listOf(
        "Ctrl+N" to "Novo", "Ctrl+O" to "Abrir", "Ctrl+S" to "Salvar", "Ctrl+Shift+S" to "Salvar como", "Ctrl+E" to "Exportar PDF, Word…",
        "Ctrl+P" to "Imprimir", "Ctrl+W" to "Fechar", "Ctrl+Tab" to "Próxima imagem", "F8" to "Capturar a tela",
    ),
    "Edição" to listOf(
        "Ctrl+Z / Ctrl+Y" to "Desfazer e refazer", "Ctrl+X, C, V" to "Recortar, copiar e colar", "Ctrl+Shift+C" to "Copiar todas as camadas",
        "Ctrl+Shift+V" to "Colar como nova imagem", "Ctrl+A / Ctrl+D" to "Selecionar tudo e tirar a seleção", "Ctrl+Shift+I" to "Inverter a seleção", "Del" to "Apagar a seleção",
    ),
    "Imagem" to listOf(
        "Ctrl+R" to "Redimensionar", "Ctrl+Shift+R" to "Tamanho da tela", "Ctrl+Shift+X" to "Cortar na seleção", "Ctrl+← / →" to "Girar 90°",
        "Ctrl+L" to "Cor e luz", "Ctrl+K" to "Filtros", "Ctrl+I" to "Inverter cores", "Ctrl+Shift+N" to "Nova camada", "Ctrl+J" to "Duplicar camada", "Ctrl+M" to "Mesclar com a de baixo",
    ),
    "Visão" to listOf(
        "Ctrl + roda" to "Zoom no ponteiro", "Roda / Shift + roda" to "Rolar", "Espaço ou botão do meio" to "Mover a visão",
        "Ctrl+0 / Ctrl+1" to "Ajustar à janela e 100%", "F7" to "Painel lateral", "F11" to "Tela cheia",
    ),
)

/** Atalhos da janela. Devolve true quando a tecla foi tratada. */
class Keys(private val ed: Editor, private val input: CanvasInput) {
    private val act get() = ed.actions

    fun handle(e: KeyEvent): Boolean {
        val down = e.type == KeyEventType.KeyDown
        if (e.key == Key.Spacebar && ed.typing == 0 && ed.dialog == null && ed.tab != null) {
            input.spaceDown = down
            return true
        }
        if (!down) return false
        if (ed.busy != null) {
            if (e.key == Key.Escape) ed.cancelBusy()
            return true
        }
        if (ed.dialog != null) return when (e.key) {
            Key.Escape -> {
                if (ed.dialog !is Dialog.Recover) ed.dialog = null
                true
            }
            Key.Enter, Key.NumPadEnter -> if (ed.typing == 0) {
                ed.primary?.invoke()
                true
            } else {
                false
            }
            else -> false
        }
        if (ed.about) {
            if (e.key == Key.Escape) ed.about = false
            return e.key == Key.Escape
        }
        val t = ed.tab
        if (e.key == Key.Escape) return escape(t)
        if (e.isCtrlPressed && !e.isAltPressed) return ctrl(e, t)
        if (ed.typing > 0) return false
        when (e.key) {
            Key.F1 -> ed.dialog = Dialog.Shortcuts
            Key.F7 -> ed.togglePanel()
            Key.F8 -> if (act.adjust == null) ed.dialog = Dialog.Capture
            Key.F11 -> if (t != null) ed.fullscreen = !ed.fullscreen
            else -> return t != null && !e.isAltPressed && act.adjust == null && plain(e, t)
        }
        return true
    }

    private fun escape(t: Tab?): Boolean {
        t ?: return false
        when {
            input.cancel() -> {}
            act.adjust != null -> act.cancelAdjust()
            t.text != null -> act.commitText()
            t.floating != null -> act.cancelFloating()
            t.polygon.isNotEmpty() -> {
                t.polygon = emptyList()
                t.changed()
            }
            t.crop != null || t.quad != null -> ed.backToPreviousTool()
            t.selection != null -> act.deselect()
            ed.fullscreen -> ed.fullscreen = false
            else -> return false
        }
        return true
    }

    private fun ctrl(e: KeyEvent, t: Tab?): Boolean {
        val shift = e.isShiftPressed
        // Funcionam sem imagem aberta.
        when (e.key) {
            Key.N -> if (!shift) return true.also { ed.dialog = Dialog.New }
            Key.O -> return true.also { ed.openDialog() }
            Key.Comma -> return true.also { ed.dialog = Dialog.Preferences }
        }
        if (ed.typing > 0) {
            // Dentro de um campo, editar texto vem primeiro.
            if (e.key == Key.Enter && t?.text != null) {
                act.commitText()
                return true
            }
            if (e.key !in listOf(Key.S, Key.P, Key.E, Key.W)) return false
        }
        if (e.key == Key.V && act.adjust == null) return true.also { act.paste(asNew = shift) }
        t ?: return false
        if (act.adjust != null) {
            if (e.key != Key.Z || shift) return false
            act.undo()
            return true
        }
        fun sheet(d: Dialog) {
            act.commitAll()
            ed.dialog = d
        }
        when (e.key) {
            Key.S -> if (shift) sheet(Dialog.Save(t)) else ed.save()
            Key.E -> sheet(Dialog.ExportDoc)
            Key.P -> sheet(Dialog.Print)
            Key.W -> ed.close(t)
            Key.Z -> if (shift) act.redo() else act.undo()
            Key.Y -> act.redo()
            Key.X -> if (shift) act.crop() else act.cut()
            Key.C -> act.copy(merged = shift)
            Key.A -> act.selectAll()
            Key.D -> act.deselect()
            Key.I -> if (shift) act.invertSelection() else act.invertColors()
            Key.R -> sheet(if (shift) Dialog.CanvasSize else Dialog.Resize)
            Key.N -> act.addLayer()
            Key.J -> act.duplicateLayer()
            Key.M -> if (t.state.active > 0) act.mergeDown()
            Key.L -> act.openAdjust(AdjustPanel.Color)
            Key.K -> act.openAdjust(AdjustPanel.Looks)
            Key.DirectionRight -> act.rotate(1)
            Key.DirectionLeft -> act.rotate(-1)
            Key.Zero, Key.NumPad0 -> t.fit(Tab.MAX_ZOOM)
            Key.One, Key.NumPad1 -> t.zoomTo(1f)
            Key.Equals, Key.Plus, Key.NumPadAdd -> t.zoomStep(true)
            Key.Minus, Key.NumPadSubtract -> t.zoomStep(false)
            Key.Tab -> if (ed.tabs.size > 1) ed.select((ed.current + if (shift) ed.tabs.size - 1 else 1) % ed.tabs.size)
            else -> return false
        }
        return true
    }

    private fun plain(e: KeyEvent, t: Tab): Boolean {
        val step = if (e.isShiftPressed) 10f else 1f
        fun nudge(dx: Float, dy: Float) {
            if (t.floating == null && t.selection != null && t.crop == null) act.lift(copy = false)
            t.floating?.let { act.updateFloating(it.moved(dx * step, dy * step)) }
        }
        when (e.key) {
            Key.DirectionLeft -> nudge(-1f, 0f)
            Key.DirectionRight -> nudge(1f, 0f)
            Key.DirectionUp -> nudge(0f, -1f)
            Key.DirectionDown -> nudge(0f, 1f)
            Key.Delete, Key.Backspace -> act.deleteSelection()
            Key.Enter, Key.NumPadEnter -> when {
                t.polygon.isNotEmpty() -> input.finishPolygon(t)
                t.crop != null -> act.crop()
                t.quad != null -> act.straighten()
                else -> act.commitFloating()
            }
            Key.LeftBracket, Key.Minus -> ed.size -= max(1, ed.size / 10)
            Key.RightBracket, Key.Equals -> ed.size += max(1, ed.size / 10)
            Key.X -> ed.color1 = ed.color2.also { ed.color2 = ed.color1 }
            Key.D -> {
                ed.color1 = 0xFF000000.toInt()
                ed.color2 = 0xFFFFFFFF.toInt()
            }
            else -> {
                if (e.isShiftPressed) return false
                val tool = Tool.entries.firstOrNull { toolKeys[it] == e.key } ?: return false
                ed.chooseTool(tool)
            }
        }
        return true
    }

    private companion object {
        val toolKeys = mapOf(
            Tool.SELECT to Key.S, Tool.LASSO to Key.L, Tool.WAND to Key.W, Tool.CROP to Key.C, Tool.STRAIGHTEN to Key.Q, Tool.STEP to Key.N, Tool.PENCIL to Key.P, Tool.BRUSH to Key.B, Tool.ERASER to Key.E,
            Tool.FILL to Key.F, Tool.GRADIENT to Key.G, Tool.PICKER to Key.I, Tool.TEXT to Key.T, Tool.SHAPE to Key.U, Tool.RETOUCH to Key.R, Tool.ZOOM to Key.Z, Tool.HAND to Key.H,
        )
    }
}
