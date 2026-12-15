package dev.techstack.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.techstack.R
import dev.techstack.ui.components.TouchLight

/**
 * A calm, plain page with everything on it cut from clear glass. Cards are thin [sheet]s; the
 * controls that float above the content, and the sheet an app opens in, are real glass that blurs
 * and bends what passes underneath. App icons bring the colour; nothing else glows.
 */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    /** An opaque card, for the rare surface that must hide what is under it. */
    val surface: Color,
    /** Tracks, placeholders and empty rings. */
    val surfaceHigh: Color,
    val raised: Color,
    /** The tint laid over a blurred backdrop: enough to keep labels readable on any content. */
    val glass: Color,
    /** The fill of a glass sheet: cards and list rows. */
    val sheet: Color,
    /** Light caught by the top rim of glass, and the dimmer rest of its edge. */
    val rimLight: Color,
    val rimDim: Color,
    /** The faint dark line that keeps white rims visible on a light page. */
    val contact: Color,
    /** What lifted glass casts. */
    val shade: Color,
    /** The selected drop of glass in a segmented control. */
    val thumb: Color,
    val stroke: Color,
    val strokeStrong: Color,
    val text: Color,
    val textDim: Color,
    val textFaint: Color,
    val accent: Color,
    val accent2: Color,
    /** The top of the page, which fades into [bg] further down. */
    val bgTop: Color,
    /** The tint of the sheet an app opens in, over its blur. */
    val sheetGlass: Color,
    /** Light welling under a finger. */
    val touch: Color,
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF000000),
    surface = Color(0xFF12151B),
    surfaceHigh = Color(0xFF1F232B),
    raised = Color(0xFF1A1D24),
    glass = Color(0xFF10131A).copy(alpha = 0.52f),
    sheet = Color.White.copy(alpha = 0.055f),
    rimLight = Color.White.copy(alpha = 0.24f),
    rimDim = Color.White.copy(alpha = 0.07f),
    contact = Color.Transparent,
    shade = Color.Black.copy(alpha = 0.5f),
    thumb = Color.White.copy(alpha = 0.16f),
    stroke = Color.White.copy(alpha = 0.07f),
    strokeStrong = Color.White.copy(alpha = 0.14f),
    text = Color(0xFFF4F6FA),
    textDim = Color(0xFFA7ACB8),
    textFaint = Color(0xFF7F8593),
    accent = Color(0xFF4F9BFF),
    accent2 = Color(0xFF3FD2BE),
    bgTop = Color(0xFF10131A),
    sheetGlass = Color(0xFF121419),
    touch = Color.White.copy(alpha = 0.08f),
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFF1F2F6),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFE2E6ED),
    raised = Color(0xFFFFFFFF),
    glass = Color(0xFFFBFCFE).copy(alpha = 0.58f),
    sheet = Color.White.copy(alpha = 0.66f),
    rimLight = Color.White,
    rimDim = Color.White.copy(alpha = 0.7f),
    contact = Color(0xFF0B1A33).copy(alpha = 0.06f),
    shade = Color(0xFF0B1A33).copy(alpha = 0.22f),
    thumb = Color.White,
    stroke = Color(0xFF0B1A33).copy(alpha = 0.07f),
    strokeStrong = Color(0xFF0B1A33).copy(alpha = 0.13f),
    text = Color(0xFF0A0D14),
    textDim = Color(0xFF545A66),
    textFaint = Color(0xFF727885),
    accent = Color(0xFF0A6CF0),
    accent2 = Color(0xFF0FA894),
    bgTop = Color(0xFFFFFFFF),
    sheetGlass = Color(0xFFF2F3F7),
    touch = Color(0xFF0B1A33).copy(alpha = 0.06f),
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

val palette: Palette
    @Composable @ReadOnlyComposable get() = LocalPalette.current

/**
 * Inter for running text and Inter Display, its tighter cut for large sizes, for titles and
 * figures: the same split as a system face with text and display optical sizes. The licence is in
 * licenses/Inter-OFL.txt.
 */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

val InterDisplay = FontFamily(
    Font(R.font.inter_display_semibold, FontWeight.SemiBold),
    Font(R.font.inter_display_bold, FontWeight.Bold),
)

