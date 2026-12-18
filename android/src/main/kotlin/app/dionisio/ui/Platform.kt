package app.dionisio.ui

import android.app.WallpaperManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextPainter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.dionisio.android.AppContext
import app.dionisio.codec.Codecs
import app.dionisio.codec.Vault
import app.dionisio.docs.DocExport
import app.dionisio.docs.DocFormat
import app.dionisio.docs.DocOptions
import app.dionisio.docs.PageSetup
import app.dionisio.docs.Orientation
import app.dionisio.docs.Paper
import java.io.File
import kotlin.math.roundToInt
import java.io.FileOutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Surface

/** Android: toque. */
const val TOUCH = true

const val DEFAULT_FONT = "sans-serif"
const val SERIF_FONT = "serif"
const val UNDO_TIP = "Toque em Desfazer"
const val RELEASE_TIP = "tire o dedo"
const val CLONE_TIP = "Toque em Marcar origem e depois no lugar de onde copiar"
const val OCR_DEFAULT_LANGUAGE = "Alfabeto latino (português, inglês, espanhol…)"
const val OCR_NOTE = "O reconhecimento roda no próprio celular, sem internet. A imagem não sai do aparelho."
const val INSTALL_NOTE = "O Android pede a sua confirmação para instalar"
const val ABOUT_APP = "Editor de imagens para Android: as ferramentas do Paint com camadas, 16 bits por canal, JPEG XL, AVIF e HEIC, além de PDF e Word. Grátis, de código aberto, sem conta e sem anúncios. As imagens não saem do seu celular."
const val ABOUT_STACK = "Kotlin + Compose · Skia, libjxl, libavif, ML Kit"

val licenses = listOf(
    License("Skia e Skiko", "BSD e Apache 2.0", "pintura e filtros", "https://skia.org/"),
    License("Jetpack Compose e Kotlin", "Apache 2.0", "interface", "https://developer.android.com/jetpack/compose"),
    License("jxl-coder e libjxl", "Apache 2.0 e BSD de 3 cláusulas", "JPEG XL", "https://github.com/awxkee/jxl-coder"),
    License("avif-coder, libavif, libheif e dav1d", "Apache 2.0, BSD e LGPL", "AVIF e HEIC", "https://github.com/awxkee/avif-coder"),
    License("ONNX Runtime 1.32", "MIT", "motor da IA que remove o fundo, sem internet", "https://github.com/microsoft/onnxruntime"),
    License("IS-Net (DIS)", "Apache 2.0", "modelo que reconhece pessoas e objetos, na versão do projeto rembg", "https://github.com/xuebinqin/DIS"),
    License("ML Kit Text Recognition", "Termos do ML Kit (Google)", "leitura de texto nas imagens, no aparelho", "https://developers.google.com/ml-kit/terms"),
)

/** Famílias genéricas do Android: os nomes que o sistema sempre reconhece. */
private val families = linkedMapOf(
    "sans-serif" to "Sem serifa",
    "sans-serif-medium" to "Sem serifa média",
    "sans-serif-light" to "Sem serifa leve",
    "sans-serif-condensed" to "Sem serifa estreita",
    "serif" to "Com serifa",
    "monospace" to "Monoespaçada",
    "serif-monospace" to "Máquina de escrever",
    "casual" to "Casual",
    "cursive" to "Cursiva",
    "sans-serif-smallcaps" to "Versaletes",
)

fun systemFamily(name: String): FontFamily = when (name) {
    "sans-serif" -> FontFamily.SansSerif
    "serif" -> FontFamily.Serif
    "monospace" -> FontFamily.Monospace
    "cursive" -> FontFamily.Cursive
    else -> FontFamily(Typeface.create(name, Typeface.NORMAL))
}

fun fontFamilies(): List<String> = families.keys.toList()

fun Image.toBitmap(): ImageBitmap = Codecs.toBitmap(this).asImageBitmap()

