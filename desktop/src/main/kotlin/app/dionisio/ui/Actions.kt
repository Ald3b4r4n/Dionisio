package app.dionisio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.text.TextPainter
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.dionisio.codec.Codecs
import app.dionisio.codec.Cutout
import app.dionisio.codec.ImageFormat
import app.dionisio.codec.SaveOptions
import app.dionisio.codec.WinBridge
import app.dionisio.engine.Adjust
import app.dionisio.engine.Box
import app.dionisio.engine.Boxed
import app.dionisio.engine.Depth
import app.dionisio.engine.DocState
import app.dionisio.engine.Document
import app.dionisio.engine.Effect
import app.dionisio.engine.Filters
import app.dionisio.engine.Floating
import app.dionisio.engine.Flood
import app.dionisio.engine.Geometry
import app.dionisio.engine.Heal
import app.dionisio.engine.ImageObject
import app.dionisio.engine.Layer
import app.dionisio.engine.LayerBlend
import app.dionisio.engine.Look
import app.dionisio.engine.Memory
import app.dionisio.engine.Resample
import app.dionisio.engine.StepObject
import app.dionisio.engine.TextBlock
import app.dionisio.engine.Tiles
import app.dionisio.engine.Tune
import app.dionisio.engine.drawColor
import app.dionisio.engine.imageFromArgb
import app.dionisio.engine.irect
import app.dionisio.engine.linearGradient
import app.dionisio.engine.readArgb
import app.dionisio.engine.roundOut
import app.dionisio.support.Paths
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color4f
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.IPoint
import org.jetbrains.skia.IRect
import org.jetbrains.skia.Image
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathOp
import org.jetbrains.skia.Point
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Shader

private const val OPAQUE = 0xFF000000.toInt()

/** Operações sobre a imagem da aba atual. */
class Actions(private val ed: Editor) {
    private val tab get() = ed.tab

    // ---- Objeto solto, seleção e texto

    /** Fixa na camada tudo o que ainda está solto: texto, forma, colagem, polígono. */
    private fun activate(t: Tab, i: Int) {
        if (i == t.state.active) return
        // Trocar de camada não entra no histórico nem marca o arquivo como alterado.
        val clean = !t.doc.dirty
        t.doc.preview(t.state.copy(active = i))
        if (clean) t.doc.markSaved()
        t.changed()
    }

    /** Camadas de ajuste não têm pixels: a operação passa para a camada de imagem abaixo delas. */
    private fun onPixels(t: Tab): Boolean {
        activate(t, t.state.target)
        if (t.state.layer.tune == null) return true
        ed.toast("Crie uma camada comum para pintar: esta só guarda um ajuste")
        return false
    }

    /** Prepara a camada para receber pixels, avisando quando um texto vai virar desenho. */
    fun ready(t: Tab): Boolean {
        if (!onPixels(t)) return false
        if (t.state.layer.text != null) ed.toast("Este texto virou desenho. Desfaça (Ctrl+Z) para voltar a editar as letras")
        return true
    }

    /** Antes de um desenho novo: passa para cima dos ajustes. Devolve o estado a que desfazer volta. */
    fun onTop(t: Tab): DocState {
        val from = t.state
        t.doc.preview(from.drawing(t.doc.depth))
        return from
    }

    /** Antes de mexer na foto: sai da camada de desenho quando não há desenho em [area]. */
    fun onPhoto(t: Tab, area: IRect = region(t)) = activate(t, t.state.photoAt(area))

    fun commitAll() {
        val t = tab ?: return
        cancelAdjust()
        commitText()
        if (t.polygon.isNotEmpty()) t.polygon = emptyList()
        commitFloating()
    }

    fun commitFloating() {
        val t = tab ?: return
        val f = t.floating ?: return
        val st = t.state
        val next = st.withTiles(st.layer.tiles.edit(f.bounds.roundOut()) { f.draw(it) })
        t.floating = null
        t.doc.commit(t.floatLabel, next, t.floatFrom ?: st)
        t.floatFrom = null
        t.changed()
    }

    /** Descarta o que está solto e volta ao estado anterior. Devolve false se não havia nada. */
    fun cancelFloating(): Boolean {
        val t = tab ?: return false
        when {
            t.text != null -> dropText(t)
            t.polygon.isNotEmpty() -> t.polygon = emptyList()
            t.floating != null -> {
                (t.floating as? StepObject)?.let { ed.stepNumber = it.number }
                t.floating = null
                t.floatFrom?.let { t.doc.preview(it) }
                t.floatFrom = null
            }
            else -> return false
        }
        t.changed()
        return true
    }

    fun float(t: Tab, o: Floating, label: String, from: DocState = t.state) {
        t.floating = o
        t.floatFrom = from
        t.floatLabel = label
        t.selection = null
        t.changed()
    }

    fun updateFloating(f: Floating) {
        tab?.let {
            it.floating = f
            it.changed()
        }
    }

    /** Região de trabalho: seleção, ou a imagem inteira. */
    private fun region(t: Tab): IRect = t.selection?.bounds?.roundOut()?.let { r ->
        irect(max(0, r.left), max(0, r.top), min(t.state.width, r.right), min(t.state.height, r.bottom)).takeIf { it.width > 0 && it.height > 0 }
    } ?: t.state.bounds

    private fun cut(t: Tab, r: IRect, draw: (Canvas) -> Unit): Image = t.doc.depth.surface(r.width, r.height).use { s ->
        s.canvas.translate(-r.left.toFloat(), -r.top.toFloat())
        t.selection?.let { s.canvas.clipPath(it.path, it.rect == null) }
        draw(s.canvas)
        s.makeImageSnapshot()
    }

