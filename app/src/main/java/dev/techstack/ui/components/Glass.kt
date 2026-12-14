package dev.techstack.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.techstack.ui.theme.Palette
import kotlin.math.roundToInt

/**
 * Liquid Glass, for Compose.
 *
 * The page is recorded once into a [Backdrop] layer. Each piece of glass redraws the part of
 * that layer it covers through one GPU effect: a blur, then a lens that bends light near the
 * rim. Nothing is copied to a bitmap and the page is never composed or recorded twice.
 *
 * The cost is per glass pixel, so glass is only for the few controls that float above the
 * content, never for list rows.
 *
 * - Android 13+: blur and refraction. - Android 12: blur. - Older: a nearly opaque fill.
 */
@Stable
class Backdrop internal constructor(internal val layer: GraphicsLayer) {
    internal var coordinates: LayoutCoordinates? = null
}

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

private val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Marks the content that glass floats over. Glass must be a later sibling, never a descendant. */
fun Modifier.backdropSource(backdrop: Backdrop): Modifier =
    if (!canBlur) this else this
        .onPlaced { backdrop.coordinates = it }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        }

/**
 * A pane of glass over [backdrop]. [radius] unspecified means a capsule. [observe] is called
 * while drawing: it should read whatever scroll state moves the content underneath, so the
 * glass refreshes on exactly the frames where that content moves and no others.
 */
fun Modifier.glass(backdrop: Backdrop, p: Palette, radius: Dp = Dp.Unspecified, observe: () -> Unit = {}): Modifier =
    this then GlassElement(backdrop, p, radius, observe)

private class GlassElement(
    val backdrop: Backdrop,
    val palette: Palette,
    val radius: Dp,
    val observe: () -> Unit,
) : ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(backdrop, palette, radius, observe)

    override fun update(node: GlassNode) {
        node.backdrop = backdrop
        node.palette = palette
        node.radius = radius
        node.observe = observe
    }

    override fun equals(other: Any?) = other is GlassElement && other.backdrop === backdrop &&
        other.palette == palette && other.radius == radius && other.observe === observe

    override fun hashCode() = (backdrop.hashCode() * 31 + palette.hashCode()) * 31 + radius.hashCode()
}

private class GlassNode(
    var backdrop: Backdrop,
    var palette: Palette,
    var radius: Dp,
    var observe: () -> Unit,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var layer: GraphicsLayer? = null
    private var offset by mutableStateOf(Offset.Zero)

    // Rebuilt only when the pane changes size, so scrolling under still glass allocates no effects.
    private var builtSize = Size.Unspecified
    private var builtRadius = -1f
    private val outline = Path()
    private var lens: Any? = null

    override fun onAttach() {
        if (canBlur) layer = requireGraphicsContext().createGraphicsLayer()
    }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        builtSize = Size.Unspecified
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val source = backdrop.coordinates?.takeIf { it.isAttached } ?: return
        offset = source.localPositionOf(coordinates, Offset.Zero)
    }

    override fun ContentDrawScope.draw() {
        val r = (if (radius == Dp.Unspecified) size.minDimension / 2 else radius.toPx()).coerceAtMost(size.minDimension / 2)
        val pane = layer
        if (size != builtSize || r != builtRadius) {
            builtSize = size
            builtRadius = r
            outline.rewind()
            outline.addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(r)))
            if (pane != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                pane.renderEffect = effect(r, BlurRadius.toPx(), LensDepth.toPx(), LensBend.toPx(), size).asComposeRenderEffect()
            }
        }
        if (pane != null) {
            observe()
            val o = offset
            val source = backdrop.layer
            pane.record(size = IntSize(size.width.roundToInt(), size.height.roundToInt())) {
                translate(-o.x, -o.y) { drawLayer(source) }
            }
            clipPath(outline) { drawLayer(pane) }
        }

        val corner = CornerRadius(r)
        val dark = palette.dark
        drawRoundRect(if (pane != null) palette.glass else palette.raised.copy(alpha = 0.96f), cornerRadius = corner)
        // Light pools along the top, then catches the rim: bright above, faint at the sides, a glint below.
        drawRoundRect(
            Brush.verticalGradient(0f to Color.White.copy(alpha = if (dark) 0.07f else 0.35f), 0.55f to Color.Transparent),
            cornerRadius = corner,
        )
        val w = 1.dp.toPx()
        // White rims vanish on white pages, so light glass also gets a faint contact line.
        if (!dark) drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(-w / 2, -w / 2), Size(size.width + w, size.height + w), CornerRadius(r + w / 2), Stroke(w))
        drawRoundRect(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = if (dark) 0.42f else 0.95f),
                0.35f to Color.White.copy(alpha = if (dark) 0.10f else 0.45f),
                0.7f to Color.White.copy(alpha = if (dark) 0.06f else 0.35f),
                1f to Color.White.copy(alpha = if (dark) 0.28f else 0.85f),
                start = Offset.Zero, end = Offset(size.width.coerceAtMost(size.height * 3), size.height),
            ),
            topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w),
            cornerRadius = CornerRadius(r - w / 2), style = Stroke(w),
        )
        drawContent()
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun effect(r: Float, blur: Float, depth: Float, bend: Float, size: Size): RenderEffect {
        val soft = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return soft
        val shader = (lens as? RuntimeShader) ?: RuntimeShader(LENS).also { lens = it }
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("radius", r)
        shader.setFloatUniform("depth", depth)
        shader.setFloatUniform("bend", bend)
        return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"), soft)
    }
}

private val BlurRadius = 7.dp
private val LensDepth = 18.dp
private val LensBend = 26.dp

/**
 * A rounded slab with a curved rim. The flat middle passes light straight through; within
 * `depth` of the edge the surface curves and samples are pulled inwards, as through a lens,
 * with red and blue bending by slightly different amounts. Colour is lifted a little throughout.
 */
private const val LENS = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float depth;
uniform float bend;

half4 vivid(half4 c) {
    half l = dot(c.rgb, half3(0.2126, 0.7152, 0.0722));
    return half4(clamp(mix(half3(l), c.rgb, 1.45), 0.0, 1.0), c.a);
}

half4 main(float2 at) {
    float2 p = at - size * 0.5;
    float2 q = abs(p) - (size * 0.5 - radius);
    float2 k = max(q, 0.0);
    float inside = radius - length(k) - min(max(q.x, q.y), 0.0);
    if (inside >= depth) return vivid(content.eval(at));
    float t = 1.0 - clamp(inside / depth, 0.0, 1.0);
    float push = (1.0 - sqrt(1.0 - t * t)) * bend;
    float2 n = (q.x > 0.0 && q.y > 0.0) ? normalize(k) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    n *= float2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    half4 c = content.eval(at - n * push);
    c.r = content.eval(at - n * push * 0.88).r;
    c.b = content.eval(at - n * push * 1.12).b;
    return vivid(c);
}
"""
