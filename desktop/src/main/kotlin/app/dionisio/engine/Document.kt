package app.dionisio.engine

import java.io.File
import java.util.IdentityHashMap
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode

enum class LayerBlend(val label: String, val mode: BlendMode) {
    NORMAL("Normal", BlendMode.SRC_OVER),
    MULTIPLY("Multiplicar", BlendMode.MULTIPLY),
    SCREEN("Divisão (clarear)", BlendMode.SCREEN),
    OVERLAY("Sobrepor", BlendMode.OVERLAY),
    DARKEN("Escurecer", BlendMode.DARKEN),
    LIGHTEN("Clarear", BlendMode.LIGHTEN),
    SOFT_LIGHT("Luz suave", BlendMode.SOFT_LIGHT),
    HARD_LIGHT("Luz forte", BlendMode.HARD_LIGHT),
    COLOR_DODGE("Subexposição de cores", BlendMode.COLOR_DODGE),
    COLOR_BURN("Superexposição de cores", BlendMode.COLOR_BURN),
    DIFFERENCE("Diferença", BlendMode.DIFFERENCE),
    HUE("Matiz", BlendMode.HUE),
    SATURATION("Saturação", BlendMode.SATURATION),
    COLOR("Cor", BlendMode.COLOR),
    LUMINOSITY("Luminosidade", BlendMode.LUMINOSITY),
}

/** Texto que continua editável: os blocos da camada guardam só o desenho dele. */
data class TextBlock(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val text: String,
    val font: String,
    val size: Float,
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val strike: Boolean,
    val align: Int,
    val color: Int,
    /** Cor do fundo da caixa, ou null. */
    val back: Int?,
) {
    fun contains(px: Float, py: Float, reach: Float = 0f) = px >= x - reach && px <= x + w + reach && py >= y - reach && py <= y + h + reach
    fun moved(dx: Float, dy: Float) = copy(x = x + dx, y = y + dy)
    fun scaled(k: Float) = copy(x = x * k, y = y * k, w = w * k, h = h * k, size = size * k)
}

/**
 * Ajuste de cor guardado como camada: muda a aparência do que está embaixo sem tocar nos pixels.
 * Com [masked], os blocos da camada dizem onde ele vale (opaco = vale); sem, vale em tudo.
 */
data class Tune(val adjust: Adjust = Adjust(), val look: Look? = null, val strength: Float = 1f, val masked: Boolean = false) {
    val matrix: Mx get() = look?.matrix?.mix(strength) ?: adjust.matrix()
    val label: String get() = look?.label ?: "Cor e luz"
}

data class Layer(
    val id: Long,
    val name: String,
    val tiles: Tiles,
    val visible: Boolean = true,
    val opacity: Float = 1f,
    val blend: LayerBlend = LayerBlend.NORMAL,
    /** Fundo opaco: a borracha e os recortes pintam com a Cor 2, como no Paint. */
    val background: Boolean = false,
    val text: TextBlock? = null,
    val tune: Tune? = null,
) {
    /** Camada comum, de pixels. */
    val plain: Boolean get() = text == null && tune == null

    /** Novos pixels: se era texto, deixa de ser editável como texto. */
    fun painted(t: Tiles) = copy(tiles = t, text = null)

    companion object {
        private var next = 1L
        fun newId() = synchronized(this) { next++ }
    }
}

/** Estado completo e imutável do documento; o histórico é uma lista destes estados. */
data class DocState(val width: Int, val height: Int, val layers: List<Layer>, val active: Int) {
    val layer: Layer get() = layers[active]
    val bounds: IRect get() = irect(0, 0, width, height)

    fun withLayer(layer: Layer, index: Int = active) = copy(layers = layers.toMutableList().also { it[index] = layer })
    fun withTiles(tiles: Tiles) = withLayer(layer.painted(tiles))

    /** Ajustes e misturas leem o que já foi desenhado: a tela precisa de um grupo próprio. */
    val isolated: Boolean get() = layers.any { it.tune != null || it.blend != LayerBlend.NORMAL }

    /** Camada de pixels que recebe a pintura quando a ativa só guarda um ajuste. */
    val target: Int
        get() = if (layer.tune == null) active else (active downTo 0).firstOrNull { layers[it].plain } ?: layers.indices.firstOrNull { layers[it].plain } ?: active

