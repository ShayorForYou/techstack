package dev.techstack.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import dev.techstack.ui.theme.Palette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.pow

// ───────────────────────────── touch ─────────────────────────────

/**
 * How everything answers a touch: light wells up under the finger and spreads as a soft ring to
 * the edges of the element, never past its shape, then fades. Keyboard focus lights the whole
 * shape. Installed as the app's indication, so every clickable gets it.
 */
data class TouchLight(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, color)

    private class Node(private val source: InteractionSource, private val color: Color) : Modifier.Node(), DrawModifierNode {
        private val shown = Animatable(0f)
        private val spread = Animatable(1f)
        private var from = Offset.Unspecified

        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collectLatest { touch ->
                    when (touch) {
                        is PressInteraction.Press -> {
                            from = touch.pressPosition
                            spread.snapTo(0f)
                            // Not tied to the press: a quick tap still sends its ring all the way out.
                            this@Node.coroutineScope.launch { spread.animateTo(1f, tween(520, easing = LinearOutSlowInEasing)) }
                            shown.animateTo(1f, tween(90))
                        }
                        is FocusInteraction.Focus -> {
                            spread.snapTo(1f)
                            shown.animateTo(1f, tween(90))
                        }
                        is PressInteraction.Release -> {
                            shown.animateTo(1f, tween(60))
                            shown.animateTo(0f, tween(480))
                        }
                        is PressInteraction.Cancel, is FocusInteraction.Unfocus -> shown.animateTo(0f, tween(200))
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            drawTouchLight(color, shown.value, spread.value, from)
        }
    }
}

/** The light of a touch at [from], [strength] bright and [out] of the way to the edges. */
internal fun DrawScope.drawTouchLight(color: Color, strength: Float, out: Float, from: Offset) {
    if (strength <= 0f) return
    val at = if (from.isSpecified) from else center
    val radius = (size.maxDimension * (0.15f + 1.25f * out)).coerceAtLeast(1f)
    drawRect(
        Brush.radialGradient(
            0f to color.copy(alpha = color.alpha * 0.7f),
            0.62f to color.copy(alpha = color.alpha * 0.6f),
            0.82f to color.copy(alpha = color.alpha * (0.6f + 0.9f * (1f - out))),
            1f to color.copy(alpha = 0f),
            center = at,
            radius = radius,
        ),
        alpha = strength,
    )
}

// ───────────────────────────── lens ─────────────────────────────

/** Where a drop of glass is and how far it is [lift]ed: 0 lying on the page, 1 held up under the finger. */
class Lens(val center: Offset, val half: Size, val lift: Float) {
    val topLeft get() = Offset(center.x - half.width, center.y - half.height)
    val size get() = Size(half.width * 2, half.height * 2)
    val corner get() = CornerRadius(minOf(half.width, half.height))
}

/** Room around a control that its glass can swell and cast a shadow into, without taking part in layout. */
fun Modifier.bleed(by: Dp): Modifier = layout { measurable, constraints ->
    val b = by.roundToPx()
    val placeable = measurable.measure(constraints.offset(2 * b, 2 * b))
    layout(placeable.width - 2 * b, placeable.height - 2 * b) { placeable.place(-b, -b) }
}

/**
 * Lays a capsule of glass over whatever this element draws, at [lens] (in this element's own
 * coordinates). What is under it bends towards the rim and splits slightly into colours, light
 * catches two opposite corners of the edge, and it casts a soft shadow. The more it is lifted, the
 * more it bends and magnifies. Read while drawing only, so moving it recomposes nothing.
 *
 * Needs Android 13; before that [drawThumb] gives the drop a plain edge and shadow instead.
 */
@Composable
fun Modifier.glassLens(p: Palette, lens: Density.(Size) -> Lens): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val effect = remember { LensEffect() }
    return graphicsLayer { renderEffect = effect.of(lens(size), p, this) }
}

private fun rimOf(p: Palette) = if (p.dark) 0.6f else 0.9f

private fun edgeOf(p: Palette) = Brush.linearGradient(
    listOf(Color.White.copy(alpha = if (p.dark) 0.3f else 1f), Color.White.copy(alpha = if (p.dark) 0.05f else 0.45f), Color.White.copy(alpha = if (p.dark) 0.17f else 0.95f)),
)

