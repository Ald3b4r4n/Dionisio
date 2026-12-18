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
import org.jetbrains.skia.Point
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

/**
 * Tratamento de cor de um filtro: a matriz, depois a curva de contraste e por fim um tom somado às
 * sombras e outro às luzes, como na revelação de um filme. Trabalha em ponto flutuante.
 */
class Grade(val matrix: Mx, val curve: Float = 0f, val shadows: FloatArray = NONE, val lights: FloatArray = NONE) {
    /** Só matriz: usa o filtro de cor comum, mais rápido. */
    val plain get() = curve == 0f && shadows.all { it == 0f } && lights.all { it == 0f }

    /** [solid] devolve a cor opaca, para os ajustes em camada. */
    fun filter(k: Float, solid: Boolean): ImageFilter {
        if (plain) return ImageFilter.makeColorFilter(Mx(matrix.mix(k).m.copyOf().also { if (solid) it[18] = 255f }).filter(), null, null)
        val b = RuntimeShaderBuilder(SHADER)
        val m = matrix.m
        for ((i, name) in listOf("r", "g", "b").withIndex()) b.uniform(name, m[i * 5], m[i * 5 + 1], m[i * 5 + 2], m[i * 5 + 4])
        b.uniform("curve", curve)
        b.uniform("lo", shadows[0], shadows[1], shadows[2])
        b.uniform("hi", lights[0], lights[1], lights[2])
        b.uniform("k", k)
        b.uniform("solid", if (solid) 1f else 0f)
        return ImageFilter.makeRuntimeShader(b, "src", null)
    }

    private companion object {
        val NONE = FloatArray(3)
        val SHADER by lazy {
            RuntimeEffect.makeForShader(
                """
                uniform shader src; uniform float4 r; uniform float4 g; uniform float4 b;
                uniform float curve; uniform float3 lo; uniform float3 hi; uniform float k; uniform float solid;
                half4 main(float2 p) {
                    float4 c = src.eval(p);
                    if (c.a <= 0.0) return half4(0.0);
                    float3 u = c.rgb / c.a;
                    float3 v = clamp(float3(dot(r.xyz, u) + r.w, dot(g.xyz, u) + g.w, dot(b.xyz, u) + b.w), 0.0, 1.0);
                    v = mix(v, v * v * (3.0 - 2.0 * v), curve);
                    float l = dot(v, float3(0.2126, 0.7152, 0.0722));
                    v = clamp(v + lo * (1.0 - l) * (1.0 - l) + hi * l * l, 0.0, 1.0);
                    float a = solid > 0.5 ? 1.0 : c.a;
                    return half4(half3(mix(u, v, k) * a), half(a));
                }
                """.trimIndent(),
            )
        }
    }
}

private fun rgb(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b)

private fun gain(r: Float, g: Float, b: Float, sat: Float = 1f) = Mx.saturation(sat) * Mx.rgb(r, g, b)

/** Preto e branco com peso próprio para cada cor, como os filtros de vidro da fotografia em filme. */
private fun gray(r: Float, g: Float, b: Float) = Mx(floatArrayOf(r, g, b, 0f, 0f, r, g, b, 0f, 0f, r, g, b, 0f, 0f, 0f, 0f, 0f, 1f, 0f))

private val GRAY_MATRIX = Mx.saturation(0f)

/** Duas cores: [dark] no lugar do preto e [light] no lugar do branco. */
private fun duo(dark: Int, light: Int, curve: Float = 0.25f): Grade {
    fun c(v: Int, s: Int) = (v shr s and 255) / 255f
    return Grade(GRAY_MATRIX, curve, rgb(c(dark, 16), c(dark, 8), c(dark, 0)), rgb(c(light, 16) - 1, c(light, 8) - 1, c(light, 0) - 1))
}

