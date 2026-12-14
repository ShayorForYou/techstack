package dev.techstack.ui.theme

import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Quiet, near-neutral surfaces and one accent. Icons and frameworks bring the colour, and the
 * [glass] that floats above picks it up from whatever passes underneath.
 */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val raised: Color,
    /** The tint laid over a blurred backdrop: enough to keep labels readable on any content. */
    val glass: Color,
    val stroke: Color,
    val strokeStrong: Color,
    val text: Color,
    val textDim: Color,
    val textFaint: Color,
    val accent: Color,
    val accent2: Color,
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF060709),
    surface = Color(0xFF15161A),
    surfaceHigh = Color(0xFF24262C),
    raised = Color(0xFF1E2025),
    glass = Color(0xFF16181D).copy(alpha = 0.58f),
    stroke = Color.White.copy(alpha = 0.07f),
    strokeStrong = Color.White.copy(alpha = 0.14f),
    text = Color(0xFFF5F5F7),
    textDim = Color(0xFFA6A8B0),
    textFaint = Color(0xFF82858F),
    accent = Color(0xFF4C9DFF),
    accent2 = Color(0xFF62D9C4),
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFF2F2F7),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFE6E7EC),
    raised = Color(0xFFFFFFFF),
    glass = Color(0xFFFAFAFC).copy(alpha = 0.62f),
    stroke = Color.Black.copy(alpha = 0.07f),
    strokeStrong = Color.Black.copy(alpha = 0.13f),
    text = Color(0xFF0B0B0F),
    textDim = Color(0xFF55575F),
    textFaint = Color(0xFF73767F),
    accent = Color(0xFF0068E0),
    accent2 = Color(0xFF0B9A86),
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

val palette: Palette
    @Composable @ReadOnlyComposable get() = LocalPalette.current

object Type {
    /** Tabular figures, so counts and versions line up and never jitter while they animate. */
    private const val TNUM = "tnum"

    val largeTitle = TextStyle(fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
    val display = TextStyle(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.6).sp, fontFeatureSettings = TNUM)
    val hero = TextStyle(fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.8).sp)
    val title = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp, fontFeatureSettings = TNUM)
    val titleSm = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp)
    val body = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal)
    val bodySm = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal)
    val label = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = TNUM)
    val overline = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
    /** Versions: the regular face with tabular digits, which reads cleaner than monospace. */
    val version = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, fontFeatureSettings = TNUM)
    val mono = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontFamily = FontFamily.Monospace)
}

/**
 * Every spring in the app comes from here, so motion feels like one system: [snappy] for
 * things that follow a tap, [smooth] for layout and indicators, [bouncy] for small rewards,
 * [slow] for charts and ambient colour.
 */
object Motion {
    fun <T> snappy() = spring<T>(dampingRatio = 0.82f, stiffness = 520f)
    fun <T> smooth() = spring<T>(dampingRatio = 0.9f, stiffness = 320f)
    fun <T> bouncy() = spring<T>(dampingRatio = 0.6f, stiffness = 420f)
    fun <T> slow() = spring<T>(dampingRatio = 0.92f, stiffness = 60f)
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
        MaterialTheme(colorScheme = scheme) {
            val press = remember(p) { PressHighlight(if (p.dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.06f)) }
            CompositionLocalProvider(LocalIndication provides press, content = content)
        }
    }
}

/** Rows light up under a finger and fade out after it, in place of a ripple. */
private class PressHighlight(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, color)
    override fun equals(other: Any?) = other is PressHighlight && other.color == color
    override fun hashCode() = color.hashCode()

    private class Node(private val source: InteractionSource, private val color: Color) : Modifier.Node(), DrawModifierNode {
        private val level = Animatable(0f)

        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collectLatest {
                    when (it) {
                        is PressInteraction.Press -> level.animateTo(1f, tween(60))
                        is PressInteraction.Release -> {
                            // A quick tap still gets to flash.
                            if (level.value < 1f) level.animateTo(1f, tween(60))
                            level.animateTo(0f, tween(320))
                        }
                        is PressInteraction.Cancel -> level.animateTo(0f, tween(160))
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            if (level.value > 0f) drawRect(color.copy(alpha = color.alpha * level.value))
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