    /** Pixels da seleção (ou de tudo): da camada ativa, ou das camadas visíveis juntas. */
    fun selectionImage(t: Tab, merged: Boolean): Image {
        val r = region(t)
        if (!merged) return cut(t, r) { t.state.layer.tiles.draw(it, visible = r) }
        return t.state.flatten(t.doc.depth, null, r).use { img -> cut(t, r) { it.drawImage(img, r.left.toFloat(), r.top.toFloat()) } }
    }

    private fun erased(t: Tab): DocState {
        val sel = t.selection
        return t.state.withTiles(t.state.layer.tiles.edit(region(t)) { c ->
            sel?.let { c.clipPath(it.path, it.rect == null) }
            if (t.state.layer.background) c.drawColor(ed.color2 or OPAQUE, BlendMode.SRC) else c.drawColor(0, BlendMode.CLEAR)
        })
    }

    /** Solta a seleção da camada para mover. [copy] deixa os pixels originais no lugar. */
    fun lift(copy: Boolean) {
        val t = tab ?: return
        if (t.selection == null) return
        onPhoto(t)
        if (!ready(t)) return
        val r = region(t)
        var img = cut(t, r) { t.state.layer.tiles.draw(it, visible = r) }
        if (ed.transparentSelection) img = withoutColor(img, ed.color2)
        val from = t.state
        if (!copy) t.doc.preview(erased(t))
        val box = Box.of(Rect(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat()))
        float(t, ImageObject(img, box), if (copy) "Duplicar seleção" else "Mover seleção", from)
    }

    private fun withoutColor(img: Image, color: Int): Image {
        val w = img.width
        val h = img.height
        val px = img.use { it.readArgb() }
        fun near(a: Int, shift: Int) = abs((a shr shift and 255) - (color shr shift and 255)) < 4
        for (i in px.indices) if (near(px[i], 16) && near(px[i], 8) && near(px[i], 0)) px[i] = 0
        return imageFromArgb(w, h, px)
    }

    fun deleteSelection() {
        val t = tab ?: return
        if (t.floating != null) {
            // O objeto some; o buraco que ele deixou continua.
            t.floating = null
            t.floatFrom?.let { t.doc.commit("Excluir", t.state, it) }
            t.floatFrom = null
        } else {
            t.selection ?: return
            onPhoto(t)
            if (!ready(t)) return
            t.doc.commit("Excluir", erased(t))
        }
        t.changed()
    }

    /** Apaga a seleção, ou a camada inteira. */
    fun clearImage() {
        val t = tab ?: return
        commitAll()
        if (!ready(t)) return
        t.doc.commit("Limpar", erased(t))
        t.changed()
    }

    fun setSelection(path: Path?, rect: Rect?, op: PathOp? = null) {
        val t = tab ?: return
        val old = t.selection
        t.selection = when {
            path == null -> if (op == null) null else old
            op == null || old == null -> Selection(path, rect)
            else -> Path.makeCombining(old.path, path, op)?.takeIf { !it.isEmpty }?.let { Selection(it, null) }
        }
        t.changed()
    }

    private fun all(t: Tab) = Rect(0f, 0f, t.state.width.toFloat(), t.state.height.toFloat())

    fun selectAll() {
        val t = tab ?: return
        commitAll()
        if (ed.tool !in listOf(Tool.SELECT, Tool.LASSO, Tool.WAND)) ed.chooseTool(Tool.SELECT)
        setSelection(Path.Rect(all(t)), all(t))
    }

    fun deselect() {
        commitAll()
        setSelection(null, null)
    }

    fun invertSelection() {
        val t = tab ?: return
        commitAll()
        val sel = t.selection ?: return selectAll()
        setSelection(Path.makeCombining(Path.Rect(all(t)), sel.path, PathOp.DIFFERENCE)?.takeIf { !it.isEmpty }, null)
    }

    /** Texto visível sob o ponto, o de cima primeiro. */
    fun textAt(t: Tab, p: Point): Int? = t.state.layers.indices.reversed().firstOrNull { i -> t.state.layers[i].let { it.visible && it.text?.contains(p.x, p.y, 4f / t.zoom) == true } }

    /** Reabre um texto já colocado, com a fonte, o tamanho e a cor dele. */
    fun editText(i: Int) {
        val t = tab ?: return
        ed.chooseTool(Tool.TEXT)
        commitAll()
        val from = t.state
        val l = from.layers.getOrNull(i) ?: return
        val b = l.text ?: return
        ed.textStyle = TextStyleOptions(b.font, b.size.roundToInt().coerceAtLeast(1), b.bold, b.italic, b.underline, b.strike, b.align, b.back != null)
        ed.color1 = b.color
        b.back?.let { ed.color2 = it }
        // A camada some enquanto a caixa de edição mostra o texto no lugar dela.
        t.transient = true
        t.doc.preview(from.withLayer(l.copy(visible = false), i))
        t.text = TextEdit(b.x, b.y, b.w, l.id, from).also {
            it.value = TextFieldValue(b.text, TextRange(b.text.length))
            it.before = textKey(it)
        }
        t.changed()
    }

    private fun textKey(e: TextEdit): Any = listOf(e.x, e.y, e.w, e.value.text, ed.textStyle, ed.color1, ed.color2.takeIf { ed.textStyle.background })