enum class LookGroup(val label: String) {
    BASIC("Básicos"), PORTRAIT("Retrato"), FILM("Filme antigo"), CINEMA("Cinema"), MONO("Preto e branco"), NATURE("Paisagem"), FOOD("Comida"), CREATIVE("Criativos"),
}

/** Os nomes em maiúsculas são gravados nos projetos .dion: não mudam. */
enum class Look(val label: String, val group: LookGroup, val grade: Grade) {
    VIVID("Vívido", LookGroup.BASIC, Grade(Mx.saturation(1.55f) * Mx.rgb(1.08f, 1.08f, 1.08f, -0.03f))),
    WARM("Quente", LookGroup.BASIC, Grade(Mx.rgb(1.12f, 1.02f, 0.86f) * Mx.saturation(1.12f))),
    COOL("Frio", LookGroup.BASIC, Grade(Mx.rgb(0.88f, 1.0f, 1.14f) * Mx.saturation(1.05f))),
    BRIGHT("Luminoso", LookGroup.BASIC, Grade(Mx.saturation(1.08f) * Mx.rgb(1.12f, 1.12f, 1.12f, 0.02f), 0.1f, rgb(0.05f, 0.05f, 0.06f))),
    PUNCH("Contraste", LookGroup.BASIC, Grade(Mx.saturation(1.08f), 0.75f)),
    SOFT("Suave", LookGroup.BASIC, Grade(Mx.saturation(0.9f), -0.35f, rgb(0.05f, 0.05f, 0.05f))),
    FADED("Desbotado", LookGroup.BASIC, Grade(Mx.saturation(0.75f) * Mx.rgb(0.78f, 0.78f, 0.78f, 0.15f))),
    DRAMA("Dramático", LookGroup.BASIC, Grade(gain(0.95f, 0.97f, 1.0f, 0.72f), 1f, rgb(-0.03f, -0.02f, 0.01f))),

    GOLDEN("Pele dourada", LookGroup.PORTRAIT, Grade(gain(1.08f, 1.0f, 0.9f, 1.04f), 0.2f, rgb(0.05f, 0.02f, 0f), rgb(0.02f, 0f, -0.05f))),
    PEACH("Pêssego", LookGroup.PORTRAIT, Grade(gain(1.06f, 1.0f, 0.95f, 0.92f), 0f, rgb(0.1f, 0.05f, 0.05f), rgb(0.02f, -0.02f, -0.05f))),
    ROSE("Rosado", LookGroup.PORTRAIT, Grade(gain(1.05f, 0.97f, 1.02f, 0.95f), 0.1f, rgb(0.08f, 0.02f, 0.06f), rgb(0.01f, -0.03f, 0f))),
    PORCELAIN("Porcelana", LookGroup.PORTRAIT, Grade(gain(1.1f, 1.1f, 1.13f, 0.78f), -0.1f, rgb(0.04f, 0.04f, 0.06f))),
    STUDIO("Estúdio", LookGroup.PORTRAIT, Grade(gain(1.04f, 1.02f, 1.02f, 1.02f), 0.45f, rgb(0.01f, 0.01f, 0.03f), rgb(0f, -0.01f, -0.02f))),
    BRONZE("Bronzeado", LookGroup.PORTRAIT, Grade(gain(1.1f, 0.97f, 0.82f, 1.12f), 0.35f, rgb(0.03f, 0f, -0.01f))),

