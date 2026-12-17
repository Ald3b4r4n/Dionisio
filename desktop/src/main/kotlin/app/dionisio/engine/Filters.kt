package app.dionisio.engine

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color4f
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.ColorMatrix
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Shader

/** Matriz de cor 4×5 por linhas, com composição. Só aritmética linear: não perde os 16 bits. */
class Mx(val m: FloatArray) {
    /** Aplica this e depois [o]. */
    operator fun times(o: Mx): Mx {
        val r = FloatArray(20)
        for (row in 0..3) for (col in 0..4) {
            var s = if (col == 4) o.m[row * 5 + 4] else 0f
            for (k in 0..3) s += o.m[row * 5 + k] * m[k * 5 + col]
            r[row * 5 + col] = s
        }
        return Mx(r)
    }

    fun filter(): ColorFilter = ColorFilter.makeMatrix(
        ColorMatrix(
            m[0], m[1], m[2], m[3], m[4], m[5], m[6], m[7], m[8], m[9],
            m[10], m[11], m[12], m[13], m[14], m[15], m[16], m[17], m[18], m[19],
        ),
    )

    fun mix(t: Float): Mx = Mx(FloatArray(20) { IDENTITY.m[it] + (m[it] - IDENTITY.m[it]) * t })

    companion object {
        const val LR = 0.2126f
        const val LG = 0.7152f
        const val LB = 0.0722f
        val IDENTITY = Mx(floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))

        fun rgb(r: Float, g: Float, b: Float, off: Float = 0f) = levels(floatArrayOf(r, g, b), floatArrayOf(off, off, off))

        fun levels(gain: FloatArray, off: FloatArray) = Mx(
            floatArrayOf(gain[0], 0f, 0f, 0f, off[0], 0f, gain[1], 0f, 0f, off[1], 0f, 0f, gain[2], 0f, off[2], 0f, 0f, 0f, 1f, 0f),
        )

