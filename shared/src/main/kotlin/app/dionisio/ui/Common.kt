package app.dionisio.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import org.jetbrains.skia.Image

/**
 * O que cada sistema (Windows ou Android) faz do seu jeito: escolher arquivos, abrir com outro app.
 * Cada módulo entrega a sua versão por platformHost().
 */
interface Host {
    /** Escolhe imagens, PDFs ou projetos para abrir. */
    fun pickImages(title: String, multiple: Boolean, done: (List<File>) -> Unit)

    /** Escolhe onde gravar; [done] recebe o arquivo, já com a extensão. */
    fun pickSave(title: String, name: String, ext: String, done: (File) -> Unit)

    /** Escolhe uma pasta de destino. */
    fun pickFolder(title: String, initial: File?, done: (File) -> Unit)

    /** Destino da conversão em lote quando a pessoa não escolhe pasta; null = a pasta da primeira imagem. */
    val batchFolder: File? get() = null

    /** Nome da pasta para mostrar na tela. */
    fun folderName(dir: File): String = dir.path

    /** Mostra o arquivo ou a pasta no gerenciador de arquivos, ou abre o documento. */
    fun openExternal(f: File)
}

/** Conteúdo lido da área de transferência. */
sealed interface ClipContent {
    data object Empty : ClipContent
    data object NoImage : ClipContent
    class Picture(val image: Image) : ClipContent
    class Files(val files: List<File>) : ClipContent
}

/** Formas do ponteiro do mouse (mesmos números do Java). No Android não aparecem. */
object Cursor {
    const val DEFAULT_CURSOR = 0
    const val CROSSHAIR_CURSOR = 1
    const val TEXT_CURSOR = 2
    const val NE_RESIZE_CURSOR = 7
    const val N_RESIZE_CURSOR = 8
    const val SE_RESIZE_CURSOR = 5
    const val E_RESIZE_CURSOR = 11
    const val HAND_CURSOR = 12
    const val MOVE_CURSOR = 13
}

fun resourceImage(name: String): ImageBitmap =
    Image.makeFromEncoded(Editor::class.java.getResourceAsStream("/$name")!!.use { it.readBytes() }).use { it.toBitmap() }

private val logo: ImageBitmap by lazy { resourceImage("dionisio.png") }

/** Enquadramento fechado no prisma, para tamanhos pequenos. */
private val smallLogo: ImageBitmap by lazy { resourceImage("dionisio-pequeno.png") }

@Composable
fun Logo(size: Dp) = Image(if (size < 40.dp) smallLogo else logo, "Dionisio", Modifier.size(size), filterQuality = FilterQuality.High)

class Preset(val label: String, val w: Int, val h: Int, val about: String, val dpi: Float = 96f)

val presets = listOf(
    Preset("Tela em branco", 1280, 720, "1280 × 720"),
    Preset("Full HD", 1920, 1080, "1920 × 1080"),
    Preset("4K", 3840, 2160, "3840 × 2160"),
    Preset("Quadrado", 1080, 1080, "1080 × 1080"),
    Preset("Vertical", 1080, 1920, "1080 × 1920"),
    Preset("Folha A4", 2480, 3508, "300 dpi", 300f),
)

/** Impede que cliques e rolagem cheguem ao que está embaixo. */
fun Modifier.blockInput(onClick: () -> Unit = {}) = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent()
            if (e.type == PointerEventType.Press && e.changes.none { it.isConsumed }) onClick()
            e.changes.forEach { it.consume() }
        }
    }
}

/** RGB (0xRRGGBB) para matiz, saturação e brilho entre 0 e 1. */
fun rgbToHsv(r: Int, g: Int, b: Int): FloatArray {
    val mx = max(r, max(g, b))
    val mn = min(r, min(g, b))
    val v = mx / 255f
    val s = if (mx != 0) (mx - mn).toFloat() / mx else 0f
    if (s == 0f) return floatArrayOf(0f, 0f, v)
    val rc = (mx - r).toFloat() / (mx - mn)
    val gc = (mx - g).toFloat() / (mx - mn)
    val bc = (mx - b).toFloat() / (mx - mn)
    var h = when (mx) {
        r -> bc - gc
        g -> 2f + rc - bc
        else -> 4f + gc - rc
    } / 6f
    if (h < 0) h += 1f
    return floatArrayOf(h, s, v)
}

/** Matiz, saturação e brilho para ARGB opaco, como java.awt.Color.HSBtoRGB. */
fun hsvToRgb(hue: Float, saturation: Float, brightness: Float): Int {
    var r = 0
    var g = 0
    var b = 0
    if (saturation == 0f) {
        r = (brightness * 255f + 0.5f).toInt(); g = r; b = r
    } else {
        val h = (hue - floor(hue)) * 6f
        val f = h - floor(h)
        val p = brightness * (1f - saturation)
        val q = brightness * (1f - saturation * f)
        val t = brightness * (1f - saturation * (1f - f))
        fun c(x: Float) = (x * 255f + 0.5f).toInt()
        when (h.toInt()) {
            0 -> { r = c(brightness); g = c(t); b = c(p) }
            1 -> { r = c(q); g = c(brightness); b = c(p) }
            2 -> { r = c(p); g = c(brightness); b = c(t) }
            3 -> { r = c(p); g = c(q); b = c(brightness) }
            4 -> { r = c(t); g = c(p); b = c(brightness) }
            5 -> { r = c(brightness); g = c(p); b = c(q) }
        }
    }
    return (0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
}

/** Tipos de captura de tela (Windows). */
enum class CaptureKind(val label: String, val about: String) {
    PART("Uma parte ou uma janela", "Arraste para marcar um pedaço da tela, ou clique numa janela"),
    SCREEN("A tela inteira", "Copia tudo o que aparece no monitor"),
    SCROLL("Uma página que rola", "Desce a página sozinho e junta tudo numa imagem comprida"),
}