    SEPIA("Sépia", LookGroup.FILM, Grade(SEPIA_MATRIX)),
    VINTAGE("Vintage", LookGroup.FILM, Grade(Mx.saturation(0.62f) * Mx.levels(rgb(0.92f, 0.86f, 0.74f), rgb(0.09f, 0.07f, 0.08f)))),
    INSTANT("Foto instantânea", LookGroup.FILM, Grade(gain(1.06f, 1.02f, 0.92f, 0.88f), 0.25f, rgb(0.06f, 0.09f, 0.12f), rgb(0f, -0.02f, -0.12f))),
    SEVENTIES("Anos 70", LookGroup.FILM, Grade(gain(1.08f, 0.96f, 0.78f, 0.9f), 0.1f, rgb(0.14f, 0.07f, 0.02f), rgb(-0.01f, -0.04f, -0.16f))),
    EIGHTIES("Anos 80", LookGroup.FILM, Grade(gain(1.04f, 0.96f, 1.08f, 1.25f), 0.3f, rgb(0.1f, 0f, 0.14f), rgb(0f, -0.04f, -0.03f))),
    NINETIES("Anos 90", LookGroup.FILM, Grade(gain(0.98f, 1.03f, 0.96f, 0.95f), 0.35f, rgb(0.02f, 0.07f, 0.06f), rgb(0f, -0.01f, -0.09f))),
    COLORFILM("Filme colorido", LookGroup.FILM, Grade(gain(1.04f, 1.0f, 0.94f, 1.15f), 0.4f, rgb(0.02f, 0.03f, 0.06f), rgb(0.01f, -0.01f, -0.07f))),
    EXPIRED("Filme vencido", LookGroup.FILM, Grade(gain(1.02f, 0.98f, 0.86f, 0.72f), -0.1f, rgb(0.16f, 0.06f, 0.16f), rgb(-0.02f, 0f, -0.18f))),

    TEAL_ORANGE("Azul e laranja", LookGroup.CINEMA, Grade(gain(1.06f, 1.0f, 0.94f, 1.15f), 0.45f, rgb(-0.06f, 0.05f, 0.12f), rgb(0.06f, -0.01f, -0.14f))),
    ACTION("Ação", LookGroup.CINEMA, Grade(gain(1.05f, 1.0f, 0.9f, 0.82f), 0.95f, rgb(-0.04f, 0.02f, 0.04f), rgb(0.03f, 0f, -0.08f))),
    SUSPENSE("Suspense", LookGroup.CINEMA, Grade(gain(0.86f, 0.95f, 0.96f, 0.55f), 0.6f, rgb(-0.02f, 0.03f, 0.05f), rgb(-0.08f, -0.02f, -0.05f))),
    NIGHT("Noite americana", LookGroup.CINEMA, Grade(gain(0.42f, 0.56f, 0.86f, 0.5f), 0.4f, rgb(0f, 0.01f, 0.06f), rgb(0f, 0f, 0.05f))),
    WESTERN("Faroeste", LookGroup.CINEMA, Grade(gain(1.12f, 0.98f, 0.72f, 0.75f), 0.45f, rgb(0.07f, 0.03f, 0f), rgb(0f, -0.04f, -0.16f))),
    DIGITAL("Código verde", LookGroup.CINEMA, Grade(gain(0.82f, 1.06f, 0.82f, 0.55f), 0.5f, rgb(-0.02f, 0.07f, 0.02f), rgb(-0.12f, 0f, -0.12f))),
    SCIFI("Ficção científica", LookGroup.CINEMA, Grade(gain(0.9f, 1.0f, 1.12f, 0.85f), 0.5f, rgb(0.05f, 0f, 0.13f), rgb(-0.1f, 0.02f, 0.02f))),
    ROMANCE("Romance", LookGroup.CINEMA, Grade(gain(1.07f, 0.98f, 0.95f, 0.95f), -0.15f, rgb(0.12f, 0.05f, 0.09f), rgb(0f, -0.04f, -0.07f))),

