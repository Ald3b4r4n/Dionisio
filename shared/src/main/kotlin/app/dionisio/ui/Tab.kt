package app.dionisio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import app.dionisio.engine.DocState
import app.dionisio.engine.Document
import app.dionisio.engine.Floating
import app.dionisio.engine.Layer
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Path
import org.jetbrains.skia.Point
import org.jetbrains.skia.Rect

/** Região selecionada. [rect] não nulo = retângulo alinhado aos pixels. */
class Selection(val path: Path, val rect: Rect?) {
    val bounds: Rect = path.bounds
}

/** Caixa de texto em edição, em coordenadas do documento. */
class TextEdit(
    x: Float,
    y: Float,
    w: Float,
    /** Camada de texto em edição; null = texto novo. */
    val layer: Long? = null,
    /** Estado com a camada ainda visível, para desistir da edição. */
    val from: DocState? = null,
) {
    var x by mutableFloatStateOf(x)
    var y by mutableFloatStateOf(y)
    var w by mutableFloatStateOf(w)
    var value by mutableStateOf(TextFieldValue())

    /** Como estava ao começar a edição, para saber se algo mudou. */
    var before: Any? = null
}

/** Documento aberto numa aba: visualização, seleção e objeto solto. */
class Tab(val doc: Document) {
    /** Muda a cada alteração visível; quem desenha lê este contador. */
    var version by mutableIntStateOf(0)
        private set

    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    var viewport = IntSize.Zero
    var fitted = false

    private var area by mutableStateOf<Selection?>(null)
    private var areaOn: List<Layer>? = null
    var selection: Selection?
        get() = area
        set(v) {
            area = v
            areaOn = state.layers
        }

    /** Nada mudou na imagem desde que a área foi marcada: a seleção é o último passo a desfazer. */
    val selectedLast: Boolean get() = area != null && areaOn === state.layers

    var floating by mutableStateOf<Floating?>(null)

    /** Estado anterior ao objeto solto, para desfazer tudo de uma vez. */
    var floatFrom: DocState? = null
    var floatLabel = ""
    var text by mutableStateOf<TextEdit?>(null)
    var crop by mutableStateOf<Rect?>(null)

    /** Cantos da folha a endireitar: superior esquerdo, superior direito, inferior direito, inferior esquerdo. */
    var quad by mutableStateOf<List<Point>?>(null)
    var polygon by mutableStateOf<List<Point>>(emptyList())

    /** Desenho temporário sobre a camada ativa (degradê em andamento). */
    var overlay: ((Canvas) -> Unit)? = null

    /** Traço ou prévia em andamento: o estado atual ainda não é definitivo. */
    var transient = false
    var recovery: File? = null
    var recoveredState: DocState? = null

    val state: DocState get() = doc.state
    val title: String get() = doc.fileRef?.file?.name ?: doc.title

    fun changed() {
        version++
    }

    fun toDoc(p: Offset) = Point((p.x - pan.x) / zoom, (p.y - pan.y) / zoom)
    fun toScreen(x: Float, y: Float) = Offset(x * zoom + pan.x, y * zoom + pan.y)

    private fun fitZoom(max: Float = 1f): Float {
        val z = min((viewport.width - MARGIN * 2) / state.width, (viewport.height - MARGIN * 2) / state.height)
        return z.coerceIn(MIN_ZOOM, min(max, MAX_ZOOM))
    }

    fun fit(max: Float = 1f) {
        if (viewport.width == 0) return
        zoom = fitZoom(max)
        center()
    }

    /** A imagem está do jeito que "Ajustar à tela" deixa: inteira e centralizada. */
    fun isFit(): Boolean {
        if (viewport.width == 0) return false
        val c = Offset((viewport.width - state.width * zoom) / 2, (viewport.height - state.height * zoom) / 2)
        return abs(zoom - fitZoom()) < 0.002f && abs(pan.x - c.x) < 2f && abs(pan.y - c.y) < 2f
    }

    fun center() {
        pan = Offset((viewport.width - state.width * zoom) / 2, (viewport.height - state.height * zoom) / 2).rounded()
    }

    private fun middle() = Offset(viewport.width / 2f, viewport.height / 2f)

    fun zoomTo(z: Float, anchor: Offset = middle()) {
        val d = toDoc(anchor)
        zoom = z.coerceIn(MIN_ZOOM, MAX_ZOOM)
        pan = Offset(anchor.x - d.x * zoom, anchor.y - d.y * zoom)
        clampPan()
    }

    fun zoomStep(up: Boolean, anchor: Offset = middle()) {
        zoomTo(if (up) STEPS.firstOrNull { it > zoom * 1.001f } ?: MAX_ZOOM else STEPS.lastOrNull { it < zoom * 0.999f } ?: MIN_ZOOM, anchor)
    }

    /** Mantém pelo menos um pedaço da imagem visível. */
    fun clampPan() {
        val keep = 60f
        pan = Offset(
            pan.x.coerceIn(min(keep - state.width * zoom, 0f), (viewport.width - keep).coerceAtLeast(0f)),
            pan.y.coerceIn(min(keep - state.height * zoom, 0f), (viewport.height - keep).coerceAtLeast(0f)),
        ).rounded()
    }

    companion object {
        const val MIN_ZOOM = 0.02f
        const val MAX_ZOOM = 64f
        // No celular sobra mais borda: as alças do tamanho da tela ficam ao alcance do dedo.
        val MARGIN = if (TOUCH) 110f else 44f
        val STEPS = listOf(0.02f, 0.05f, 0.1f, 0.125f, 0.25f, 0.33f, 0.5f, 0.67f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f, 6f, 8f, 12f, 16f, 24f, 32f, 48f, 64f)
    }
}

private fun Offset.rounded() = Offset(round(x), round(y))