/**
 * No Android a tela não é do Skia: desenha numa superfície do Skia do tamanho da área e copia o
 * resultado para um Bitmap do Android. Cada área de desenho tem a sua folha: o Android só lê o
 * Bitmap depois que todas terminaram, e numa folha dividida a última apagaria as outras.
 */
class SkiaSheet {
    private var surface: Surface? = null
    private var bitmap: android.graphics.Bitmap? = null
    private val pixels = org.jetbrains.skia.Bitmap()

    fun draw(scope: DrawScope, block: (org.jetbrains.skia.Canvas) -> Unit) {
        val w = scope.size.width.toInt()
        val h = scope.size.height.toInt()
        if (w <= 0 || h <= 0) return
        if (surface?.width != w || surface?.height != h) {
            surface?.close()
            val info = ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB)
            surface = Surface.makeRaster(info)
            // O Bitmap anterior pode estar no quadro que a tela ainda mostra: fica para o coletor.
            bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            pixels.allocPixels(info)
        }
        val s = surface!!
        s.canvas.clear(0)
        s.canvas.save()
        block(s.canvas)
        s.canvas.restore()
        s.readPixels(pixels, 0, 0)
        val px = pixels.peekPixels() ?: return
        bitmap!!.copyPixelsFromBuffer(org.jetbrains.skia.impl.BufferUtil.getByteBufferFromPointer(px.addr, w * h * 4))
        scope.drawContext.canvas.nativeCanvas.drawBitmap(bitmap!!, 0f, 0f, null)
    }

    fun close() {
        surface?.close()
        surface = null
        bitmap = null
        pixels.close()
    }
}

@Composable
fun rememberSkiaSheet(): SkiaSheet {
    val sheet = remember { SkiaSheet() }
    DisposableEffect(sheet) { onDispose { sheet.close() } }
    return sheet
}

fun DrawScope.drawSkia(sheet: SkiaSheet, block: (org.jetbrains.skia.Canvas) -> Unit) = sheet.draw(this, block)

/** Texto diagramado pelo Compose, pintado num Bitmap e colado na imagem do motor. */
fun paintText(c: org.jetbrains.skia.Canvas, layout: TextLayoutResult) {
    val w = layout.size.width.coerceAtLeast(1)
    val h = layout.size.height.coerceAtLeast(1)
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    try {
        TextPainter.paint(androidx.compose.ui.graphics.Canvas(bmp.asImageBitmap()), layout)
        val bytes = java.nio.ByteBuffer.allocate(bmp.byteCount)
        bmp.copyPixelsToBuffer(bytes)
        Image.makeRaster(ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB), bytes.array(), w * 4).use { c.drawImage(it, 0f, 0f) }
    } finally {
        bmp.recycle()
    }
}

/** No toque não há ponteiro para trocar. */
@Suppress("UNUSED_PARAMETER")
fun Modifier.cursorIcon(id: Int): Modifier = this

// ---- Arquivos

fun platformHost(ed: Editor): Host = AndroidHost(ed)

class AndroidHost(private val ed: Editor) : Host {
    private val activity get() = AppContext.activity ?: error("Sem tela aberta")

    /** Copia em segundo plano e entrega na linha da interface. */
    private fun <T> offMain(work: () -> T, done: (T) -> Unit) {
        Thread {
            val r = runCatching(work)
            AppContext.onMain { r.onSuccess(done).onFailure { ed.fail("Não foi possível ler o arquivo", it) } }
        }.start()
    }

    override fun pickImages(title: String, multiple: Boolean, done: (List<File>) -> Unit) {
        GalleryState.request = GalleryState.Request(title, multiple, files = {
            activity.pickOpen(multiple) { uris -> if (uris.isNotEmpty()) offMain({ uris.map { Vault.open(it) } }, done) }
        }) { uris -> offMain({ uris.map { Vault.open(it, persist = false) } }, done) }
    }

    override fun pickSave(title: String, name: String, ext: String, done: (File) -> Unit) {
        activity.pickCreate("$name.$ext", Vault.mime(ext)) { uri -> uri?.let { done(Vault.target(it, "$name.$ext")) } }
    }