    GRAY("Preto e branco", LookGroup.MONO, Grade(GRAY_MATRIX)),
    NOIR("Noir", LookGroup.MONO, Grade(Mx.saturation(0f) * Mx.rgb(1.7f, 1.7f, 1.7f, -0.35f))),
    SILVER("Prata", LookGroup.MONO, Grade(gray(0.3f, 0.55f, 0.15f), 0.35f, rgb(0.03f, 0.04f, 0.06f), rgb(-0.03f, -0.02f, 0f))),
    CHARCOAL("Carvão", LookGroup.MONO, Grade(gray(0.4f, 0.5f, 0.1f) * Mx.rgb(0.85f, 0.85f, 0.85f), 0.9f)),
    MIST("Névoa", LookGroup.MONO, Grade(GRAY_MATRIX, -0.4f, rgb(0.17f, 0.17f, 0.18f))),
    RED_FILTER("Céu escuro", LookGroup.MONO, Grade(gray(1.15f, 0.15f, -0.3f), 0.45f)),
    GREEN_FILTER("Retrato clássico", LookGroup.MONO, Grade(gray(0.15f, 0.8f, 0.05f), 0.25f, rgb(0.03f, 0.03f, 0.03f))),
    SELENIUM("Selênio", LookGroup.MONO, Grade(GRAY_MATRIX, 0.4f, rgb(0.08f, 0.02f, 0.07f), rgb(0f, -0.02f, -0.03f))),

    SUNSET("Fim de tarde", LookGroup.NATURE, Grade(gain(1.14f, 0.97f, 0.8f, 1.2f), 0.25f, rgb(0.08f, 0f, 0.06f), rgb(0.02f, -0.04f, -0.16f))),
    DAWN("Amanhecer", LookGroup.NATURE, Grade(gain(1.06f, 0.98f, 1.02f, 0.95f), -0.1f, rgb(0.07f, 0.04f, 0.13f), rgb(0.02f, -0.03f, -0.07f))),
    FOREST("Floresta", LookGroup.NATURE, Grade(gain(0.94f, 1.05f, 0.88f, 1.15f), 0.4f, rgb(-0.02f, 0.04f, 0.02f), rgb(0.01f, 0f, -0.08f))),
    BEACH("Praia", LookGroup.NATURE, Grade(gain(1.02f, 1.07f, 1.1f, 1.2f), 0.1f, rgb(0.02f, 0.06f, 0.08f), rgb(0.02f, 0f, -0.06f))),
    AUTUMN("Outono", LookGroup.NATURE, Grade(Mx.hue(-12f) * gain(1.12f, 0.97f, 0.78f, 1.2f), 0.3f, rgb(0.05f, 0.01f, 0f))),
    ICE("Gelo", LookGroup.NATURE, Grade(Mx.saturation(0.25f) * Mx.levels(rgb(0.92f, 1.0f, 1.08f), rgb(0.03f, 0.04f, 0.06f)))),
    DEEP_SKY("Céu intenso", LookGroup.NATURE, Grade(gain(0.93f, 1.0f, 1.12f, 1.35f), 0.45f, rgb(0f, 0f, 0.04f), rgb(0.02f, 0f, -0.04f))),

    APPETITE("Apetitoso", LookGroup.FOOD, Grade(gain(1.1f, 1.03f, 0.9f, 1.28f), 0.3f, rgb(0.03f, 0.01f, 0f))),
    FRESH("Fresquinho", LookGroup.FOOD, Grade(gain(1.04f, 1.1f, 1.04f, 1.22f), 0.15f, rgb(0.02f, 0.04f, 0.03f))),
    COFFEE("Café", LookGroup.FOOD, Grade(gain(1.04f, 0.94f, 0.82f, 0.7f), 0.5f, rgb(0.06f, 0.03f, 0.01f), rgb(0f, -0.03f, -0.09f))),
    RUSTIC("Rústico", LookGroup.FOOD, Grade(gain(1.0f, 0.96f, 0.88f, 0.82f), 0.75f, rgb(0.02f, 0.02f, 0.01f), rgb(0f, -0.02f, -0.06f))),