    private fun dropText(t: Tab) {
        t.text?.from?.let {
            t.doc.preview(it)
            t.transient = false
        }
        t.text = null
        t.changed()
    }

    private fun textName(s: String) = s.trim().lines().first().let { if (it.length > 26) it.take(25) + "…" else it }

    fun commitText() {
        val t = tab ?: return
        val e = t.text ?: return
        val from = e.from ?: t.state
        val i = from.layers.indexOfFirst { it.id == e.layer }
        if (e.value.text.isBlank()) {
            dropText(t)
            if (i >= 0 && from.layers.size > 1) {
                t.doc.commit("Excluir texto", from.copy(layers = from.layers.edited { it.removeAt(i) }, active = if (from.active > i) from.active - 1 else from.active.coerceAtMost(from.layers.size - 2)), from)
                t.changed()
            }
            return
        }
        if (i >= 0 && textKey(e) == e.before) return dropText(t)
        val layout = ed.measureText?.invoke(e) ?: return
        val o = ed.textStyle
        val h = layout.size.height.toFloat()
        // Margem para itálicos e acentos que passam da caixa.
        val pad = o.size * 0.5f
        val area = Rect(e.x - pad, e.y - pad, e.x + e.w + pad, e.y + h + pad).roundOut()
        val tiles = Tiles.empty(from.width, from.height, t.doc.depth).edit(area) { c ->
            c.save()
            c.translate(e.x, e.y)
            if (o.background) c.drawRect(Rect(0f, 0f, e.w, h), Paint().apply { color = ed.color2 })
            TextPainter.paint(c.asComposeCanvas(), layout)
            c.restore()
        }
        val block = TextBlock(e.x, e.y, e.w, h, e.value.text, o.font, o.size.toFloat(), o.bold, o.italic, o.underline, o.strike, o.align, ed.color1, ed.color2.takeIf { o.background })
        val next = if (i >= 0) {
            val l = from.layers[i]
            from.withLayer(l.copy(tiles = tiles, text = block, name = if (l.name == textName(l.text!!.text)) textName(block.text) else l.name), i)
        } else {
            // Acima da camada ativa e dos ajustes dela, sem tomar o lugar de camada ativa: a pintura segue na imagem.
            var at = from.active + 1
            while (at < from.layers.size && !from.layers[at].plain) at++
            from.copy(layers = from.layers.edited { it.add(at, Layer(Layer.newId(), textName(block.text), tiles, text = block)) })
        }
        t.text = null
        t.transient = false
        t.doc.commit(if (i >= 0) "Editar texto" else "Texto", next, from)
        t.changed()
    }

    // ---- Histórico

    fun undo() {
        val t = tab ?: return
        if (adjust != null) return cancelAdjust()
        if (cancelFloating()) return
        val step = t.doc.undoLabel?.removePrefix(STEP)?.toIntOrNull()
        if (t.doc.undo()) afterHistory(t)
        // A contagem volta junto com o número desfeito.
        if (step != null) ed.stepNumber = step
    }

    fun redo() {
        val t = tab ?: return
        if (t.floating != null || t.text != null || adjust != null) return
        if (t.doc.redo()) afterHistory(t)
    }

    /** Desfaz até restarem [steps] alterações. */
    fun backTo(steps: Int) {
        val t = tab ?: return
        commitAll()
        while (t.doc.history.size > steps) if (!t.doc.undo()) break
        afterHistory(t)
    }

    private fun afterHistory(t: Tab) {
        t.selection = null
        ed.frameFor(t)
        t.clampPan()
        t.changed()
    }

    // ---- Área de transferência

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

    /** Trocável nos testes, para não mexer na área de transferência da pessoa. */
    var clipboard: () -> java.awt.datatransfer.Clipboard = { Toolkit.getDefaultToolkit().systemClipboard }

    /** Cópia interna sem perda (16 bits), válida enquanto a área de transferência for nossa. */
    private var internalClip: Pair<Transferable, Image>? = null

    private fun toClipboard(img: Image) {
        val px = img.readArgb()
        val opaque = px.all { it ushr 24 == 255 }
        val b = BufferedImage(img.width, img.height, if (opaque) BufferedImage.TYPE_INT_RGB else BufferedImage.TYPE_INT_ARGB)
        b.setRGB(0, 0, img.width, img.height, px, 0, img.width)
        val clip = ImageClip(b, img.encodeToData(EncodedImageFormat.PNG, 100, 3)!!.bytes)
        clipboard().setContents(clip, null)
        internalClip = clip to img
    }

    fun copy(merged: Boolean = false) {
        val t = tab ?: return
        commitText()
        if (!merged && t.floating == null) {
            onPhoto(t)
            if (!onPixels(t)) return
        }
        val f = t.floating
        runCatching {
            val img = if (f != null && !merged) {
                val r = f.bounds.roundOut()
                t.doc.depth.surface(r.width, r.height).use { s ->
                    s.canvas.translate(-r.left.toFloat(), -r.top.toFloat())
                    f.draw(s.canvas)
                    s.makeImageSnapshot()
                }
            } else {
                commitFloating()
                selectionImage(t, merged)
            }
            toClipboard(img)
            ed.toast("Copiado")
        }.onFailure { ed.fail("Não foi possível copiar", it) }
    }

    fun cut() {
        val t = tab ?: return
        if (t.floating == null && t.selection == null) selectAll()
        copy()
        deleteSelection()
    }