/** Material's defaults in Inter, for any text that sets no style of its own. */
private val InterTypography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = InterDisplay), displayMedium = displayMedium.copy(fontFamily = InterDisplay),
        displaySmall = displaySmall.copy(fontFamily = InterDisplay), headlineLarge = headlineLarge.copy(fontFamily = InterDisplay),
        headlineMedium = headlineMedium.copy(fontFamily = InterDisplay), headlineSmall = headlineSmall.copy(fontFamily = InterDisplay),
        titleLarge = titleLarge.copy(fontFamily = InterDisplay), titleMedium = titleMedium.copy(fontFamily = Inter),
        titleSmall = titleSmall.copy(fontFamily = Inter), bodyLarge = bodyLarge.copy(fontFamily = Inter),
        bodyMedium = bodyMedium.copy(fontFamily = Inter), bodySmall = bodySmall.copy(fontFamily = Inter),
        labelLarge = labelLarge.copy(fontFamily = Inter), labelMedium = labelMedium.copy(fontFamily = Inter),
        labelSmall = labelSmall.copy(fontFamily = Inter),
    )
}

object Type {
    /** Tabular figures, so counts and versions line up and never jitter while they animate. */
    private const val TNUM = "tnum"

    val largeTitle = TextStyle(fontFamily = InterDisplay, fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.9).sp)
    val display = TextStyle(fontFamily = InterDisplay, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.9).sp, fontFeatureSettings = TNUM)
    val hero = TextStyle(fontFamily = InterDisplay, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.7).sp)
    val title = TextStyle(fontFamily = InterDisplay, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.45).sp, fontFeatureSettings = TNUM)
    val titleSm = TextStyle(fontFamily = Inter, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
    val body = TextStyle(fontFamily = Inter, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.15).sp)
    val bodySm = TextStyle(fontFamily = Inter, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.05).sp)
    val label = TextStyle(fontFamily = Inter, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.05).sp, fontFeatureSettings = TNUM)
    val overline = TextStyle(fontFamily = Inter, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp)
    /** Versions: the regular face with tabular digits, which reads cleaner than monospace. */
    val version = TextStyle(fontFamily = Inter, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, fontFeatureSettings = TNUM)
    val mono = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontFamily = FontFamily.Monospace)
}

/**
 * Every spring in the app comes from here, so motion feels like one system: [snappy] for
 * things that follow a tap, [smooth] for layout and indicators, [bouncy] for small rewards,
 * [slow] for charts and ambient colour. [front] and [back] move the two ends of a liquid thumb:
 * the front gets there first and the back catches up, so in between it stretches.
 */
object Motion {
    fun <T> snappy() = spring<T>(dampingRatio = 0.82f, stiffness = 520f)
    fun <T> smooth() = spring<T>(dampingRatio = 0.9f, stiffness = 320f)
    fun <T> bouncy() = spring<T>(dampingRatio = 0.6f, stiffness = 420f)
    fun <T> slow() = spring<T>(dampingRatio = 0.92f, stiffness = 60f)
    fun <T> front() = spring<T>(dampingRatio = 0.72f, stiffness = 560f)
    fun <T> back() = spring<T>(dampingRatio = 0.86f, stiffness = 220f)

    /** Starts fast and settles for a long time, like a sheet of glass losing speed. */
    val Glide = CubicBezierEasing(0.2f, 0.9f, 0.1f, 1f)
}

@Composable
fun TechStackTheme(content: @Composable () -> Unit) {
    val p = if (isSystemInDarkTheme()) DarkPalette else LightPalette
    val scheme = if (p.dark) {
        darkColorScheme(primary = p.accent, background = p.bg, surface = p.surface, onSurface = p.text, onBackground = p.text, surfaceContainer = p.surfaceHigh, outline = p.stroke)
    } else {
        lightColorScheme(primary = p.accent, background = p.bg, surface = p.surface, onSurface = p.text, onBackground = p.text, surfaceContainer = p.surfaceHigh, outline = p.stroke)
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = InterTypography) {
            val light = remember(p) { TouchLight(p.touch) }
            CompositionLocalProvider(LocalIndication provides light, content = content)
        }
    }
}

/** One hue per framework: muted enough to sit quietly as a dot, distinct enough to tell apart. */
fun frameworkColor(id: String): Color = when (id) {
    "flutter" -> Color(0xFF5AA9E6)
    "react_native" -> Color(0xFF4CC2CF)
    "native" -> Color(0xFF6DBE8A)
    "unity" -> Color(0xFFA9A9B4)
    "unreal" -> Color(0xFF8C8C9A)
    "godot" -> Color(0xFF6390CF)
    "cocos" -> Color(0xFF5DB894)
    "dotnet", "dotnet_maui" -> Color(0xFF9883E0)
    "nativescript" -> Color(0xFF7488F0)
    "capacitor" -> Color(0xFF6497F0)
    "cordova" -> Color(0xFF86A2CF)
    "qt" -> Color(0xFF85BC67)
    "python" -> Color(0xFFDDBB57)
    "compose_multiplatform" -> Color(0xFFAA8CEB)
    "twa" -> Color(0xFFD993B4)
    "libgdx" -> Color(0xFFDE8E7E)
    else -> Color(0xFFDDA273)
}
