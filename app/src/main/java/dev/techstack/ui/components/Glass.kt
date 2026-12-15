package dev.techstack.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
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
 * Liquid Glass, for Compose. Two materials:
 *
 * - [glass]: real glass for the few controls that float above the content. The page is recorded
 *   once into a [Backdrop] layer, and each pane redraws the part it covers through one GPU
 *   effect: a blur, then a lens that bends light near the rim and splits it slightly into colours.
 *   Nothing is copied to a bitmap and the page is never composed or recorded twice. The cost is
 *   per glass pixel, so it is never used for list rows.
 * - [sheet] and [groupCell]: thin glass the page shows through, for cards and rows.
 *   Only a translucent fill and a lit rim, cached per size: as cheap as a flat card.
 *
 * Android 13+: blur and refraction. Android 12: blur. Older: a nearly opaque fill.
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
 * A pane of glass over [backdrop]. [radius] unspecified means a capsule. [tint] colours the glass
 * for a prominent control. [observe] is called while drawing: it should read whatever scroll state
 * moves the content underneath, so the glass refreshes on exactly the frames where that content
 * moves and no others.
 */
fun Modifier.glass(
    backdrop: Backdrop,
    p: Palette,
    radius: Dp = Dp.Unspecified,
    tint: Color = Color.Unspecified,
    observe: () -> Unit = {},
): Modifier = this then GlassElement(backdrop, p, radius, tint, observe)

private class GlassElement(
    val backdrop: Backdrop,
    val palette: Palette,
    val radius: Dp,
    val tint: Color,
    val observe: () -> Unit,
) : ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(backdrop, palette, radius, tint, observe)

    override fun update(node: GlassNode) {
        node.backdrop = backdrop
        node.palette = palette
        node.radius = radius
        node.tint = tint
        node.observe = observe
    }

    override fun equals(other: Any?) = other is GlassElement && other.backdrop === backdrop &&
        other.palette == palette && other.radius == radius && other.tint == tint && other.observe === observe

    override fun hashCode() = ((backdrop.hashCode() * 31 + palette.hashCode()) * 31 + radius.hashCode()) * 31 + tint.hashCode()
}