    fun paste(asNew: Boolean = false) {
        val content = runCatching { clipboard().getContents(null) }.getOrNull() ?: return ed.toast("A área de transferência está vazia")
        val img = internalClip?.takeIf { it.first === content }?.second ?: runCatching {
            when {
                content.isDataFlavorSupported(PNG) -> (content.getTransferData(PNG) as InputStream).use { Image.makeFromEncoded(it.readBytes()) }
                content.isDataFlavorSupported(DataFlavor.imageFlavor) -> fromAwt(content.getTransferData(DataFlavor.imageFlavor) as java.awt.Image)
                else -> null
            }
        }.getOrNull()
        if (img != null) return place(img, asNew, "Colar")
        if (content.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
            val files = runCatching { (content.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).filterIsInstance<File>() }.getOrDefault(emptyList()).filter { it.isFile }
            if (files.isNotEmpty()) return if (asNew || tab == null) ed.open(files) else insert(files.first())
        }
        ed.toast("Não há imagem na área de transferência")
    }

    private fun fromAwt(a: java.awt.Image): Image {
        val w = a.getWidth(null)
        val h = a.getHeight(null)
        val b = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        b.createGraphics().apply { drawImage(a, 0, 0, null); dispose() }
        val px = b.getRGB(0, 0, w, h, null, 0, w)
        // Alguns programas entregam alfa zerado numa imagem opaca.
        if (px.all { it ushr 24 == 0 }) for (i in px.indices) px[i] = px[i] or OPAQUE
        return imageFromArgb(w, h, px)
    }

    /** Coloca a imagem solta sobre a atual (ampliando a tela se preciso) ou em nova aba. */
    fun place(img: Image, asNew: Boolean, label: String) {
        val t = tab
        if (t == null || asNew) {
            val opaque = img.isOpaque || img.readArgb().all { it ushr 24 == 255 }
            ed.add(Document.fromImage(img, Depth.EIGHT, Editor.UNTITLED, opaque).also { it.markDirty() })
            return
        }
        commitAll()
        ed.chooseTool(Tool.SELECT)
        if (!ready(t)) return
        val from = onTop(t)
        if (img.width > from.width || img.height > from.height) {
            t.doc.preview(Geometry.canvas(t.state, max(img.width, from.width), max(img.height, from.height), 0, 0, ed.color2 or OPAQUE))
        }
        // Canto visível da tela, para a colagem aparecer onde a pessoa está olhando.
        val p = t.toDoc(Offset(24f, 24f))
        val x = p.x.roundToInt().coerceIn(0, t.state.width - img.width)
        val y = p.y.roundToInt().coerceIn(0, t.state.height - img.height)
        float(t, ImageObject(img, Box.of(Rect.makeXYWH(x.toFloat(), y.toFloat(), img.width.toFloat(), img.height.toFloat()))), label, from)
    }

    fun insert(f: File) = ed.busy("Abrindo ${f.name}…", "Não foi possível inserir a imagem", { Codecs.open(f).document.let { it.state.flatten(it.depth) } }) { place(it, false, "Inserir imagem") }

    // ---- Geometria

    private fun geometry(label: String, refit: Boolean = true, op: (DocState) -> DocState) {
        val t = tab ?: return
        commitAll()
        val s = t.state
        ed.busy("$label…", work = { op(s) }) { next ->
            t.doc.commit(label, next, s, moved = true)
            if (s.layers.count { it.text != null } > next.layers.count { it.text != null }) ed.toast("Os textos viraram desenho com esta mudança. Ctrl+Z volta a deixá-los editáveis")
            t.selection = null
            ed.frameFor(t)
            if (refit) t.fit() else t.clampPan()
            t.changed()
            Memory.hint()
        }
    }

    fun resize(w: Int, h: Int, q: Resample) = geometry("Redimensionar") { Geometry.resize(it, w, h, q) }

    fun canvasSize(w: Int, h: Int, dx: Int, dy: Int, refit: Boolean = true) {
        val fill = ed.color2 or OPAQUE
        geometry("Tamanho da tela", refit) { Geometry.canvas(it, w, h, dx, dy, fill) }
    }

    fun transform(angle: Float, sx: Float, sy: Float) {
        val fill = ed.color2 or OPAQUE
        geometry("Girar e inclinar") { Geometry.transform(it, angle, sx, sy, fill) }
    }

    /** [turns] em quartos de volta no sentido horário. Com objeto solto, gira só o objeto. */
    fun rotate(turns: Int) {
        val f = tab?.floating
        if (f is Boxed) return updateFloating(f.withBox(f.box.copy(angle = (f.box.angle + 90f * turns + 360f) % 360f)))
        geometry(when (turns) { 1 -> "Girar à direita"; 2 -> "Girar 180°"; else -> "Girar à esquerda" }) { Geometry.rotate90(it, turns) }
    }

    fun flip(horizontal: Boolean) {
        val f = tab?.floating
        if (f is Boxed) return updateFloating(f.withBox(if (horizontal) f.box.copy(flipX = !f.box.flipX) else f.box.copy(flipY = !f.box.flipY)))
        geometry(if (horizontal) "Inverter na horizontal" else "Inverter na vertical", refit = false) { Geometry.flip(it, horizontal) }
    }

