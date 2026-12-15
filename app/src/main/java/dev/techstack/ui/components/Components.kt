package dev.techstack.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import dev.techstack.ui.VisualSource
import dev.techstack.ui.theme.Motion
import dev.techstack.ui.theme.Type
import dev.techstack.ui.theme.palette
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

// ---- shared element ------------------------------------------------------------------------

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalAnimScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val IconBounds = BoundsTransform { _, _ -> spring(dampingRatio = 0.8f, stiffness = 320f) }

/** The icon flies between the list row and the detail hero. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedIcon(key: String): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val anim = LocalAnimScope.current ?: return this
    return with(shared) {
        this@sharedIcon.sharedElement(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = anim,
            boundsTransform = IconBounds,
        )
    }
}

/** An app's icon, with a shimmer in its place until it has loaded. */
@Composable
fun AppIcon(packageName: String, visuals: VisualSource, size: Dp, modifier: Modifier = Modifier, sharedKey: String? = null) {
    val visual by produceState(visuals.cachedVisual(packageName), packageName) {
        if (value == null) value = visuals.loadVisual(packageName)
    }
    val sharedMod = if (sharedKey != null) Modifier.sharedIcon(sharedKey) else Modifier
    Box(modifier.then(sharedMod).size(size)) {
        val v = visual
        if (v != null) {
            Image(v.icon, contentDescription = null, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().shimmer(RoundedCornerShape(size * 0.3f)))
        }
    }
}

// ---- controls -----------------------------------------------------------------------------

/** Dissolves content at whichever side has more to scroll to, instead of slicing it off. */
private fun Modifier.fadingEdges(scroll: ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = if (scroll.maxValue in 1 until Int.MAX_VALUE) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
    .drawWithContent {
        drawContent()
        val w = 28.dp.toPx()
        val before = (scroll.value / w).coerceIn(0f, 1f)
        val after = if (scroll.maxValue == Int.MAX_VALUE) 0f else ((scroll.maxValue - scroll.value) / w).coerceIn(0f, 1f)
        if (before > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1f - before), Color.Black), 0f, w), size = Size(w, size.height), blendMode = BlendMode.DstIn)
        if (after > 0f) {
            val x = size.width - w
            drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - after)), x, size.width), Offset(x, 0f), Size(w, size.height), blendMode = BlendMode.DstIn)
        }
    }

/** How much a liquid thumb swells when it is lifted. */
private val ThumbGrow = 3.dp

/** Parks the lens off the content while there is nothing to place it on. */
private val Parked = Lens(Offset(-10_000f, -10_000f), Size(1f, 1f), 0f)

/**
 * A row of options with one drop of glass that flows between them. Choosing another sends it
 * across as liquid: its front leaves first and its back catches up, so it stretches on the way,
 * lifts off the page and bends and magnifies what it passes, then settles into the new option.
 * All of it is read while drawing: moving it never recomposes anything. The row scrolls itself to
 * keep the [selected] option in view.
 */
@Composable
fun LiquidPillRow(
    count: Int,
    selected: Int,
    modifier: Modifier = Modifier,
    contentPadding: Dp = 20.dp,
    spacing: Dp = 4.dp,
    item: @Composable (index: Int) -> Unit,
) {
    val p = palette
    val bounds = remember { mutableStateMapOf<Int, Rect>() }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val front = remember { Animatable(selected.toFloat()) }
    val back = remember { Animatable(selected.toFloat()) }
    LaunchedEffect(selected) {
        coroutineScope {
            launch { front.animateTo(selected.toFloat(), Motion.front()) }
            launch { back.animateTo(selected.toFloat(), Motion.back()) }
        }
    }
    LaunchedEffect(selected, bounds[selected], scroll.viewportSize) {
        val r = bounds[selected] ?: return@LaunchedEffect
        val pad = with(density) { contentPadding.toPx() }
        val target = (r.left + pad + r.width / 2 - scroll.viewportSize / 2f).toInt().coerceIn(0, scroll.maxValue)
        scroll.animateScrollTo(target, Motion.smooth())
    }

    fun edge(pos: Float, left: Boolean): Float? {
        val last = (count - 1).coerceAtLeast(0)
        val c = pos.coerceIn(0f, last.toFloat())
        val i = c.toInt()
        val f = c - i
        val a = bounds[i] ?: return null
        val b = bounds[minOf(i + 1, last)] ?: a
        return if (left) lerp(a.left, b.left, f) else lerp(a.right, b.right, f)
    }

    fun Density.lens(): Lens? {
        val start = minOf(front.value, back.value)
        val end = maxOf(front.value, back.value)
        val l = edge(start, left = true) ?: return null
        val r = edge(end, left = false) ?: return null
        val row = bounds[0] ?: return null
        val stretch = (end - start).coerceIn(0f, 1f)
        val lift = (stretch * 2.5f).coerceAtMost(1f)
        val grow = ThumbGrow.toPx() * lift
        val half = row.height / 2
        return Lens(Offset((l + r) / 2, row.top + half), Size((r - l) / 2 + grow, half * (1f - 0.16f * stretch) + grow), lift * 0.9f)
    }

    Row(
        modifier
            .fadingEdges(scroll)
            .horizontalScroll(scroll)
            .padding(horizontal = contentPadding)
            .glassLens(p) { lens() ?: Parked }
            .drawBehind { lens()?.let { drawThumb(it, p.thumb, p, clear = 0.45f) } },
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until count) {
            key(i) {
                Box(
                    Modifier.onPlaced { c ->
                        val r = Rect(c.positionInParent(), c.size.toSize())
                        if (bounds[i] != r) bounds[i] = r
                    },
                ) { item(i) }
            }
        }
    }
    // Forget options that went away, so the thumb never aims at a stale slot.
    LaunchedEffect(count) { bounds.keys.filter { it >= count }.forEach { bounds.remove(it) } }
}