private class GlassNode(
    var backdrop: Backdrop,
    var palette: Palette,
    var radius: Dp,
    var tint: Color,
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
                val depth = LensDepth.toPx().coerceAtMost(size.minDimension / 2)
                pane.renderEffect = effect(r, BlurRadius.toPx(), depth, LensBend.toPx(), size).asComposeRenderEffect()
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
        val p = palette
        val dark = p.dark
        drawRoundRect(if (pane != null) p.glass else p.raised.copy(alpha = 0.96f), cornerRadius = corner)
        if (tint != Color.Unspecified) drawRoundRect(tint.copy(alpha = tint.alpha * 0.82f), cornerRadius = corner)
        // Light pools along the top and gathers again in the bottom of the slab, as in thick glass.
        drawRoundRect(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (dark) 0.09f else 0.42f),
                0.5f to Color.Transparent,
                0.82f to Color.Transparent,
                1f to Color.White.copy(alpha = if (dark) 0.05f else 0.22f),
            ),
            cornerRadius = corner,
        )
        val w = 1.dp.toPx()
        // White rims vanish on white pages, so light glass also gets a faint contact line.
        if (!dark) drawRoundRect(p.contact.copy(alpha = 0.10f), Offset(-w / 2, -w / 2), Size(size.width + w, size.height + w), CornerRadius(r + w / 2), Stroke(w))
        // The rim: bright where it faces the light, top left and bottom right, faint along the sides.
        drawRoundRect(
            Brush.linearGradient(
                0f to Color.White.copy(alpha = if (dark) 0.46f else 0.98f),
                0.35f to Color.White.copy(alpha = if (dark) 0.10f else 0.45f),
                0.7f to Color.White.copy(alpha = if (dark) 0.06f else 0.35f),
                1f to Color.White.copy(alpha = if (dark) 0.30f else 0.88f),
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

private val BlurRadius = 8.dp
private val LensDepth = 18.dp
private val LensBend = 28.dp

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
    return half4(clamp(mix(half3(l), c.rgb, 1.5), 0.0, 1.0), c.a);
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
    c.r = content.eval(at - n * push * 0.86).r;
    c.b = content.eval(at - n * push * 1.14).b;
    return vivid(c);
}
"""

// ---- sheets ------------------------------------------------------------------------------

/**
 * A thin sheet of glass in [shape]: a translucent fill the page shows through, a soft sheen at
 * the top, and a rim lit at the top and catching a glint along the bottom. Cached per size.
 */
fun Modifier.sheet(shape: Shape, p: Palette, fill: Color = p.sheet): Modifier = this
    .clip(shape)
    .drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val w = 1.dp.toPx()
        val inner = shape.createOutline(Size(size.width - w, size.height - w), layoutDirection, this)
        val rim = Brush.verticalGradient(
            0f to p.rimLight,
            0.3f to p.rimDim,
            0.75f to p.rimDim.copy(alpha = p.rimDim.alpha * 0.6f),
            1f to p.rimLight.copy(alpha = p.rimLight.alpha * 0.55f),
        )
        val sheen = Brush.verticalGradient(0f to Color.White.copy(alpha = if (p.dark) 0.035f else 0.25f), 0.4f to Color.Transparent)
        onDrawBehind {
            drawOutline(outline, fill)
            drawOutline(outline, sheen)
            if (p.contact.alpha > 0f) drawOutline(outline, p.contact, style = Stroke(w * 2))
            translate(w / 2, w / 2) { drawOutline(inner, rim, style = Stroke(w)) }
        }
    }

val GroupRadius = 26.dp

/**
 * One cell of a glass card built from separate list items: the first and last cells round their
 * outer corners, and a hairline starting at [dividerInset] separates neighbours. The rim runs
 * unbroken down the sides: each cell strokes an outline that reaches past its own top and bottom
 * unless it is an end of the group, so only the ends of the card show an edge across.
 */
fun Modifier.groupCell(p: Palette, first: Boolean, last: Boolean, dividerInset: Dp = 66.dp): Modifier {
    val r = GroupRadius
    val shape = RoundedCornerShape(
        topStart = if (first) r else 0.dp, topEnd = if (first) r else 0.dp,
        bottomStart = if (last) r else 0.dp, bottomEnd = if (last) r else 0.dp,
    )
    return this
        .padding(horizontal = 16.dp)
        .clip(shape)
        .drawWithCache {
            val w = 1.dp.toPx()
            val rr = r.toPx()
            val reach = rr * 2
            val rim = Path().apply {
                val top = if (first) w / 2 else -reach
                val bottom = if (last) size.height - w / 2 else size.height + reach
                addRoundRect(RoundRect(Rect(w / 2, top, size.width - w / 2, bottom), CornerRadius(rr - w / 2)))
            }
            val contact = Path().apply {
                addRoundRect(RoundRect(Rect(0f, if (first) 0f else -reach, size.width, if (last) size.height else size.height + reach), CornerRadius(rr)))
            }
            val lit = when {
                first -> Brush.verticalGradient(0f to p.rimLight, 1f to p.rimDim, startY = 0f, endY = minOf(size.height, 48.dp.toPx()))
                last -> Brush.verticalGradient(0f to p.rimDim, 1f to p.rimLight.copy(alpha = p.rimLight.alpha * 0.5f), startY = size.height - minOf(size.height, 40.dp.toPx()), endY = size.height)
                else -> null
            }
            val sheen = if (first) Brush.verticalGradient(0f to Color.White.copy(alpha = if (p.dark) 0.035f else 0.25f), 1f to Color.Transparent, endY = 60.dp.toPx()) else null
            val divider = dividerInset.toPx()
            onDrawBehind {
                drawRect(p.sheet)
                if (sheen != null) drawRect(sheen)
                if (!first) drawRect(p.stroke, Offset(divider, 0f), Size(size.width - divider, w))
                if (p.contact.alpha > 0f) drawPath(contact, p.contact, style = Stroke(w * 2))
                if (lit != null) drawPath(rim, lit, style = Stroke(w)) else drawPath(rim, p.rimDim, style = Stroke(w))
            }
        }
}

// ---- page --------------------------------------------------------------------------------

/** The page: plain, with a faint lift of light at the top. */
fun Modifier.page(p: Palette): Modifier = this.drawWithCache {
    val brush = Brush.verticalGradient(0f to p.bgTop, 0.45f to p.bg, startY = 0f, endY = size.height)
    onDrawBehind { drawRect(brush) }
}