    /** Corta pela moldura da ferramenta ou pela seleção; seleção livre deixa o resto transparente. */
    fun crop() {
        val t = tab ?: return
        val r = t.crop ?: t.selection?.bounds ?: return ed.toast("Selecione uma área para cortar")
        val free = if (t.crop == null) t.selection?.takeIf { it.rect == null } else null
        if (ed.tool == Tool.CROP) ed.backToPreviousTool()
        geometry("Cortar") { s ->
            if (free == null) {
                Geometry.crop(s, irect(r.left.roundToInt(), r.top.roundToInt(), r.right.roundToInt(), r.bottom.roundToInt()))
            } else {
                val b = free.bounds.roundOut()
                Geometry.crop(
                    s.copy(layers = s.layers.map { l ->
                        l.copy(background = false, tiles = Tiles.empty(s.width, s.height, l.tiles.depth).edit(b) { c ->
                            c.clipPath(free.path, true)
                            l.tiles.draw(c)
                        })
                    }),
                    b,
                )
            }
        }
    }

    /** Deixa reta a folha marcada pelos quatro cantos, vista de frente. */
    fun straighten() {
        val t = tab ?: return
        val quad = t.quad ?: return
        if (!Geometry.isSheet(quad)) return ed.toast("Os cantos estão cruzados: coloque um em cada canto da folha")
        var (w, h) = Geometry.sheetSize(quad, t.state.width, t.state.height)
        ed.sheetRatio?.let { r -> if (w >= h * r) h = max(1, (w / r).roundToInt()) else w = max(1, (h * r).roundToInt()) }
        ed.backToPreviousTool()
        geometry("Endireitar documento") { Geometry.straighten(it, quad, w, h) }
    }

    /** Some com o que foi coberto por [path] e refaz o fundo com o que há em volta. [width] null = o interior dele. */
    fun removeObject(path: Path, width: Float?) {
        val t = tab ?: return
        val s = t.state
        val sel = t.selection
        val r = width ?: 0f
        val bounds = path.bounds.let { Rect(it.left - r, it.top - r, it.right + r, it.bottom + r) }.roundOut()
        ed.busy("Apagando o objeto…", work = {
            Heal.remove(s.layer.tiles, bounds) { c ->
                if (width != null) sel?.let { c.clipPath(it.path, it.rect == null) }
                c.drawPath(path, Paint().apply {
                    isAntiAlias = true
                    color = 0xFFFFFFFF.toInt()
                    if (width != null) {
                        mode = PaintMode.STROKE
                        strokeWidth = width
                        strokeCap = PaintStrokeCap.ROUND
                        strokeJoin = PaintStrokeJoin.ROUND
                    }
                })
            }
        }) { tiles ->
            if (tiles == null) ed.toast("Não sobrou imagem em volta para refazer o fundo. Pinte uma área menor") else t.doc.commit("Apagar objeto", s.withTiles(tiles), s)
            t.changed()
        }
    }

    /** Pelo menu: apaga o que está selecionado ou entrega a ferramenta para pintar. */
    fun removeObjectMenu() {
        val t = tab ?: return
        commitAll()
        val sel = t.selection
        if (sel != null) {
            onPhoto(t)
            if (!ready(t)) return
            t.selection = null
            return removeObject(sel.path, null)
        }
        ed.retouch = Retouch.REMOVE
        ed.chooseTool(Tool.RETOUCH)
        ed.toast("Pinte por cima do que deve sumir e solte o botão")
    }

    fun convertDepth(depth: Depth) {
        val t = tab ?: return
        if (depth == t.doc.depth) return
        commitAll()
        val s = t.state
        ed.busy("Convertendo…", work = { s.copy(layers = s.layers.map { l -> l.copy(tiles = l.tiles.toImage().use { Tiles.of(it, depth) }) }) }) { next ->
            val i = ed.tabs.indexOf(t)
            if (i < 0) return@busy
            ed.dropRecovery(t)
            ed.tabs[i] = Tab(Document(next, depth, t.doc.title, t.doc.dpi).also {
                it.fileRef = t.doc.fileRef
                it.markDirty()
            })
            ed.toast("Documento em ${depth.label}; o histórico recomeça daqui")
        }
    }

    // ---- Preenchimento, varinha, conta-gotas e degradê

    private fun pixelAt(t: Tab, p: Point): IPoint? =
        if (p.x < 0 || p.y < 0 || p.x >= t.state.width || p.y >= t.state.height) null else IPoint(p.x.toInt(), p.y.toInt())

    fun fillAt(p: Point, color: Int) {
        val t = tab ?: return
        if (!ready(t)) return
        val seed = pixelAt(t, p) ?: return
        val s = t.state
        val sel = t.selection
        if (sel != null && !sel.path.contains(p.x, p.y)) return
        val a = (ed.opacity * 255).roundToInt()
        val tolerance = ed.tolerance
        val contiguous = ed.contiguous
        ed.busy("Preenchendo…", work = {
            val px = s.layer.tiles.toImage().use { it.readArgb() }
            Flood.select(px, s.width, s.height, listOf(seed), tolerance, contiguous)?.let { m ->
                Flood.paint(m, color or OPAQUE).use { img ->
                    s.withTiles(s.layer.tiles.edit(m.bounds) { c ->
                        sel?.let { c.clipPath(it.path, it.rect == null) }
                        c.drawImage(img, m.bounds.left.toFloat(), m.bounds.top.toFloat(), Paint().apply { alpha = a })
                    })
                }
            }
        }) { next ->
            if (next != null) t.doc.commit("Preencher", next, s)
            t.changed()
        }
    }

    fun wandAt(p: Point, op: PathOp?) {
        val t = tab ?: return
        val seed = pixelAt(t, p) ?: return
        val s = t.state
        val tolerance = ed.tolerance
        val contiguous = ed.contiguous
        ed.busy("Selecionando…", work = {
            val px = s.flatten(Depth.EIGHT).use { it.readArgb() }
            Flood.select(px, s.width, s.height, listOf(seed), tolerance, contiguous)?.let { Flood.outline(it) }
        }) { setSelection(it, null, op) }
    }

