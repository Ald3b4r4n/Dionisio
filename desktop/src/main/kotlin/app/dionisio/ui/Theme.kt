package app.dionisio.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Marfim, gelo e o azul profundo da geleira. */
class Palette(
    val dark: Boolean,
    /** Barra de menus e abas. */
    val chrome: Color,
    val panel: Color,
    val card: Color,
    val line: Color,
    /** Mesa em volta da imagem. */
    val desk: Color,
    val ink: Color,
    val soft: Color,
    val faint: Color,
    val accent: Color,
    val onAccent: Color,
    val ice: Color,
    val iceStrong: Color,
    val checkA: Color,
    val checkB: Color,
    val danger: Color,
)

val Ivory = Palette(
    dark = false,
    chrome = Color(0xFFF3EDE0), panel = Color(0xFFFAF6ED), card = Color(0xFFFFFDF8), line = Color(0xFFE2D9C8),
    desk = Color(0xFFDDE7EC), ink = Color(0xFF1F2A33), soft = Color(0xFF5C6770), faint = Color(0xFF8C9298),
    accent = Color(0xFF2F5D78), onAccent = Color(0xFFFFFDF8), ice = Color(0xFFDCEBF2), iceStrong = Color(0xFFA9CBDD),
    checkA = Color(0xFFFFFFFF), checkB = Color(0xFFE6EDF1), danger = Color(0xFF9E3B36),
)

val PolarNight = Palette(
    dark = true,
    chrome = Color(0xFF141C23), panel = Color(0xFF1A242C), card = Color(0xFF212D37), line = Color(0xFF304049),
    desk = Color(0xFF0F161C), ink = Color(0xFFF1EBDD), soft = Color(0xFFB4BDC2), faint = Color(0xFF7F8D96),
    accent = Color(0xFFA9CBDD), onAccent = Color(0xFF12202A), ice = Color(0xFF2A3E4B), iceStrong = Color(0xFF4F7B93),
    checkA = Color(0xFF3A4750), checkB = Color(0xFF2F3B43), danger = Color(0xFFE59A93),
)

val LocalPalette = staticCompositionLocalOf { Ivory }
val pal: Palette @Composable get() = LocalPalette.current

val heroBrush = Brush.linearGradient(listOf(Color(0xFF1F4459), Color(0xFF2F5D78), Color(0xFF5E94B0)))

/** Serifada clássica, só em títulos. */
val Serif: FontFamily by lazy { systemFamily("Georgia") }
private val Sans: FontFamily by lazy { systemFamily("Segoe UI") }

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
/** Família instalada no Windows com negrito e itálico reais quando existirem. */
fun systemFamily(name: String): FontFamily = FontFamily(
    SystemFont(name, FontWeight.Normal, FontStyle.Normal),
    SystemFont(name, FontWeight.Bold, FontStyle.Normal),
    SystemFont(name, FontWeight.Normal, FontStyle.Italic),
    SystemFont(name, FontWeight.Bold, FontStyle.Italic),
)

private fun scheme(p: Palette): ColorScheme {
    val base = if (p.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.ice, onPrimaryContainer = p.ink,
        secondary = p.accent, onSecondary = p.onAccent, secondaryContainer = p.ice, onSecondaryContainer = p.ink,
        background = p.panel, onBackground = p.ink, surface = p.card, onSurface = p.ink,
        surfaceVariant = p.panel, onSurfaceVariant = p.soft, outline = p.faint, outlineVariant = p.line,
        surfaceContainer = p.card, surfaceContainerLow = p.card, surfaceContainerHigh = p.card, surfaceContainerHighest = p.ice, surfaceContainerLowest = p.card,
        error = p.danger, surfaceTint = Color.Transparent, inverseSurface = p.ink, inverseOnSurface = p.card,
    )
}

private fun type(): Typography {
    fun t(size: Int, weight: FontWeight = FontWeight.Normal, line: Int = size + 6) = TextStyle(fontFamily = Sans, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp)
    return Typography(
        headlineMedium = t(26, FontWeight.SemiBold, 32).copy(fontFamily = Serif, fontWeight = FontWeight.Normal),
        headlineSmall = t(21, FontWeight.SemiBold, 28).copy(fontFamily = Serif, fontWeight = FontWeight.Normal),
        titleLarge = t(18, FontWeight.SemiBold, 24), titleMedium = t(15, FontWeight.SemiBold, 20), titleSmall = t(13, FontWeight.SemiBold, 18),
        bodyLarge = t(15, line = 22), bodyMedium = t(13, line = 19), bodySmall = t(12, line = 16),
        labelLarge = t(13, FontWeight.SemiBold, 18), labelMedium = t(12, line = 16), labelSmall = t(11, line = 14),
    )
}

@Composable
fun isDark(mode: ThemeMode) = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun DionisioTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) PolarNight else Ivory
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(
            colorScheme = scheme(p), typography = type(),
            shapes = Shapes(RoundedCornerShape(6.dp), RoundedCornerShape(8.dp), RoundedCornerShape(10.dp), RoundedCornerShape(14.dp), RoundedCornerShape(18.dp)),
        ) {
            CompositionLocalProvider(LocalContentColor provides p.ink, androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.bodyMedium, content = content)
        }
    }
}