/** A round glass button. It swells under the finger and lights up from where it is touched. */
@Composable
fun GlassButton(
    icon: ImageVector,
    contentDescription: String,
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    observe: () -> Unit = {},
) {
    val p = palette
    Box(
        modifier
            .size(size)
            .bouncyClickable(scaleDown = 1.12f, haptic = true, light = CircleShape, onClick = onClick)
            .glass(backdrop, p, observe = observe),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = contentDescription, tint = p.text, modifier = Modifier.size(22.dp)) }
}

// ---- small pieces --------------------------------------------------------------------------

/** A small capsule of glass holding a version. */
@Composable
fun VersionPill(text: String, modifier: Modifier = Modifier) {
    val p = palette
    // Every version wears the same colour, whatever app or framework it belongs to.
    Text(
        text,
        style = Type.version.copy(fontWeight = FontWeight.Medium),
        color = p.accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .sheet(CircleShape, p, fill = p.accent.copy(alpha = if (p.dark) 0.14f else 0.10f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
fun AnimatedCount(value: Int, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val shown by animateIntAsState(value, tween(900, easing = FastOutSlowInEasing), label = "count")
    Text("$shown", style = style, color = color, modifier = modifier, maxLines = 1)
}

/** A spinning arc; animates in the draw phase only. */
@Composable
fun Spinner(color: Color, modifier: Modifier = Modifier, size: Dp = 14.dp) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(850, easing = LinearEasing)), label = "angle")
    Box(
        modifier.size(size).drawBehind {
            val stroke = 1.8.dp.toPx()
            val inset = stroke / 2
            drawCircle(color.copy(alpha = 0.18f), radius = (this.size.minDimension - stroke) / 2, style = Stroke(stroke))
            drawArc(
                color, startAngle = angle, sweepAngle = 100f, useCenter = false,
                topLeft = Offset(inset, inset), size = Size(this.size.width - stroke, this.size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        },
    )
}

/** A floating glass capsule: a progress ring and a line of text. */
@Composable
fun ScanPill(text: String, fraction: Float, backdrop: Backdrop, modifier: Modifier = Modifier, observe: () -> Unit = {}) {
    val p = palette
    val f = remember { Animatable(fraction) }
    LaunchedEffect(fraction) { f.animateTo(fraction, spring(stiffness = Spring.StiffnessLow)) }
    Row(
        modifier.glass(backdrop, p, observe = observe).padding(start = 12.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The ring is the progress; it lives in its own layer so its motion never redraws the glass.
        Box(
            Modifier.size(18.dp).graphicsLayer().drawBehind {
                val stroke = 2.4.dp.toPx()
                val inset = stroke / 2
                val arc = Size(size.width - stroke, size.height - stroke)
                drawArc(p.strokeStrong, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                drawArc(p.accent, -90f, 360f * f.value, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            },
        )
        Spacer(Modifier.width(10.dp))
        Text(text, style = Type.label, color = p.text)
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    val p = palette
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = Type.title, color = p.text, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = Type.label, color = p.textFaint)
    }
}

/** An icon held in a bubble of glass, a title and a line of explanation. */
@Composable
fun EmptyState(title: String, subtitle: String, icon: ImageVector, modifier: Modifier = Modifier) {
    val p = palette
    Column(modifier.fillMaxWidth().padding(vertical = 56.dp, horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(64.dp)
                .sheet(CircleShape, p),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = p.textDim, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = Type.title, color = p.text)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, style = Type.bodySm.copy(textAlign = TextAlign.Center), color = p.textDim)
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
    else -> "%d KB".format(bytes / 1024)
}

/** "Android 15" for API 35; "API n" for levels this table does not name. */
fun androidName(api: Int): String = when (api) {
    37 -> "Android 17"
    36 -> "Android 16"
    35 -> "Android 15"
    34 -> "Android 14"
    33 -> "Android 13"
    32 -> "Android 12L"
    31 -> "Android 12"
    30 -> "Android 11"
    29 -> "Android 10"
    28 -> "Android 9"
    27 -> "Android 8.1"
    26 -> "Android 8"
    25 -> "Android 7.1"
    24 -> "Android 7"
    23 -> "Android 6"
    22 -> "Android 5.1"
    21 -> "Android 5"
    else -> "API $api"
}
