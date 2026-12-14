package dev.techstack.ui.components

import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.ScrollState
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.techstack.ui.VisualSource
import dev.techstack.ui.theme.Motion
import dev.techstack.ui.theme.Palette
import dev.techstack.ui.theme.Type
import dev.techstack.ui.theme.palette

// ---- surfaces ------------------------------------------------------------------------------

/** A flat surface with a hairline edge. */
fun Modifier.card(shape: Shape, p: Palette, fill: Color = p.surface): Modifier =
    this.clip(shape).background(fill).border(1.dp, p.stroke, shape)

// ---- grouped card --------------------------------------------------------------------------

val GroupRadius = 26.dp

/**
 * One cell of a rounded card built from separate list items: the first and last cells round
 * their outer corners, and a hairline starting at [dividerInset] separates neighbours.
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
        .background(p.surface)
        .drawBehind {
            if (!first) {
                val x = dividerInset.toPx()
                drawRect(p.stroke, Offset(x, 0f), Size(size.width - x, 1.dp.toPx()))
            }
        }
}

// ---- shared element ------------------------------------------------------------------------

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalAnimScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val IconBounds = BoundsTransform { _, _ -> spring(dampingRatio = 0.82f, stiffness = 340f) }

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

/** The app name flies between the list card and the detail header, scaling as it goes. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedTitle(key: String): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val anim = LocalAnimScope.current ?: return this
    return with(shared) {
        this@sharedTitle.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = anim,
            boundsTransform = IconBounds,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
        )
    }
}

/**
 * An app's icon. With [glow], a soft halo in the icon's own colour sits behind it; it is drawn,
 * not laid out, so it costs nothing while scrolling.
 */
@Composable
fun AppIcon(packageName: String, visuals: VisualSource, size: Dp, modifier: Modifier = Modifier, sharedKey: String? = null, glow: Boolean = false) {
    val visual by produceState(visuals.cachedVisual(packageName), packageName) {
        if (value == null) value = visuals.loadVisual(packageName)
    }
    val sharedMod = if (sharedKey != null) Modifier.sharedIcon(sharedKey) else Modifier
    val p = palette
    val glowAlpha = if (p.dark) 0.42f else 0.30f
    Box(
        modifier.then(sharedMod).size(size).drawBehind {
            val tint = visual?.tint ?: return@drawBehind
            if (!glow) return@drawBehind
            val r = this.size.width * 0.95f
            val c = Offset(this.size.width / 2, this.size.height * 0.62f)
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = glowAlpha), Color.Transparent), center = c, radius = r), radius = r, center = c)
        },
    ) {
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

/**
 * A row of options with one pill that glides between them. [position] is the selection as a
 * float, so a pager can pass its page plus swipe offset and the pill tracks the finger. It is
 * read only while drawing: moving the pill never recomposes anything. The row scrolls itself
 * to keep the [selected] option in view.
 */
@Composable
fun SlidingPillRow(
    count: Int,
    selected: Int,
    position: () -> Float,
    pill: Color,
    modifier: Modifier = Modifier,
    contentPadding: Dp = 20.dp,
    spacing: Dp = 4.dp,
    item: @Composable (index: Int) -> Unit,
) {
    val bounds = remember { mutableStateMapOf<Int, Rect>() }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    LaunchedEffect(selected, bounds[selected], scroll.viewportSize) {
        val r = bounds[selected] ?: return@LaunchedEffect
        val pad = with(density) { contentPadding.toPx() }
        val target = (r.left + pad + r.width / 2 - scroll.viewportSize / 2f).toInt().coerceIn(0, scroll.maxValue)
        scroll.animateScrollTo(target, Motion.smooth())
    }
    Row(
        modifier
            .fadingEdges(scroll)
            .horizontalScroll(scroll)
            .padding(horizontal = contentPadding)
            .drawBehind {
                if (bounds.isEmpty()) return@drawBehind
                val pos = position().coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                val i = pos.toInt()
                val f = pos - i
                val a = bounds[i] ?: return@drawBehind
                val b = bounds[minOf(i + 1, count - 1)] ?: a
                val left = a.left + (b.left - a.left) * f
                val width = a.width + (b.width - a.width) * f
                drawRoundRect(pill, Offset(left, a.top), Size(width, a.height), CornerRadius(a.height / 2))
            },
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
    // Forget options that went away, so the pill never aims at a stale slot.
    LaunchedEffect(count) { bounds.keys.filter { it >= count }.forEach { bounds.remove(it) } }
}

@Composable
fun GlassButton(icon: ImageVector, contentDescription: String, backdrop: Backdrop, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val p = palette
    Box(
        modifier.size(size).bouncyClickable(scaleDown = 1.12f, haptic = true, onClick = onClick).glass(backdrop, p),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = contentDescription, tint = p.text, modifier = Modifier.size(22.dp)) }
}

// ---- small pieces --------------------------------------------------------------------------

@Composable
fun VersionPill(text: String, modifier: Modifier = Modifier, tint: Color? = null) {
    val p = palette
    Text(
        text,
        style = Type.version,
        color = tint ?: p.textDim,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(CircleShape)
            .border(1.dp, tint?.copy(alpha = 0.35f) ?: p.strokeStrong, CircleShape)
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
        modifier.glass(backdrop, p, observe = observe).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The ring is the progress; it lives in its own layer so its motion never redraws the glass.
        Box(
            Modifier.size(16.dp).graphicsLayer().drawBehind {
                val stroke = 2.2.dp.toPx()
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

@Composable
fun EmptyState(title: String, subtitle: String, icon: ImageVector, modifier: Modifier = Modifier) {
    val p = palette
    Column(modifier.fillMaxWidth().padding(vertical = 56.dp, horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).border(1.dp, p.strokeStrong, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = p.textDim, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = Type.titleSm, color = p.text)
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