    override fun pickFolder(title: String, initial: File?, done: (File) -> Unit) {
        activity.pickTree { uri -> uri?.let { done(Vault.folder(it)) } }
    }

    override val batchFolder: File get() = Vault.downloads

    override fun folderName(dir: File): String = Vault.folderName(dir)

    override fun openExternal(f: File) {
        val ctx = activity
        if (f.isDirectory || Vault.isFolder(f)) return ed.toast("Os arquivos estão na pasta escolhida")
        val uri = Vault.uriOf(f) ?: runCatching { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f) }.getOrNull() ?: return
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, Vault.mime(f.extension)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { ctx.startActivity(Intent.createChooser(i, f.name)) }.onFailure { ed.toast("Nenhum aplicativo abre ${f.extension.uppercase()} neste aparelho") }
    }
}

// ---- Área de transferência

object Clip {
    private val manager get() = AppContext.app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    /** Cópia sem perda dentro do Dionisio, válida enquanto a área de transferência for esta. */
    private var internal: Pair<ClipData, Image>? = null

    fun putImage(img: Image) {
        val dir = File(AppContext.app.cacheDir, "compartilhar").apply { mkdirs() }
        val f = File(dir, "copia-${System.currentTimeMillis()}.png")
        dir.listFiles()?.filter { it.name.startsWith("copia-") }?.forEach { it.delete() }
        f.writeBytes(img.encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes)
        val uri = FileProvider.getUriForFile(AppContext.app, AppContext.app.packageName + ".files", f)
        val clip = ClipData.newUri(AppContext.app.contentResolver, "Imagem do Dionisio", uri)
        manager.setPrimaryClip(clip)
        internal = clip to img
    }

    fun putText(s: String) = manager.setPrimaryClip(ClipData.newPlainText("Texto", s))

    fun read(): ClipContent {
        val clip = manager.primaryClip ?: return ClipContent.Empty
        internal?.takeIf { it.first.description.label == clip.description.label && it.first.getItemAt(0).uri == clip.getItemAt(0)?.uri }?.let { return ClipContent.Picture(it.second) }
        for (i in 0 until clip.itemCount) {
            val uri = clip.getItemAt(i).uri ?: continue
            val img = runCatching {
                AppContext.app.contentResolver.openInputStream(uri)!!.use { Image.makeFromEncoded(it.readBytes()) }
            }.getOrNull()
            if (img != null) return ClipContent.Picture(img)
        }
        return ClipContent.NoImage
    }
}

/** Câmera no lugar do scanner, e papel de parede do Android. */
object Device {
    /** Abre a câmera e espera a foto. Chamado fora da linha da interface. */
    fun scan(target: File): Boolean {
        val act = AppContext.activity ?: return false
        val dir = File(AppContext.app.cacheDir, "camera").apply { mkdirs() }
        val shot = File(dir, "foto.jpg").apply { delete() }
        val uri = FileProvider.getUriForFile(act, act.packageName + ".files", shot)
        val result = CompletableFuture<Boolean>()
        AppContext.onMain { act.takePhoto(uri) { result.complete(it) } }
        val ok = runCatching { result.get(30, TimeUnit.MINUTES) }.getOrDefault(false)
        if (!ok || !shot.isFile || shot.length() == 0L) return false
        // A câmera grava JPEG com a orientação no EXIF; o Codecs já endireita ao abrir.
        shot.copyTo(File(target.parentFile, target.nameWithoutExtension + ".jpg"), overwrite = true)
        val doc = Codecs.open(shot).document
        Codecs.save(doc.state, doc.depth, doc.dpi, target, app.dionisio.codec.ImageFormat.PNG, app.dionisio.codec.SaveOptions())
        return true
    }

    @Suppress("UNUSED_PARAMETER")
    fun setWallpaper(image: File, style: String) {
        image.inputStream().use { WallpaperManager.getInstance(AppContext.app).setStream(it) }
    }
}

// ---- Janelas do Android

@Composable
fun PlatformSheet(ed: Editor, d: Dialog) {
    when (d) {
        Dialog.Print -> ed.tab?.let { PrintSheet(ed, it) }
        else -> ed.dialog = null
    }
}