    CYANOTYPE("Cianótipo", LookGroup.CREATIVE, duo(0x0B2545, 0xF2F7F5)),
    WINE("Vinho", LookGroup.CREATIVE, duo(0x2B0714, 0xFBE3D6)),
    EMERALD("Esmeralda", LookGroup.CREATIVE, duo(0x04231C, 0xE9F7DF)),
    NEON("Neon", LookGroup.CREATIVE, duo(0x2A0A5E, 0xFF8FD8, 0.5f)),
    SOLAR("Azul e amarelo", LookGroup.CREATIVE, duo(0x16205C, 0xFFE27A, 0.4f)),
    POP("Pop", LookGroup.CREATIVE, Grade(Mx.saturation(2.1f), 0.7f)),
    LILAC("Lilás", LookGroup.CREATIVE, Grade(gain(1.04f, 0.94f, 1.1f, 0.85f), 0f, rgb(0.12f, 0.06f, 0.2f), rgb(-0.01f, -0.06f, 0f))),
    SWAP("Cores trocadas", LookGroup.CREATIVE, Grade(Mx(floatArrayOf(0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))),
    INVERT("Negativo", LookGroup.CREATIVE, Grade(Mx.rgb(-1f, -1f, -1f, 1f))),
}

/** Efeitos que dependem dos pixels vizinhos ou da posição. */
enum class Effect(val label: String, val amountLabel: String, val default: Float) {
    BLUR("Desfoque", "Raio", 0.25f),
    SHARPEN("Nitidez", "Intensidade", 0.4f),
    GLOW("Brilho difuso", "Intensidade", 0.5f),
    MINIATURE("Miniatura", "Intensidade", 0.5f),
    VIGNETTE("Vinheta", "Intensidade", 0.5f),
    LEAK("Luz vazada", "Intensidade", 0.6f),
    GRAIN("Granulado", "Intensidade", 0.3f),
    COMIC("Quadrinhos", "Intensidade", 0.5f),
    HALFTONE("Pontos de jornal", "Tamanho do ponto", 0.35f),
    SKETCH("Esboço a lápis", "Detalhe", 0.5f),
    POSTERIZE("Posterizar", "Redução de tons", 0.6f),
    GLITCH("Cores deslocadas", "Distância", 0.35f),
    PIXELATE("Pixelar", "Tamanho do bloco", 0.25f),
    EMBOSS("Relevo", "Profundidade", 0.4f),
}

object Filters {
    val INVERTED: Mx = Look.INVERT.grade.matrix

    private fun render(src: Image, depth: Depth, draw: (Canvas) -> Unit): Image =
        depth.surface(src.width, src.height).use { draw(it.canvas); it.makeImageSnapshot() }

    fun colorize(src: Image, depth: Depth, m: Mx): Image =
        render(src, depth) { it.drawImage(src, 0f, 0f, Paint().apply { colorFilter = m.filter() }) }

