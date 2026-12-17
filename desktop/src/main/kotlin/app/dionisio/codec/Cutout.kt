package app.dionisio.codec

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import app.dionisio.engine.Depth
import app.dionisio.engine.SMOOTH
import app.dionisio.engine.Tiles
import app.dionisio.engine.imageFromArgb
import app.dionisio.engine.irect
import app.dionisio.engine.readArgb
import java.io.File
import java.nio.FloatBuffer
import java.util.stream.IntStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect

/**
 * Remove o fundo reconhecendo a pessoa ou o objeto principal, com um modelo de IA que roda neste
 * computador (ONNX Runtime). A foto não vai para a internet.
 */
object Cutout {
    private val home get() = File(Codecs.root, "ia")
    private val model get() = File(home, "recorte.onnx")
    val available: Boolean get() = model.isFile

    /** Lado da imagem que o modelo enxerga. */
    private const val SIDE = 1024

    /** Transparência de cada pixel, de 0 (fundo) a 1 (assunto), no tamanho do modelo. */
    private fun look(img: Image): FloatArray {
        // Os arquivos do motor ficam na pasta do app: nada é extraído para a pasta temporária.
        if (System.getProperty("onnxruntime.native.path") == null) System.setProperty("onnxruntime.native.path", home.absolutePath)
        val px = Depth.EIGHT.surface(SIDE, SIDE).use { s ->
            s.canvas.clear(0xFFFFFFFF.toInt())
            s.canvas.drawImageRect(img, Rect.makeWH(img.width.toFloat(), img.height.toFloat()), Rect.makeWH(SIDE.toFloat(), SIDE.toFloat()), SMOOTH, Paint(), true)
            s.makeImageSnapshot().use { it.readArgb() }
        }
        val n = SIDE * SIDE
        val data = FloatArray(n * 3)
        for (i in 0 until n) {
            data[i] = (px[i] shr 16 and 255) / 255f - 0.5f
            data[n + i] = (px[i] shr 8 and 255) / 255f - 0.5f
            data[2 * n + i] = (px[i] and 255) / 255f - 0.5f
        }
        val env = OrtEnvironment.getEnvironment()
        // O modelo ocupa centenas de MB na memória: abre, usa e fecha.
        return OrtSession.SessionOptions().use { o ->
            o.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 8))
            env.createSession(model.absolutePath, o).use { session ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(data), longArrayOf(1, 3, SIDE.toLong(), SIDE.toLong())).use { input ->
                    session.run(mapOf(session.inputNames.first() to input)).use { r ->
                        val out = FloatArray(n)
                        (r.get(0) as OnnxTensor).floatBuffer.get(out)
                        out
                    }
                }
            }
        }
    }

    /** Devolve a camada sem o fundo, ou null quando nenhum assunto se destaca. */
    fun remove(tiles: Tiles): Tiles? {
        val w = tiles.width
        val h = tiles.height
        val mask = try {
            tiles.toImage().use { look(it) }
        } catch (e: LinkageError) {
            throw CodecException("Falta no Windows o Visual C++ da Microsoft, que a IA usa. Instale por aka.ms/vs/17/release/vc_redist.x64.exe e abra o Dionisio de novo. Enquanto isso, use Remover fundo de cor lisa.", e)
        }
        val top = mask.max()
        val low = mask.min()
        if (top < 0.5f) return null
        for (i in mask.indices) mask[i] = (mask[i] - low) / (top - low)
        dropGhosts(mask)
        if (Thread.interrupted()) throw InterruptedException()
        val px = tiles.toImage().use { it.readArgb() }
        val alpha = ByteArray(w * h)
        IntStream.range(0, h).parallel().forEach { y ->
            val fy = ((y + 0.5f) * SIDE / h - 0.5f).coerceIn(0f, SIDE - 1.001f)
            val y0 = fy.toInt()
            val v = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) * SIDE / w - 0.5f).coerceIn(0f, SIDE - 1.001f)
                val x0 = fx.toInt()
                val u = fx - x0
                val i = y0 * SIDE + x0
                val a = (mask[i] * (1 - u) + mask[i + 1] * u) * (1 - v) + (mask[i + SIDE] * (1 - u) + mask[i + SIDE + 1] * u) * v
                // Restos quase invisíveis de fundo somem; o quase opaco fica opaco.
                alpha[y * w + x] = (((a - 0.04f) / 0.92f).coerceIn(0f, 1f) * 255).roundToInt().toByte()
            }
        }
        if (alpha.none { it.toInt() and 255 > 127 }) return null
        return imageFromArgb(w, h, clean(px, alpha, w, h)).use { Tiles.of(it, tiles.depth) }
    }

    /** Some com manchas fracas e soltas: partes do fundo sobre as quais o modelo ficou em dúvida. */
    private fun dropGhosts(mask: FloatArray) {
        val seen = BooleanArray(mask.size)
        val stack = IntArray(mask.size)
        for (start in mask.indices) {
            if (seen[start] || mask[start] < 0.03f) continue
            var top = 0
            var best = 0f
            stack[top++] = start
            seen[start] = true
            val blob = ArrayList<Int>()
            while (top > 0) {
                val i = stack[--top]
                blob += i
                best = max(best, mask[i])
                fun go(j: Int) {
                    if (!seen[j] && mask[j] >= 0.03f) {
                        seen[j] = true
                        stack[top++] = j
                    }
                }
                val x = i % SIDE
                if (x > 0) go(i - 1)
                if (x < SIDE - 1) go(i + 1)
                if (i >= SIDE) go(i - SIDE)
                if (i < mask.size - SIDE) go(i + SIDE)
            }
            if (best < 0.6f || blob.size < 12) blob.forEach { mask[it] = 0f }
        }
    }

    /**
     * Na borda, cada pixel mistura assunto e fundo. Troca a mistura pela cor do assunto logo ao lado,
     * para o recorte não carregar um contorno da cor do fundo antigo.
     */
    private fun clean(px: IntArray, alpha: ByteArray, w: Int, h: Int): IntArray {
        val out = IntArray(px.size)
        val reach = max(2, max(w, h) / 220)
        val step = max(1, reach / 5)
        IntStream.range(0, h).parallel().forEach { y ->
            for (x in 0 until w) {
                val i = y * w + x
                val a = alpha[i].toInt() and 255
                if (a == 0) continue
                if (a == 255) {
                    out[i] = px[i]
                    continue
                }
                var fr = 0f
                var fg = 0f
                var fb = 0f
                var fn = 1e-4f
                var br = 0f
                var bg = 0f
                var bb = 0f
                var bn = 1e-4f
                var yy = max(0, y - reach)
                while (yy <= min(h - 1, y + reach)) {
                    var xx = max(0, x - reach)
                    while (xx <= min(w - 1, x + reach)) {
                        val j = yy * w + xx
                        val c = px[j]
                        val k = (alpha[j].toInt() and 255) / 255f
                        val near = 1f / (1 + (xx - x) * (xx - x) + (yy - y) * (yy - y))
                        val f = k * k * k * near
                        val b = (1 - k) * (1 - k) * (1 - k) * near
                        fr += (c shr 16 and 255) * f
                        fg += (c shr 8 and 255) * f
                        fb += (c and 255) * f
                        fn += f
                        br += (c shr 16 and 255) * b
                        bg += (c shr 8 and 255) * b
                        bb += (c and 255) * b
                        bn += b
                        xx += step
                    }
                    yy += step
                }
                val k = a / 255f
                // Cor do assunto que, misturada ao fundo vizinho, dá o pixel da foto.
                fun solve(v: Int, f: Float, b: Float) = (f + k * (v - k * f - (1 - k) * b)).roundToInt().coerceIn(0, 255)
                val was = px[i] ushr 24
                out[i] = (a * was / 255 shl 24) or (solve(px[i] shr 16 and 255, fr / fn, br / bn) shl 16) or (solve(px[i] shr 8 and 255, fg / fn, bg / bn) shl 8) or solve(px[i] and 255, fb / fn, bb / bn)
            }
        }
        return out
    }
}