@Composable
fun PlatformPreferences(ed: Editor) {
    var check by remember { mutableStateOf(ed.settings.flag("atualizar", true)) }
    SectionTitle("Android")
    Toggle("Procurar atualização ao abrir", check, Modifier.fillMaxWidth(), "Consulta a última versão publicada no GitHub") { check = it; ed.settings["atualizar"] = "$it" }
}

/** Monta o PDF e entrega ao serviço de impressão do Android, que mostra impressoras e opções. */
@Composable
private fun PrintSheet(ed: Editor, t: Tab) {
    var setup by remember { mutableStateOf(PageSetup()) }
    var all by remember { mutableStateOf(false) }
    val tabs = if (all) ed.tabs.toList() else listOf(t)
    Sheet("Imprimir", 860.dp, { ed.dialog = null }, scroll = false, buttons = {
        Cancel(ed)
        Primary(ed, "Imprimir") {
            ed.dialog = null
            val name = ed.baseName(t)
            val pdf = File(File(AppContext.app.cacheDir, "compartilhar").apply { mkdirs() }, "impressao.pdf")
            ed.busy("Preparando as páginas…", "Impressão", { DocExport.export(tabs.map { it.doc }, pdf, DocOptions(DocFormat.PDF, setup, title = name)) }) {
                // O papel e a orientação escolhidos aqui já vêm marcados na tela do Android.
                val wide = when (setup.orientation) {
                    Orientation.LANDSCAPE -> true
                    Orientation.PORTRAIT -> false
                    Orientation.AUTO -> t.state.width > t.state.height
                }
                print(name, pdf, mediaOf(setup.paper)?.let { if (wide) it.asLandscape() else it.asPortrait() })
            }
        }
    }) {
        SplitPane(430.dp, 1.1f, { PagesPreview(tabs, setup, false, false, it) }) { left ->
            Column(left.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text("A impressora, as cópias e as cores são escolhidas na tela seguinte, do Android.", color = pal.soft)
                WhichImages(ed, all) { all = it }
                SetupFields(setup, Paper.entries.filter { it != Paper.IMAGE }) { setup = it }
            }
        }
    }
}

private fun mediaOf(p: Paper): PrintAttributes.MediaSize? = when (p) {
    Paper.A4 -> PrintAttributes.MediaSize.ISO_A4
    Paper.A3 -> PrintAttributes.MediaSize.ISO_A3
    Paper.A5 -> PrintAttributes.MediaSize.ISO_A5
    Paper.LETTER -> PrintAttributes.MediaSize.NA_LETTER
    Paper.LEGAL -> PrintAttributes.MediaSize.NA_LEGAL
    Paper.IMAGE -> null
    else -> PrintAttributes.MediaSize("dionisio_${p.name.lowercase()}", p.label, (p.w / 25.4f * 1000).roundToInt(), (p.h / 25.4f * 1000).roundToInt())
}

private fun print(name: String, pdf: File, media: PrintAttributes.MediaSize?) {
    val act = AppContext.activity ?: return
    val pm = act.getSystemService(Context.PRINT_SERVICE) as PrintManager
    val attrs = PrintAttributes.Builder().apply { if (media != null) setMediaSize(media) }.build()
    pm.print("Dionisio - $name", object : PrintDocumentAdapter() {
        override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal, cb: LayoutResultCallback, extras: Bundle?) {
            if (cancel.isCanceled) return cb.onLayoutCancelled()
            cb.onLayoutFinished(PrintDocumentInfo.Builder("$name.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), old != new)
        }

        override fun onWrite(pages: Array<out PageRange>, dest: ParcelFileDescriptor, cancel: CancellationSignal, cb: WriteResultCallback) {
            runCatching { pdf.inputStream().use { input -> FileOutputStream(dest.fileDescriptor).use { input.copyTo(it) } } }
                .onSuccess { cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                .onFailure { cb.onWriteFailed(it.message) }
        }
    }, attrs)
}