    /** Aplica um filtro com a força [k], de 0 a 1. */
    fun look(src: Image, depth: Depth, l: Look, k: Float = 1f): Image =
        render(src, depth) { it.drawImage(src, 0f, 0f, Paint().apply { imageFilter = l.grade.filter(k, solid = false) }) }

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
                // Original com mais força, menos a cópia desfocada: sobram as bordas realçadas.
                filtered(ImageFilter.makeArithmetic(0f, 1 + a, -a, 0f, true, blur, null, null))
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
            Effect.GLOW -> {
                val r = max(0.5f, ref * 0.018f)
                render(src, depth) { c ->
                    c.drawImage(src, 0f, 0f)
                    c.drawImage(src, 0f, 0f, Paint().apply {
                        imageFilter = ImageFilter.makeBlur(r, r, FilterTileMode.CLAMP, null, null)
                        blendMode = BlendMode.SCREEN
                        alpha = (k * 190).roundToInt()
                    })
                }
            }
            Effect.MINIATURE -> {
                // Faixa nítida no meio e desfoque crescente em cima e embaixo, com as cores mais fortes.
                val r = max(0.5f, k * ref * 0.022f)
                val strong = Mx.saturation(1 + k * 0.5f)
                colorize(src, depth, strong).use { base ->
                    render(src, depth) { c ->
                        c.drawImage(base, 0f, 0f)
                        c.saveLayer(null, Paint().apply { blendMode = BlendMode.SRC_ATOP })
                        c.drawImage(base, 0f, 0f, Paint().apply { imageFilter = ImageFilter.makeBlur(r, r, FilterTileMode.CLAMP, null, null) })
                        val on = Color4f(0f, 0f, 0f, 1f)
                        val off = Color4f(0f, 0f, 0f, 0f)
                        val g = Gradient(Gradient.Colors(arrayOf(on, on, off, off, on, on), floatArrayOf(0f, 0.18f, 0.44f, 0.6f, 0.86f, 1f), FilterTileMode.CLAMP), Gradient.Interpolation())
                        c.drawPaint(Paint().apply { shader = Shader.makeLinearGradient(Point(0f, 0f), Point(0f, h), g); blendMode = BlendMode.DST_IN })
                        c.restore()
                    }
                }
            }
            Effect.LEAK -> render(src, depth) { c ->
                c.drawImage(src, 0f, 0f)
                fun light(x: Float, y: Float, r: Float, color: Color4f) {
                    val g = Gradient(Gradient.Colors(arrayOf(color, Color4f(color.r, color.g, color.b, 0f)), null, FilterTileMode.CLAMP), Gradient.Interpolation())
                    // Só onde há imagem: o transparente continua transparente.
                    c.saveLayer(null, Paint().apply { blendMode = BlendMode.SCREEN })
                    c.drawPaint(Paint().apply { shader = Shader.makeRadialGradient(x * w, y * h, r * max(w, h), g) })
                    c.drawImage(src, 0f, 0f, Paint().apply { blendMode = BlendMode.DST_IN })
                    c.restore()
                }
                light(1.02f, 0.12f, 0.62f, Color4f(1f, 0.42f, 0.12f, k))
                light(0.96f, 0.42f, 0.4f, Color4f(1f, 0.75f, 0.3f, k * 0.6f))
                light(-0.04f, 0.95f, 0.45f, Color4f(0.95f, 0.2f, 0.35f, k * 0.6f))
            }
            Effect.COMIC -> runtime(src, depth, COMIC, k, max(1f, ref / 900f))
            Effect.HALFTONE -> runtime(src, depth, HALFTONE, max(3f, (0.004f + k * 0.022f) * ref))
            Effect.GLITCH -> runtime(src, depth, GLITCH, k * ref * 0.03f)
            Effect.GRAIN -> runtime(src, depth, GRAIN, k * 0.35f)
            Effect.POSTERIZE -> runtime(src, depth, POSTERIZE, (2 + (1 - k) * 14).roundToInt().toFloat())
            Effect.SKETCH -> colorize(src, depth, Mx.saturation(0f)).use { gray ->
                // Subexposição da cópia invertida e desfocada: o clássico esboço a lápis.
                val s = 1f + k * ref * 0.012f
                colorize(gray, depth, INVERTED).use { inv ->
                    render(src, depth) { c ->
                        c.drawImage(gray, 0f, 0f)
                        c.drawImage(inv, 0f, 0f, Paint().apply {
                            imageFilter = ImageFilter.makeBlur(s, s, FilterTileMode.CLAMP, null, null)
                            blendMode = BlendMode.COLOR_DODGE
                        })
                    }
                }
            }
            Effect.EMBOSS -> runtime(src, depth, EMBOSS, 0.5f + k * 3f)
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