    fun pickColor(p: Point, second: Boolean) {
        val t = tab ?: return
        val q = pixelAt(t, p) ?: return
        val c = t.state.flatten(Depth.EIGHT, null, irect(q.x, q.y, q.x + 1, q.y + 1)).use { it.readArgb()[0] }
        if (c ushr 24 == 0) return ed.toast("Este ponto é transparente")
        if (second) ed.color2 = c or OPAQUE else ed.color1 = c or OPAQUE
    }

    fun gradient(a: Point, b: Point): (Canvas) -> Unit {
        val c1 = ed.color1
        val c2 = if (ed.gradientToTransparent) c1 and 0xFFFFFF else ed.color2
        val clip = tab?.selection
        val paint = Paint().apply {
            isDither = true
            shader = if (ed.gradientRadial) radialGradient(a, hypot(b.x - a.x, b.y - a.y), c1, c2) else linearGradient(a, b, c1, c2)
            alpha = (ed.opacity * 255).roundToInt()
        }
        return { c ->
            c.save()
            clip?.let { c.clipPath(it.path, it.rect == null) }
            c.drawPaint(paint)
            c.restore()
        }
    }

    fun commitGradient(a: Point, b: Point) {
        val t = tab ?: return
        t.overlay = null
        if (hypot(a.x - b.x, a.y - b.y) >= 1f) {
            val draw = gradient(a, b)
            val from = onTop(t)
            t.doc.commit("Degradê", t.state.withTiles(t.state.layer.tiles.edit(region(t)) { draw(it) }), from)
        }
        t.changed()
    }

    /** Recorta a pessoa ou o objeto principal com a IA embutida. */
    fun cutOut() {
        val t = tab ?: return
        if (!Cutout.available) return removeBackground()
        commitAll()
        onPhoto(t, t.state.bounds)
        if (!ready(t)) return
        val s = t.state
        ed.busy("Reconhecendo o que fica na foto…", "Não foi possível remover o fundo", { Cutout.remove(s.layer.tiles) }) { tiles ->
            if (tiles == null) return@busy ed.toast("Não reconheci uma pessoa ou um objeto em destaque nesta imagem")
            t.doc.commit("Remover fundo", s.withLayer(s.layer.painted(tiles).copy(background = false)), s)
            t.changed()
            ed.toast("Fundo removido. Faltou um pedaço? O Pincel de desfazer traz de volta")
        }
    }

    /** Remove o fundo de cor lisa, pela cor das bordas. */
    fun removeBackground() {
        val t = tab ?: return
        commitAll()
        onPhoto(t, t.state.bounds)
        if (!ready(t)) return
        val s = t.state
        val tolerance = ed.tolerance
        ed.busy("Removendo o fundo…", work = { Flood.removeBackground(s.layer.tiles, tolerance) }) { tiles ->
            if (tiles == null) return@busy ed.toast("Não encontrei um fundo de cor parecida nas bordas")
            t.doc.commit("Remover fundo de cor lisa", s.withLayer(s.layer.painted(tiles).copy(background = false)), s)
            t.changed()
            ed.toast("Fundo removido. A tolerância da varinha controla o alcance")
        }
    }

    // ---- Camadas

    private fun layers(label: String, op: (DocState) -> DocState) {
        val t = tab ?: return
        commitAll()
        t.doc.commit(label, op(t.state))
        t.changed()
    }

    private fun <T> List<T>.edited(f: (MutableList<T>) -> Unit): List<T> = toMutableList().also(f)

    fun addLayer() = layers("Nova camada") { s ->
        val n = (s.layers.mapNotNull { it.name.removePrefix("Camada ").toIntOrNull() }.maxOrNull() ?: 0) + 1
        val l = Layer(Layer.newId(), "Camada $n", Tiles.empty(s.width, s.height, s.layer.tiles.depth))
        s.copy(layers = s.layers.edited { it.add(s.active + 1, l) }, active = s.active + 1)
    }

    fun duplicateLayer() = layers("Duplicar camada") { s ->
        val l = s.layer.copy(id = Layer.newId(), name = "${s.layer.name} (cópia)", background = false)
        s.copy(layers = s.layers.edited { it.add(s.active + 1, l) }, active = s.active + 1)
    }

    fun deleteLayer() {
        if ((tab?.state?.layers?.size ?: 0) < 2) return ed.toast("A imagem precisa de pelo menos uma camada")
        layers("Excluir camada") { s -> s.copy(layers = s.layers.edited { it.removeAt(s.active) }, active = max(0, s.active - 1)) }
    }

    fun moveLayer(delta: Int) {
        val s = tab?.state ?: return
        if (s.active + delta !in s.layers.indices) return
        layers(if (delta > 0) "Subir camada" else "Descer camada") { st ->
            st.copy(layers = st.layers.edited { it.add(st.active + delta, it.removeAt(st.active)) }, active = st.active + delta)
        }
    }

    private fun merged(s: DocState, part: List<Layer>): Tiles = s.layer.tiles.depth.let { d -> s.copy(layers = part, active = 0).flatten(d).use { Tiles.of(it, d) } }