    /**
     * Onde entra um desenho novo: por cima dos ajustes que mudam a camada ativa, para sair na cor
     * escolhida. Sem ajustes por cima, é a própria camada ativa.
     */
    fun drawing(depth: Depth): DocState {
        val top = layers.indices.lastOrNull { it > active && layers[it].tune != null && layers[it].visible } ?: return this
        layers.getOrNull(top + 1)?.let { if (it.plain && it.visible && it.name == DRAWING) return copy(active = top + 1) }
        return copy(layers = layers.toMutableList().also { it.add(top + 1, Layer(Layer.newId(), DRAWING, Tiles.empty(width, height, depth))) }, active = top + 1)
    }

    /** Camada da foto, abaixo dos ajustes, quando a ativa é a de desenho e não tem nada em [area]. */
    fun photoAt(area: IRect): Int {
        if (photo == active) return active
        val r = area.clipTo(width, height) ?: return active
        if (layer.tiles.indicesIn(r).any { layer.tiles.tile(it) != null } && layer.tiles.toImage(r).use { it.readArgb() }.any { it ushr 24 > 0 }) return active
        return photo
    }

    /** A camada da foto quando a ativa é a de desenho, por cima dos ajustes; senão, a própria ativa. */
    val photo: Int
        get() = if (layer.name != DRAWING || layers.getOrNull(active - 1)?.tune == null) active else (active - 1 downTo 0).firstOrNull { layers[it].plain } ?: active

    fun draw(
        canvas: Canvas,
        sampling: SamplingMode = NEAREST,
        visible: IRect? = null,
        previewFilter: ColorFilter? = null,
        afterActive: ((Canvas) -> Unit)? = null,
    ) {
        layers.forEachIndexed { i, l ->
            if (!l.visible) return@forEachIndexed
            val isActive = i == active
            if (l.tune != null) return@forEachIndexed drawTune(canvas, l, l.tune, sampling, visible)
            // Com objeto flutuante a camada precisa ser isolada para o objeto herdar mistura e opacidade.
            val isolate = isActive && afterActive != null && (l.opacity < 1f || l.blend != LayerBlend.NORMAL)
            val paint = Paint().apply {
                isAntiAlias = false
                alpha = (l.opacity * 255).toInt().coerceIn(0, 255)
                blendMode = l.blend.mode
            }
            if (isolate) {
                canvas.saveLayer(null, paint)
                l.tiles.draw(canvas, null, sampling, visible)
                afterActive(canvas)
                canvas.restore()
            } else {
                if (isActive && previewFilter != null) paint.colorFilter = previewFilter
                l.tiles.draw(canvas, paint, sampling, visible)
                if (isActive) afterActive?.invoke(canvas)
            }
        }
    }

    /** Troca as cores do que já está desenhado em [canvas], que precisa estar isolado num grupo. */
    private fun drawTune(canvas: Canvas, l: Layer, t: Tune, sampling: SamplingMode, visible: IRect?) {
        // Alfa saturado mais SRC_ATOP: mistura só a cor e preserva a transparência original.
        val m = t.matrix.m.copyOf().also { it[18] = 255f }
        val back = ImageFilter.makeColorFilter(Mx(m).filter(), null, null)
        val paint = Paint().apply {
            alpha = (l.opacity * 255).toInt().coerceIn(0, 255)
            blendMode = BlendMode.SRC_ATOP
        }
        canvas.save()
        (visible ?: bounds).let { canvas.clipRect(Rect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()), false) }
        canvas.saveLayer(Canvas.SaveLayerRec(null, paint, back))
        if (t.masked) {
            canvas.saveLayer(null, Paint().apply { blendMode = BlendMode.DST_IN })
            l.tiles.draw(canvas, null, sampling, visible)
            canvas.restore()
        }
        canvas.restore()
        canvas.restore()
    }

    /** Junta as camadas visíveis em uma imagem só. [matte] pinta o fundo (formatos sem transparência). */
    fun flatten(depth: Depth, matte: Int? = null, region: IRect = bounds): Image =
        depth.surface(region.width, region.height).use { s ->
            matte?.let { s.canvas.clear(it) }
            s.canvas.translate(-region.left.toFloat(), -region.top.toFloat())
            // Mistura isolada: modos como Multiplicar não enxergam o matte.
            s.canvas.saveLayer(null, null)
            draw(s.canvas, visible = region)
            s.canvas.restore()
            s.makeImageSnapshot()
        }
}

/** Arquivo de origem do documento e as opções usadas na última gravação. */
/** Camada criada sozinha para os desenhos feitos depois de um ajuste. */
const val DRAWING = "Desenho"

data class FileRef(val file: File, val formatId: String, val maxBytes: Long? = null)