/** The body of a drop of glass, drawn under the lens: frosted while it lies still, clear when lifted. */
fun DrawScope.drawThumb(lens: Lens, color: Color, p: Palette, clear: Float) {
    val old = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
    if (old) {
        for (i in 1..3) {
            val grow = i * 1.2.dp.toPx()
            drawRoundRect(
                p.shade.copy(alpha = p.shade.alpha * 0.16f),
                lens.topLeft - Offset(grow, grow - 1.dp.toPx()),
                Size(lens.size.width + 2 * grow, lens.size.height + 2 * grow),
                CornerRadius(lens.corner.x + grow),
            )
        }
    }
    val alpha = color.alpha * (1f + (clear - 1f) * lens.lift.coerceIn(0f, 1f))
    // Frosted a little thicker at the top and bottom than across the middle, as a lens is.
    drawRoundRect(
        Brush.verticalGradient(
            0f to color.copy(alpha = alpha),
            0.5f to color.copy(alpha = alpha * 0.82f),
            1f to color.copy(alpha = alpha),
            startY = lens.topLeft.y,
            endY = lens.topLeft.y + lens.size.height,
        ),
        lens.topLeft, lens.size, lens.corner,
    )
    if (old) drawRoundRect(edgeOf(p), lens.topLeft, lens.size, lens.corner, style = Stroke(1.dp.toPx()))
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LensEffect {
    private val shader = RuntimeShader(SOURCE)

    fun of(lens: Lens, p: Palette, density: Density): androidx.compose.ui.graphics.RenderEffect = with(density) {
        val lift = lens.lift.coerceIn(0f, 1f)
        shader.setFloatUniform("box", lens.center.x, lens.center.y, lens.half.width, lens.half.height)
        shader.setFloatUniform("edge", (5.dp + 6.dp * lift).toPx())
        shader.setFloatUniform("bend", (1.dp + 8.dp * lift).toPx())
        shader.setFloatUniform("zoom", 1f + 0.12f * lift)
        shader.setFloatUniform("rim", rimOf(p) * (0.75f + 0.25f * lift))
        shader.setFloatUniform("line", 1.25.dp.toPx())
        shader.setFloatUniform("spread", (4.dp + 3.dp * lift).toPx())
        shader.setColorUniform("shade", p.shade.toArgb())
        // The effect copies the uniforms when it is made, so each frame needs its own.
        RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }

    private companion object {
        const val SOURCE = """
            uniform shader content;
            uniform float4 box;     // centre, half size
            uniform float edge;     // how far in from the rim the glass curves
            uniform float bend;     // how far the rim pulls what is under it
            uniform float zoom;
            uniform float rim;
            uniform float line;
            uniform float spread;
            layout(color) uniform half4 shade;

            float away(float2 p) {
                float r = min(box.z, box.w);
                float2 q = abs(p) - box.zw + r;
                return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
            }

            half4 main(float2 xy) {
                float2 p = xy - box.xy;
                float d = away(p);

                // Outside it: the page, under a soft shadow that falls a little downwards.
                half4 out4 = content.eval(xy);
                float s = 1.0 - smoothstep(-spread, spread, away(p - float2(0.0, spread * 0.3)));
                s = s * s * shade.a;
                out4 = half4(shade.rgb, 1.0) * half(s) + out4 * half(1.0 - s);
                if (d > 1.0) return out4;

                // Inside it: flat in the middle, curving down towards the rim.
                float2 n = float2(away(p + float2(1.0, 0.0)) - away(p - float2(1.0, 0.0)),
                                  away(p + float2(0.0, 1.0)) - away(p - float2(0.0, 1.0)));
                n = n / max(length(n), 0.001);
                float t = clamp(1.0 + d / edge, 0.0, 1.0);
                float curve = 1.0 - sqrt(max(1.0 - t * t, 0.0));
                float2 base = box.xy + p / zoom;
                float2 pull = n * curve * bend;
                half4 c = content.eval(base - pull);
                c.r = content.eval(base - pull * 0.80).r;
                c.b = content.eval(base - pull * 1.20).b;
                c.a = max(c.a, max(c.r, max(c.g, c.b)));

                // Light along the rim, strongest at the corners facing it and facing away.
                float facing = dot(n, float2(-0.5, -0.86));
                float glint = smoothstep(-line, -line * 0.25, d) * (0.16 + 0.84 * facing * facing);
                float sheen = t * t * max(facing, 0.0) * 0.16;
                half h = half(clamp((glint + sheen) * rim, 0.0, 1.0));
                c = c * (1.0 - h) + half4(h);
                return mix(c, out4, half(smoothstep(-0.5, 0.5, d)));
            }
        """
    }
}

// ───────────────────────────── water ─────────────────────────────

/** One kind of ripple: how far it bends what it passes, how wide its crest is, how far and how long it runs. */
class Splash(val push: Dp, val crest: Dp, val reach: Dp, val millis: Int) {
    companion object {
        /** A choice that changes the whole page: runs across it. */
        val Page = Splash(push = 9.dp, crest = 48.dp, reach = 640.dp, millis = 1100)

        /** A choice made in one control: stays around it. */
        val Control = Splash(push = 4.dp, crest = 20.dp, reach = 130.dp, millis = 750)
    }
}

private const val WAVES = 4

/**
 * The page as the surface of water. A [drop] sends a ring outwards that bends everything it
 * passes and catches a little light on its crest, then dies away. While nothing moves there is no
 * effect on the page at all, so it costs nothing at rest.
 *
 * The bending needs a runtime shader (Android 13+). Older versions simply go without it.
 */
@Stable
class Water internal constructor(private val scope: CoroutineScope) {
    internal class Wave {
        var at = Offset.Zero
        var splash = Splash.Control
        val time = mutableFloatStateOf(1f)
        var job: Job? = null
    }

    private val waves = List(WAVES) { Wave() }
    private var next = 0
    internal var surface: LayoutCoordinates? = null
    private val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) WaterEffect() else null

    /** Starts a ripple at [at], a point inside the element placed at [from]. */
    fun drop(from: LayoutCoordinates?, at: Offset, splash: Splash) {
        val page = surface?.takeIf { it.isAttached } ?: return
        if (effect == null || from == null || !from.isAttached) return
        val wave = waves[next]
        next = (next + 1) % WAVES
        wave.job?.cancel()
        wave.at = page.localPositionOf(from, at)
        wave.splash = splash
        wave.job = scope.launch {
            animate(0f, 1f, animationSpec = tween(splash.millis, easing = LinearEasing)) { t, _ -> wave.time.floatValue = t }
        }
    }

    internal fun render(size: Size, density: Density): androidx.compose.ui.graphics.RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || effect == null) return null
        if (waves.all { it.time.floatValue >= 1f } || size.minDimension < 1f) return null
        return effect.of(waves, size, density)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class WaterEffect {
    private val shader = RuntimeShader(SOURCE)
    private val rings = FloatArray(WAVES * 4)
    private val crests = FloatArray(WAVES)

    fun of(waves: List<Water.Wave>, size: Size, density: Density): androidx.compose.ui.graphics.RenderEffect = with(density) {
        waves.forEachIndexed { i, w ->
            val t = w.time.floatValue
            // Quick to leave, slower as it widens; it swells in, then loses its strength as it goes.
            val swell = (t / 0.10f).coerceAtMost(1f)
            rings[i * 4] = w.at.x
            rings[i * 4 + 1] = w.at.y
            rings[i * 4 + 2] = w.splash.reach.toPx() * (1f - (1f - t).pow(1.5f))
            rings[i * 4 + 3] = w.splash.push.toPx() * swell * (1f - t).pow(1.3f)
            crests[i] = w.splash.crest.toPx() * (0.6f + 0.4f * t)
        }
        shader.setFloatUniform("ring", rings)
        shader.setFloatUniform("crest", crests)
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("shine", 0.085f / 10.dp.toPx())
        RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }

    private companion object {
        const val SOURCE = """
            uniform shader content;
            uniform float4 ring[4];   // centre, radius, strength in px
            uniform float crest[4];
            uniform float2 size;
            uniform float shine;

            half4 at(float2 p) { return content.eval(clamp(p, float2(0.5), size - 0.5)); }

            half4 main(float2 p) {
                float2 push = float2(0.0);
                float light = 0.0;
                for (int i = 0; i < 4; i++) {
                    float2 d = p - ring[i].xy;
                    float r = max(length(d), 0.001);
                    float u = (r - ring[i].z) / crest[i];
                    float slope = u * exp(-u * u) * 2.33 * ring[i].w;
                    push += d / r * slope;
                    light -= slope * dot(d / r, float2(0.5, 0.86));
                }
                // More light than shade: a dark trough would look like a smudge on the page.
                light = light > 0.0 ? light : light * 0.35;
                // Red and blue bend a little less and more than green, as they do in glass.
                half4 c = at(p - push);
                c.r = at(p - push * 0.88).r;
                c.b = at(p - push * 1.12).b;
                c.rgb = clamp(c.rgb + half(light * shine), half3(0.0), half3(c.a));
                return c;
            }
        """
    }
}

/** The page's water, for any control to drop a ripple into. */
val LocalWater = staticCompositionLocalOf<Water?> { null }

@Composable
fun rememberWater(): Water {
    val scope = rememberCoroutineScope()
    return remember(scope) { Water(scope) }
}

/** Makes this element the surface that ripples run over. */
fun Modifier.water(water: Water): Modifier = this
    .onPlaced { water.surface = it }
    .graphicsLayer { renderEffect = water.render(size, this) }

/** Remembers where an element is on the page, so a ripple can start from it. */
class Place {
    var at: LayoutCoordinates? = null

    /** A ripple from the point [x], [y] of the way across the element. */
    fun drop(water: Water?, splash: Splash, x: Float = 0.5f, y: Float = 0.5f) {
        val here = at?.takeIf { it.isAttached } ?: return
        water?.drop(here, Offset(here.size.width * x, here.size.height * y), splash)
    }

    /** A ripple from [point], in the element's own coordinates. */
    fun dropAt(water: Water?, splash: Splash, point: Offset) {
        val here = at?.takeIf { it.isAttached } ?: return
        water?.drop(here, point, splash)
    }
}

fun Modifier.place(place: Place): Modifier = onPlaced { place.at = it }