    private val COMIC by lazy {
        RuntimeEffect.makeForShader(
            """
            uniform shader src; uniform float k; uniform float s;
            float lum(float2 p) { half4 c = src.eval(p); return c.a <= 0.0 ? 1.0 : dot(float3(c.rgb / c.a), float3(0.3, 0.59, 0.11)); }
            half4 main(float2 p) {
                half4 c = src.eval(p);
                if (c.a <= 0.0) return c;
                float a = lum(p + float2(-s, -s)); float b = lum(p + float2(0, -s)); float d = lum(p + float2(s, -s));
                float e = lum(p + float2(-s, 0)); float f = lum(p + float2(s, 0));
                float g = lum(p + float2(-s, s)); float h = lum(p + float2(0, s)); float i = lum(p + float2(s, s));
                float2 edge = float2(a + 2.0 * e + g - d - 2.0 * f - i, a + 2.0 * b + d - g - 2.0 * h - i);
                float ink = smoothstep(0.75 - 0.5 * k, 1.1 - 0.6 * k, length(edge));
                float3 u = float3(c.rgb / c.a);
                float l = dot(u, float3(0.3, 0.59, 0.11));
                u = clamp(mix(float3(l), u, 1.5), 0.0, 1.0);
                float n = 5.0;
                float q = floor(l * n + 0.5) / n;
                u = clamp(u * (l > 0.01 ? q / l : 1.0), 0.0, 1.0);
                return half4(half3(u * (1.0 - ink)) * c.a, c.a);
            }
            """.trimIndent(),
        )
    }
    private val HALFTONE by lazy {
        RuntimeEffect.makeForShader(
            """
            uniform shader src; uniform float k;
            float dots(float2 p, float ang, int ch) {
                float s = sin(ang); float c = cos(ang);
                float2 q = float2(c * p.x - s * p.y, s * p.x + c * p.y) / k;
                float2 m = (floor(q) + 0.5) * k;
                half4 t = src.eval(float2(c * m.x + s * m.y, -s * m.x + c * m.y));
                float3 u = t.a <= 0.0 ? float3(1.0) : float3(t.rgb / t.a);
                float v = 1.0 - (ch == 0 ? u.r : ch == 1 ? u.g : u.b);
                float r = sqrt(v) * 0.72;
                return 1.0 - smoothstep(r - 1.0 / k, r + 1.0 / k, length(fract(q) - 0.5)) * 1.0;
            }
            half4 main(float2 p) {
                half4 c = src.eval(p);
                if (c.a <= 0.0) return c;
                float3 u = float3(1.0 - dots(p, 0.262, 0), 1.0 - dots(p, 1.309, 1), 1.0 - dots(p, 0.0, 2));
                return half4(half3(u) * c.a, c.a);
            }
            """.trimIndent(),
        )
    }
    private val EMBOSS by lazy {
        RuntimeEffect.makeForShader(
            """
            uniform shader src; uniform float k;
            float3 at(float2 p) { half4 c = src.eval(p); return c.a <= 0.0 ? float3(0.0) : float3(c.rgb / c.a); }
            half4 main(float2 p) {
                half4 c = src.eval(p);
                if (c.a <= 0.0) return c;
                float3 d = at(p + float2(1, 1)) - at(p - float2(1, 1)) + 0.5 * (at(p + float2(1, 0)) - at(p - float2(1, 0)) + at(p + float2(0, 1)) - at(p - float2(0, 1)));
                return half4(half3(clamp(float3(c.rgb / c.a) + k * d, 0.0, 1.0)) * c.a, c.a);
            }
            """.trimIndent(),
        )
    }
    private val GLITCH by lazy {
        RuntimeEffect.makeForShader(
            """
            uniform shader src; uniform float k;
            half4 main(float2 p) {
                half4 c = src.eval(p);
                half4 r = src.eval(p + float2(k, 0));
                half4 b = src.eval(p - float2(k, 0));
                return half4(min(r.r, c.a), c.g, min(b.b, c.a), c.a);
            }
            """.trimIndent(),
        )
    }

    private fun runtime(src: Image, depth: Depth, effect: RuntimeEffect, k: Float, s: Float? = null): Image {
        val b = RuntimeShaderBuilder(effect)
        b.child("src", src.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP))
        b.uniform("k", k)
        if (s != null) b.uniform("s", s)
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