    fun mergeDown() {
        val st = tab?.state ?: return
        if (st.active == 0) return ed.toast("Não há camada abaixo")
        if (st.layers[st.active - 1].tune != null) return ed.toast("A camada de baixo só guarda um ajuste. Selecione o ajuste e mescle-o primeiro")
        layers("Mesclar camadas") { s ->
            val below = s.layers[s.active - 1]
            val m = below.painted(merged(s, listOf(below.copy(blend = LayerBlend.NORMAL), s.layer))).copy(opacity = 1f)
            s.copy(layers = s.layers.edited { it.removeAt(s.active); it[s.active - 1] = m }, active = s.active - 1)
        }
    }

    fun flatten() = layers("Achatar imagem") { s ->
        val bg = s.layers.first().background
        s.copy(layers = listOf(Layer(Layer.newId(), if (bg) "Fundo" else "Camada 1", merged(s, s.layers), background = bg)), active = 0)
    }

    fun selectLayer(i: Int) {
        val t = tab ?: return
        if (i == t.state.active) return
        commitAll()
        activate(t, i)
    }

    fun editLayer(i: Int, label: String, f: (Layer) -> Layer) = layers(label) { s -> s.withLayer(f(s.layers[i]), i) }

    fun blend(b: LayerBlend) = editLayer(tab?.state?.active ?: 0, "Modo de mistura") { it.copy(blend = b) }

    private var opacityFrom: DocState? = null

    /** Opacidade ao vivo durante o arraste; [done] grava no histórico. */
    fun layerOpacity(v: Float, done: Boolean) {
        val t = tab ?: return
        if (opacityFrom == null) {
            commitAll()
            opacityFrom = t.state
        }
        t.transient = !done
        val next = t.state.withLayer(t.state.layer.copy(opacity = v))
        if (done) {
            t.doc.commit("Opacidade da camada", next, opacityFrom!!)
            opacityFrom = null
        } else {
            t.doc.preview(next)
        }
        t.changed()
    }

    // ---- Ajustes e efeitos com prévia

    var adjust by mutableStateOf<AdjustPanel?>(null)
        private set
    private var adjustFrom: DocState? = null
    private var adjustJob: Job? = null
    private var adjustShown: DocState? = null

    fun openAdjust(p: AdjustPanel) {
        val t = tab ?: return
        commitAll()
        // O ajuste entra por baixo dos desenhos, que mantêm a cor escolhida.
        activate(t, t.state.photo)
        if (!onPixels(t)) return
        start(t, p, null)
    }

    private fun start(t: Tab, p: AdjustPanel, l: Layer?) {
        adjustFrom = t.state
        tuned = l
        t.transient = true
        adjust = p
    }

    /** Camada de ajuste reaberta no painel; null = ajuste novo. */
    var tuned: Layer? = null
        private set

    /** Ajuste novo vai para uma camada à parte, sem mudar os pixels da foto. */
    var asLayer by mutableStateOf(ed.settings.flag("ajuste.camada", true))
        private set
    val layered: Boolean get() = adjust !is AdjustPanel.Fx && (tuned != null || asLayer)
    private var fresh: Layer? = null
    private var again: (() -> Unit)? = null

    fun chooseAsLayer(v: Boolean) {
        asLayer = v
        ed.settings["ajuste.camada"] = "$v"
        again?.invoke()
    }

    /** Reabre o ajuste guardado na camada [i]. */
    fun openTune(i: Int) {
        val t = tab ?: return
        commitAll()
        val l = t.state.layers.getOrNull(i) ?: return
        start(t, if ((l.tune ?: return).look != null) AdjustPanel.Looks else AdjustPanel.Color, l)
    }

    fun removeTune() {
        val id = tuned?.id ?: return
        cancelAdjust()
        val i = tab?.state?.layers?.indexOfFirst { it.id == id } ?: return
        if (i < 0) return
        if (tab!!.state.layers.size < 2) return ed.toast("A imagem precisa de pelo menos uma camada")
        layers("Retirar ajuste") { s -> s.copy(layers = s.layers.edited { it.removeAt(i) }, active = (if (s.active >= i) s.active - 1 else s.active).coerceAtLeast(0)) }
    }

    private fun previewTune(tune: Tune?) {
        val t = tab ?: return
        val from = adjustFrom ?: return
        adjustJob?.cancel()
        val old = tuned
        val next = when {
            old != null -> from.layers.indexOfFirst { it.id == old.id }.let { i ->
                val n = (tune ?: Tune()).copy(masked = old.tune!!.masked)
                from.withLayer(old.copy(tune = n, name = if (old.name == old.tune.label) n.label else old.name), i)
            }
            tune == null -> from
            else -> {
                val base = fresh ?: run {
                    val sel = t.selection
                    val empty = Tiles.empty(from.width, from.height, t.doc.depth)
                    val mask = if (sel == null) empty else empty.edit(region(t)) { c ->
                        c.clipPath(sel.path, sel.rect == null)
                        c.drawColor(OPAQUE)
                    }
                    Layer(Layer.newId(), "", mask, tune = Tune(masked = sel != null)).also { fresh = it }
                }
                var at = from.active + 1
                while (at < from.layers.size && from.layers[at].tune != null) at++
                from.copy(layers = from.layers.edited { it.add(at, base.copy(name = tune.label, tune = tune.copy(masked = base.tune!!.masked))) })
            }
        }
        show(t, from, next)
    }