        fun saturation(s: Float): Mx {
            val r = LR * (1 - s)
            val g = LG * (1 - s)
            val b = LB * (1 - s)
            return Mx(floatArrayOf(r + s, g, b, 0f, 0f, r, g + s, b, 0f, 0f, r, g, b + s, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
        }

        fun hue(deg: Float): Mx {
            val a = Math.toRadians(deg.toDouble())
            val c = cos(a).toFloat()
            val s = sin(a).toFloat()
            return Mx(
                floatArrayOf(
                    LR + c * (1 - LR) - s * LR, LG - c * LG - s * LG, LB - c * LB + s * (1 - LB), 0f, 0f,
                    LR - c * LR + s * 0.143f, LG + c * (1 - LG) + s * 0.140f, LB - c * LB - s * 0.283f, 0f, 0f,
                    LR - c * LR - s * (1 - LR), LG - c * LG + s * LG, LB + c * (1 - LB) + s * LB, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
        }
    }
}

/** Ajustes de cor; cada controle vai de -100 a 100 (matiz: -180 a 180). */
data class Adjust(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val exposure: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val hue: Float = 0f,
) {
    val isIdentity get() = this == Adjust()

    fun matrix(): Mx {
        val e = 2f.pow(exposure / 100f * 1.5f)
        val t = temperature / 100f * 0.25f
        val g = tint / 100f * 0.2f
        val c = if (contrast >= 0) 1 + contrast / 100f * 1.5f else 1 + contrast / 100f * 0.9f
        val s = if (saturation >= 0) 1 + saturation / 100f * 1.5f else 1 + saturation / 100f
        return Mx.rgb(e * (1 + t), e * (1 - g), e * (1 - t)) *
            Mx.hue(hue) * Mx.saturation(s) *
            Mx.rgb(c, c, c, 0.5f * (1 - c) + brightness / 100f * 0.4f)
    }
}

private val SEPIA_MATRIX = Mx(
    floatArrayOf(.393f, .769f, .189f, 0f, 0f, .349f, .686f, .168f, 0f, 0f, .272f, .534f, .131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f),
)

enum class Look(val label: String, val matrix: Mx) {
    GRAY("Preto e branco", Mx.saturation(0f)),
    SEPIA("Sépia", SEPIA_MATRIX),
    NOIR("Noir", Mx.saturation(0f) * Mx.rgb(1.7f, 1.7f, 1.7f, -0.35f)),
    WARM("Quente", Mx.rgb(1.12f, 1.02f, 0.86f) * Mx.saturation(1.12f)),
    COOL("Frio", Mx.rgb(0.88f, 1.0f, 1.14f) * Mx.saturation(1.05f)),
    VIVID("Vívido", Mx.saturation(1.55f) * Mx.rgb(1.08f, 1.08f, 1.08f, -0.03f)),
    VINTAGE("Vintage", Mx.saturation(0.62f) * Mx.levels(floatArrayOf(0.92f, 0.86f, 0.74f), floatArrayOf(0.09f, 0.07f, 0.08f))),
    FADED("Desbotado", Mx.saturation(0.75f) * Mx.rgb(0.78f, 0.78f, 0.78f, 0.15f)),
    ICE("Gelo", Mx.saturation(0.25f) * Mx.levels(floatArrayOf(0.92f, 1.0f, 1.08f), floatArrayOf(0.03f, 0.04f, 0.06f))),
    INVERT("Negativo", Mx.rgb(-1f, -1f, -1f, 1f)),
}

/** Efeitos que dependem dos pixels vizinhos ou da posição. */
enum class Effect(val label: String, val amountLabel: String, val default: Float) {
    BLUR("Desfoque", "Raio", 0.25f),
    SHARPEN("Nitidez", "Intensidade", 0.4f),
    PIXELATE("Pixelar", "Tamanho do bloco", 0.25f),
    VIGNETTE("Vinheta", "Intensidade", 0.5f),
    GRAIN("Granulado", "Intensidade", 0.3f),
    POSTERIZE("Posterizar", "Redução de tons", 0.6f),
    SKETCH("Esboço a lápis", "Detalhe", 0.5f),
    EMBOSS("Relevo", "Profundidade", 0.4f),
}

object Filters {
    private fun render(src: Image, depth: Depth, draw: (Canvas) -> Unit): Image =
        depth.surface(src.width, src.height).use { draw(it.canvas); it.makeImageSnapshot() }

    fun colorize(src: Image, depth: Depth, m: Mx): Image =
        render(src, depth) { it.drawImage(src, 0f, 0f, Paint().apply { colorFilter = m.filter() }) }

    /** [k] de 0 a 1. O raio acompanha o tamanho da imagem para a prévia e o resultado baterem. */
    fun apply(src: Image, effect: Effect, k: Float, depth: Depth): Image {
        val w = src.width.toFloat()
        val h = src.height.toFloat()
        val ref = min(w, h)
        fun filtered(f: ImageFilter) = render(src, depth) { it.drawImage(src, 0f, 0f, Paint().apply { imageFilter = f }) }
        return when (effect) {
            Effect.BLUR -> max(0.1f, k * k * ref * 0.05f).let { filtered(ImageFilter.makeBlur(it, it, FilterTileMode.CLAMP, null, null)) }
            Effect.SHARPEN -> {
                val a = k * 2.5f
                val blur = ImageFilter.makeBlur(1.2f, 1.2f, FilterTileMode.CLAMP, null, null)
                filtered(ImageFilter.makeArithmetic(0f, -a, 1 + a, 0f, true, blur, null, null))
            }
            Effect.PIXELATE -> pixelate(src, max(2, (k * k * ref * 0.12f).roundToInt()), depth)
            Effect.VIGNETTE -> render(src, depth) { c ->
                c.drawImage(src, 0f, 0f)
                c.save()
                c.scale(w / 2, h / 2)
                c.translate(1f, 1f)
                val stops = arrayOf(Color4f(0f, 0f, 0f, 0f), Color4f(0f, 0f, 0f, 0f), Color4f(0f, 0f, 0f, min(1f, k * 1.1f)))
                val g = Gradient(Gradient.Colors(stops, floatArrayOf(0f, 0.45f, 1f), FilterTileMode.CLAMP), Gradient.Interpolation())
                c.drawPaint(Paint().apply { shader = Shader.makeRadialGradient(0f, 0f, 1.42f, g, Matrix33.IDENTITY); blendMode = BlendMode.SRC_ATOP })
                c.restore()
            }
            Effect.GRAIN -> runtime(src, depth, GRAIN, k * 0.35f)
            Effect.POSTERIZE -> runtime(src, depth, POSTERIZE, (2 + (1 - k) * 14).roundToInt().toFloat())
            Effect.SKETCH -> colorize(src, depth, Mx.saturation(0f)).use { gray ->
                // Subexposição da cópia invertida e desfocada: o clássico esboço a lápis.
                val s = 1f + k * ref * 0.012f
                colorize(gray, depth, Look.INVERT.matrix).use { inv ->
                    render(src, depth) { c ->
                        c.drawImage(gray, 0f, 0f)
                        c.drawImage(inv, 0f, 0f, Paint().apply {
                            imageFilter = ImageFilter.makeBlur(s, s, FilterTileMode.CLAMP, null, null)
                            blendMode = BlendMode.COLOR_DODGE
                        })
                    }
                }
            }
            Effect.EMBOSS -> {
                val a = 0.5f + k * 3f
                val kernel = floatArrayOf(-a, -a / 2, 0f, -a / 2, 1f, a / 2, 0f, a / 2, a)
                filtered(ImageFilter.makeMatrixConvolution(3, 3, kernel, 1f, 0f, 1, 1, FilterTileMode.CLAMP, false, null, null))
            }
        }
    }

    private val POSTERIZE by lazy {
        RuntimeEffect.makeForShader(
            """
            uniform shader src; uniform float k;
            half4 main(float2 p) {
                half4 c = src.eval(p);
                if (c.a <= 0.0) return c;
                half3 u = c.rgb / c.a;
                u = floor(u * (k - 1.0) + 0.5) / (k - 1.0);
                return half4(u * c.a, c.a);
            }
            """.trimIndent(),
        )
    }
    private val GRAIN by lazy {
        RuntimeEffect.makeForShader(
            """
            uniform shader src; uniform float k;
            half4 main(float2 p) {
                half4 c = src.eval(p);
                float3 q = fract(float3(p.xyx) * 0.1031);
                q += dot(q, q.yzx + 33.33);
                float n = fract((q.x + q.y) * q.z) - 0.5;
                half3 u = clamp(c.rgb + half3(n * k) * c.a, half3(0), half3(c.a));
                return half4(u, c.a);
            }
            """.trimIndent(),
        )
    }

    private fun runtime(src: Image, depth: Depth, effect: RuntimeEffect, k: Float): Image {
        val b = RuntimeShaderBuilder(effect)
        b.child("src", src.makeShader())
        b.uniform("k", k)
        return render(src, depth) { it.drawPaint(Paint().apply { shader = b.makeShader(Matrix33.IDENTITY) }) }
    }

    fun pixelate(src: Image, block: Int, depth: Depth): Image {
        val cols = (src.width + block - 1) / block
        val rows = (src.height + block - 1) / block
        val cw = cols.toFloat() * block
        val ch = rows.toFloat() * block
        val small = depth.surface(cols, rows).use { s ->
            // Os mipmaps do Skia dão a média de cada bloco.
            s.canvas.drawImageRect(src, 0f, 0f, cw, ch, 0f, 0f, cols.toFloat(), rows.toFloat(), SMOOTH, Paint(), false)
            s.makeImageSnapshot()
        }
        return small.use { sm ->
            render(src, depth) { it.drawImageRect(sm, 0f, 0f, cols.toFloat(), rows.toFloat(), 0f, 0f, cw, ch, NEAREST, Paint(), true) }
        }
    }

    /** Estica cada canal até usar a faixa toda, descartando 0,5% dos extremos. */
    fun autoLevels(src: Image): Mx {
        val gain = FloatArray(3)
        val off = FloatArray(3)
        histogram(src).forEachIndexed { ch, hist ->
            val cut = hist.sum() / 200
            var lo = 0
            var acc = 0
            while (lo < 255 && acc + hist[lo] <= cut) acc += hist[lo++]
            var hi = 255
            acc = 0
            while (hi > 0 && acc + hist[hi] <= cut) acc += hist[hi--]
            if (hi - lo < 8) {
                gain[ch] = 1f
            } else {
                gain[ch] = 255f / (hi - lo)
                off[ch] = -lo / 255f * gain[ch]
            }
        }
        return Mx.levels(gain, off)
    }

    /** Contagem por canal (R, G, B) dos pixels visíveis. */
    fun histogram(src: Image): Array<IntArray> {
        val h = Array(3) { IntArray(256) }
        for (p in src.readArgb()) if (p ushr 24 > 8) {
            h[0][p shr 16 and 255]++
            h[1][p shr 8 and 255]++
            h[2][p and 255]++
        }
        return h
    }
}