/** Documento aberto: estado atual mais histórico de desfazer e refazer. */
class Document(initial: DocState, val depth: Depth, var title: String, var dpi: Float = 96f) {
    val id = synchronized(Companion) { nextId++ }
    var state: DocState = initial
        private set
    var fileRef: FileRef? = null
    /** [moved]: o passo mudou a posição dos pixels; antes dele nada mais coincide com o estado atual. */
    private class Step(val label: String, val state: DocState, val moved: Boolean)

    private val undo = ArrayDeque<Step>()
    private val redo = ArrayDeque<Step>()
    private var savedState: DocState? = initial

    val dirty: Boolean get() = savedState !== state
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    val undoLabel get() = undo.lastOrNull()?.label
    val redoLabel get() = redo.lastOrNull()?.label
    val history: List<String> get() = undo.map { it.label }
    var lastLabel: String = ""
        private set

    /** Mostra um estado temporário (traço em andamento, prévia) sem gravar no histórico. */
    fun preview(s: DocState) {
        state = s
    }

    /** Grava [next] no histórico. [from] é o estado a que o desfazer volta. */
    fun commit(label: String, next: DocState, from: DocState = state, moved: Boolean = false) {
        if (next === from) {
            state = next
            return
        }
        undo.addLast(Step(label, from, moved))
        redo.clear()
        state = next
        lastLabel = label
        trim()
    }

    fun undo(): Boolean {
        val s = undo.removeLastOrNull() ?: return false
        redo.addLast(Step(s.label, state, s.moved))
        state = s.state
        return true
    }

    fun redo(): Boolean {
        val s = redo.removeLastOrNull() ?: return false
        undo.addLast(Step(s.label, state, s.moved))
        state = s.state
        return true
    }

    /**
     * Estado de onde o pincel de desfazer traz os pixels: o mais antigo que ainda coincide com o
     * atual ou, com [last], o de antes da última mudança. Passos com o rótulo [skip] não contam.
     */
    fun past(last: Boolean, skip: String): DocState? {
        var found: DocState? = null
        for (s in undo.reversed()) {
            if (s.moved || s.state.width != state.width || s.state.height != state.height) break
            if (s.label == skip) continue
            found = s.state
            if (last) break
        }
        return found
    }

    fun markSaved() {
        savedState = state
    }

    fun markDirty() {
        savedState = null
    }

    /** Memória dos blocos retidos pelo histórico, sem contar blocos compartilhados duas vezes. */
    fun retainedBytes(): Long {
        val seen = IdentityHashMap<Image, Unit>()
        var total = 0L
        fun add(s: DocState) = s.layers.forEach { l ->
            l.tiles.images.forEach { if (seen.put(it, Unit) == null) total += it.width.toLong() * it.height * (depth.bits / 2) }
        }
        add(state)
        undo.forEach { add(it.state) }
        redo.forEach { add(it.state) }
        return total
    }

    private fun trim() {
        var dropped = false
        while (undo.size > MAX_STEPS || (undo.size > MIN_STEPS && retainedBytes() > MAX_BYTES)) {
            undo.removeFirst()
            dropped = true
        }
        if (dropped) Memory.hint()
    }

    companion object {
        private var nextId = 1L
        private const val MAX_STEPS = 200
        private const val MIN_STEPS = 5
        private const val MAX_BYTES = 1_500_000_000L

        fun blank(w: Int, h: Int, depth: Depth = Depth.EIGHT, color: Int? = 0xFFFFFFFF.toInt(), title: String = "Sem título", dpi: Float = 96f): Document {
            val tiles = if (color == null) Tiles.empty(w, h, depth) else Tiles.filled(w, h, depth, color)
            val layer = Layer(Layer.newId(), if (color == null) "Camada 1" else "Fundo", tiles, background = color != null)
            return Document(DocState(w, h, listOf(layer), 0), depth, title, dpi)
        }

        fun fromImage(image: Image, depth: Depth, title: String, opaque: Boolean, dpi: Float = 96f): Document {
            val layer = Layer(Layer.newId(), if (opaque) "Fundo" else "Camada 1", Tiles.of(image, depth), background = opaque)
            return Document(DocState(image.width, image.height, listOf(layer), 0), depth, title, dpi)
        }
    }
}

/**
 * Os pixels ficam na memória nativa do Skia, que o coletor do Java não enxerga: depois de
 * descartar muitos blocos é preciso pedir uma coleta (concorrente, ver jvmArgs).
 */
object Memory {
    @Volatile private var last = 0L

    fun hint(force: Boolean = false) {
        val now = System.nanoTime()
        if (!force && now - last < 4_000_000_000L) return
        last = now
        System.gc()
    }
}
