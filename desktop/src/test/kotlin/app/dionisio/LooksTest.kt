package app.dionisio

import app.dionisio.engine.DocState
import app.dionisio.engine.Depth
import app.dionisio.engine.Effect
import app.dionisio.engine.Filters
import app.dionisio.engine.Layer
import app.dionisio.engine.Look
import app.dionisio.engine.LookGroup
import app.dionisio.engine.Tiles
import app.dionisio.engine.Tune
import app.dionisio.engine.imageFromArgb
import app.dionisio.engine.readArgb
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Image

class LooksTest {
    /** Arco-íris com claro e escuro, metade de baixo transparente ou meio transparente. */
    private fun sample(w: Int = 96, h: Int = 64) = imageFromArgb(w, h, IntArray(w * h) { i ->
        val x = i % w
        val y = i / w
        val a = if (y < h / 2) 255 else if (x < w / 2) 0 else 128
        (a shl 24) or ((x * 255 / (w - 1)) shl 16) or ((y * 2 % h * 255 / (h - 1)) shl 8) or ((w - 1 - x) * 200 / (w - 1) + 20)
    })

    private fun worst(a: IntArray, b: IntArray, shifts: IntArray = intArrayOf(24, 16, 8, 0)): Int =
        a.indices.maxOf { i -> if (a[i] ushr 24 < 8 && b[i] ushr 24 < 8) 0 else shifts.maxOf { s -> abs((a[i] shr s and 255) - (b[i] shr s and 255)) } }

    @Test
    fun everyLookChangesColorAndKeepsTransparency() {
        val src = sample()
        val before = src.readArgb()
        for (depth in Depth.entries) for (l in Look.entries) {
            val after = Filters.look(src, depth, l).use { it.readArgb() }
            assertTrue(worst(before, after, intArrayOf(16, 8, 0)) > 12, "$l quase não muda a imagem")
            assertTrue(worst(before, after, intArrayOf(24)) <= 1, "$l mexeu na transparência")
            assertTrue(worst(before, Filters.look(src, depth, l, 0f).use { it.readArgb() }) <= 2, "$l com intensidade 0 devia ser o original")
        }
    }

    /** O filtro guardado em camada e o aplicado direto nos pixels precisam dar a mesma imagem. */
    @Test
    fun layeredAndDirectLooksMatch() {
        val src = sample()
        val photo = Layer(1, "Foto", Tiles.of(src, Depth.EIGHT))
        for (l in Look.entries) for (k in listOf(1f, 0.5f)) {
            val tune = Layer(2, l.label, Tiles.empty(src.width, src.height, Depth.EIGHT), tune = Tune(look = l, strength = k))
            val layered = DocState(src.width, src.height, listOf(photo, tune), 0).flatten(Depth.EIGHT).use { it.readArgb() }
            val direct = Filters.look(src, Depth.EIGHT, l, k).use { it.readArgb() }
            assertTrue(worst(layered, direct) <= 4, "$l a $k: camada e pixels diferem em ${worst(layered, direct)}")
        }
    }

    @Test
    fun everyEffectKeepsTransparentPixels() {
        val src = sample()
        for (e in Effect.entries.filter { it !in listOf(Effect.BLUR, Effect.PIXELATE, Effect.GLOW, Effect.SKETCH, Effect.EMBOSS, Effect.SHARPEN) }) {
            val out: Image = Filters.apply(src, e, 0.6f, Depth.EIGHT)
            assertEquals(0, out.readArgb()[96 * 60 + 5] ushr 24, "$e pintou o transparente")
        }
    }

    /** Nitidez precisa abrir a diferença entre os dois lados de uma borda, e não suavizar. */
    @Test
    fun sharpenMakesEdgesStronger() {
        val w = 40
        val src = imageFromArgb(w, w, IntArray(w * w) { i -> if (i % w < w / 2) 0xFF505050.toInt() else 0xFFB0B0B0.toInt() })
        val px = Filters.apply(src, Effect.SHARPEN, 0.4f, Depth.EIGHT).use { it.readArgb() }
        val dark = px[w * 20 + w / 2 - 1] and 255
        val light = px[w * 20 + w / 2] and 255
        assertTrue(dark < 0x50 && light > 0xB0, "borda ficou de $dark a $light")
        assertEquals(0x50, px[w * 20 + 3] and 255, "área lisa mudou")
    }

    @Test
    fun embossKeepsFlatAreasAndBorders() {
        val src = imageFromArgb(20, 20, IntArray(400) { 0xFF6080A0.toInt() })
        assertTrue(Filters.apply(src, Effect.EMBOSS, 0.5f, Depth.EIGHT).use { it.readArgb() }.all { it == 0xFF6080A0.toInt() })
    }

    @Test
    fun groupsAreFilled() = LookGroup.entries.forEach { g -> assertTrue(Look.entries.count { it.group == g } >= 4, "$g tem poucos filtros") }

    /** Folha com todos os filtros, para conferir no olho: -Ddionisio.folha=pasta -Ddionisio.foto=arquivo. */
    @Test
    fun contactSheet() {
        val dir = System.getenv("DIONISIO_FOLHA") ?: return
        val photo = Image.makeFromEncoded(java.io.File(System.getenv("DIONISIO_FOTO")).readBytes())
        val tw = 300
        val th = 200
        val small = Depth.EIGHT.surface(tw, th).use { s ->
            s.canvas.scale(tw / photo.width.toFloat(), th / photo.height.toFloat())
            s.canvas.drawImageRect(photo, org.jetbrains.skia.Rect(0f, 0f, photo.width.toFloat(), photo.height.toFloat()), org.jetbrains.skia.Rect(0f, 0f, photo.width.toFloat(), photo.height.toFloat()), app.dionisio.engine.SMOOTH, null, true)
            s.makeImageSnapshot()
        }
        val font = org.jetbrains.skia.Font(org.jetbrains.skia.FontMgr.default.matchFamilyStyle("Segoe UI", org.jetbrains.skia.FontStyle.NORMAL), 15f)
        val ink = org.jetbrains.skia.Paint().apply { color = 0xFF1F3F54.toInt() }
        fun sheet(name: String, items: List<Pair<String, Image>>) {
            val cols = 6
            val rows = (items.size + cols - 1) / cols
            Depth.EIGHT.surface(cols * (tw + 8), rows * (th + 28)).use { s ->
                s.canvas.clear(0xFFFFFFFF.toInt())
                items.forEachIndexed { i, (label, img) ->
                    val x = (i % cols) * (tw + 8f)
                    val y = (i / cols) * (th + 28f)
                    s.canvas.drawImage(img, x, y)
                    s.canvas.drawString(label, x + 4, y + th + 18, font, ink)
                }
                java.io.File(dir, name).writeBytes(s.makeImageSnapshot().encodeToData()!!.bytes)
            }
        }
        sheet("filtros.png", listOf("Original" to small) + Look.entries.map { "${it.group.label}: ${it.label}" to Filters.look(small, Depth.EIGHT, it) })
        sheet("efeitos.png", listOf("Original" to small) + Effect.entries.map { it.label to Filters.apply(small, it, it.default, Depth.EIGHT) })
    }
}