    private fun transformed(t: Tab, s: DocState, f: (Image, Depth) -> Image): DocState {
        val r = region(t)
        val sel = t.selection
        return s.layer.tiles.toImage(r).use { f(it, t.doc.depth) }.use { img ->
            s.withTiles(s.layer.tiles.edit(r) { c ->
                sel?.let { c.clipPath(it.path, it.rect == null) }
                c.drawImage(img, r.left.toFloat(), r.top.toFloat(), Paint().apply { blendMode = BlendMode.SRC })
            })
        }
    }

    /** Recalcula a prévia; pedidos novos descartam os anteriores. [f] null mostra o original. */
    fun previewAdjust(f: ((Image, Depth) -> Image)?) {
        val t = tab ?: return
        val from = adjustFrom ?: return
        val before = adjustJob
        adjustJob = ed.scope.launch {
            before?.cancel()
            before?.join()
            delay(15)
            try {
                val next = if (f == null) from else withContext(Dispatchers.Default) { transformed(t, from, f) }
                if (adjustFrom === from) show(t, from, next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                cancelAdjust()
                ed.fail("Não foi possível aplicar", e)
            }
        }
    }

    private fun show(t: Tab, from: DocState, next: DocState) {
        val old = adjustShown
        adjustShown = next
        t.doc.preview(next)
        t.changed()
        // A prévia anterior nunca mais será usada: libera já a memória nativa.
        if (old != null && old !== next && old !== from) {
            val keep = from.layer.tiles
            val tiles = old.layer.tiles
            for (i in 0 until tiles.count) tiles.tile(i)?.takeIf { it !== keep.tile(i) }?.close()
        }
    }

    fun applyAdjust(label: String) {
        val t = tab ?: return
        val from = adjustFrom ?: return
        val job = adjustJob
        ed.scope.launch {
            job?.join()
            if (adjustFrom !== from) return@launch
            if (from.layer.text != null && t.state !== from && t.state.layer.text == null) ed.toast("Este texto virou desenho. Desfaça (Ctrl+Z) para voltar a editar as letras")
            t.doc.commit(if (tuned != null) "Mudar ajuste" else label, t.state, from)
            endAdjust(t)
        }
    }

    fun cancelAdjust() {
        val t = tab ?: return
        val from = adjustFrom ?: return
        adjustJob?.cancel()
        t.doc.preview(from)
        endAdjust(t)
    }

    private fun endAdjust(t: Tab) {
        adjustFrom = null
        adjustShown = null
        adjustJob = null
        adjust = null
        tuned = null
        fresh = null
        again = null
        t.transient = false
        t.changed()
        Memory.hint()
    }

    val adjustBase: DocState? get() = adjustFrom

    fun look(l: Look, k: Float) {
        again = { look(l, k) }
        if (layered) previewTune(Tune(look = l, strength = k)) else previewAdjust { img, d -> Filters.colorize(img, d, l.matrix.mix(k)) }
    }

    fun colors(a: Adjust) {
        again = { colors(a) }
        if (layered) previewTune(if (a.isIdentity) null else Tune(a)) else previewAdjust(if (a.isIdentity) null else { img, d -> Filters.colorize(img, d, a.matrix()) })
    }

    fun effect(e: Effect, k: Float) = previewAdjust { img, d -> Filters.apply(img, e, k, d) }

    /** Operação direta de cor na camada ou na seleção. */
    private fun quickColor(label: String, f: (Image, Depth) -> Image) {
        val t = tab ?: return
        commitAll()
        onPhoto(t)
        if (!ready(t)) return
        val s = t.state
        ed.busy("$label…", work = { transformed(t, s, f) }) {
            t.doc.commit(label, it, s)
            t.changed()
        }
    }

    fun autoLevels() = quickColor("Níveis automáticos") { img, d -> Filters.colorize(img, d, Filters.autoLevels(img)) }
    fun invertColors() = quickColor("Inverter cores") { img, d -> Filters.colorize(img, d, Look.INVERT.matrix) }

    // ---- Sistema

    fun scan() = ed.busy("Aguardando o scanner…", "Digitalização", {
        val f = File.createTempFile("digitalizacao-", ".png").also { it.delete() }
        try {
            if (WinBridge.scan(f) && f.isFile) {
                Codecs.open(f).document.also {
                    it.fileRef = null
                    it.title = "Digitalização"
                    it.markDirty()
                }
            } else {
                null
            }
        } finally {
            f.delete()
        }
    }) { d -> d?.let(ed::add) }

    fun wallpaper(style: String) {
        val t = tab ?: return
        commitAll()
        val s = t.state
        ed.busy("Definindo o papel de parede…", "Papel de parede", {
            // O Windows relê o arquivo: ele precisa continuar existindo.
            val f = File(Paths.dataDir, "papel-de-parede.png")
            Codecs.save(s, t.doc.depth, t.doc.dpi, f, ImageFormat.PNG, SaveOptions())
            WinBridge.setWallpaper(f, style)
        }) { ed.toast("Papel de parede definido") }
    }

    fun copyText(s: String) {
        clipboard().setContents(StringSelection(s), null)
        ed.toast("Texto copiado")
    }

    companion object {
        /** Rótulo dos números no histórico, para a contagem voltar ao desfazer. */
        const val STEP = "Número "
        private val PNG = DataFlavor("image/png", "PNG")
    }
}

fun radialGradient(c: Point, r: Float, c1: Int, c2: Int): Shader = Shader.makeRadialGradient(
    c.x, c.y, max(1f, r),
    Gradient(Gradient.Colors(arrayOf(Color4f(c1), Color4f(c2)), null, FilterTileMode.CLAMP), Gradient.Interpolation()),
    Matrix33.IDENTITY,
)
