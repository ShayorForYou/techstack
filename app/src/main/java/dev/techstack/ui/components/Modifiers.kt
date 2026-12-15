package dev.techstack.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.unit.Constraints
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import dev.techstack.ui.theme.LocalPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Press feedback that squishes and springs back with a little overshoot.
 * The scale is applied in the graphics layer, so presses never recompose the content.
 * The squish starts after a short delay so flinging a list does not squish every tile it touches.
 * Built as a [Modifier.Node]: a list row pays for one small node, not a `composed` block with its
 * own remembers, so rows compose quickly as they scroll into view.
 */
fun Modifier.bouncyClickable(
    scaleDown: Float = 0.94f,
    haptic: Boolean = false,
    light: Shape? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = this then BouncyElement(scaleDown, haptic, light, onLongClick, onClick)

private class BouncyElement(
    val scaleDown: Float,
    val haptic: Boolean,
    val light: Shape?,
    val onLongClick: (() -> Unit)?,
    val onClick: () -> Unit,
) : ModifierNodeElement<BouncyNode>() {
    override fun create() = BouncyNode(scaleDown, haptic, light, onLongClick, onClick)

    override fun update(node: BouncyNode) = node.update(scaleDown, haptic, light, onLongClick, onClick)

    override fun equals(other: Any?): Boolean = other is BouncyElement && other.scaleDown == scaleDown &&
        other.haptic == haptic && other.light == light && other.onLongClick === onLongClick && other.onClick === onClick

    override fun hashCode(): Int = (((scaleDown.hashCode() * 31 + haptic.hashCode()) * 31 + light.hashCode()) * 31 + onLongClick.hashCode()) * 31 + onClick.hashCode()
}

/**
 * With [light], a touch also lights the element up from under the finger, clipped to that shape,
 * the same light every other control gives.
 */
private class BouncyNode(
    var scaleDown: Float,
    var haptic: Boolean,
    var light: Shape?,
    var onLongClick: (() -> Unit)?,
    var onClick: () -> Unit,
) : DelegatingNode(), LayoutModifierNode, DrawModifierNode, SemanticsModifierNode, CompositionLocalConsumerModifierNode {
    private val scale = Animatable(1f)
    private val shown = Animatable(0f)
    private val spread = Animatable(1f)
    private var from = Offset.Unspecified
    private var outline: Path? = null
    private var outlineSize = Size.Unspecified
    private val layer: GraphicsLayerScope.() -> Unit = {
        scaleX = scale.value
        scaleY = scale.value
    }

    private val pointer = delegate(
        SuspendingPointerInputModifierNode {
            val hasLong = onLongClick != null
            detectTapGestures(
                onPress = { at ->
                    if (light != null) {
                        from = at
                        coroutineScope.launch {
                            spread.snapTo(0f)
                            launch { spread.animateTo(1f, tween(520, easing = LinearOutSlowInEasing)) }
                            shown.animateTo(1f, tween(90))
                        }
                    }
                    val squish = coroutineScope.launch {
                        delay(PRESS_DELAY_MS)
                        scale.animateTo(scaleDown, spring(stiffness = Spring.StiffnessHigh))
                    }
                    val released = tryAwaitRelease()
                    squish.cancel()
                    coroutineScope.launch {
                        if (released && abs(scale.value - scaleDown) > 0.01f) scale.animateTo(scaleDown, tween(70))
                        scale.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 600f))
                    }
                    if (shown.value > 0f || light != null) coroutineScope.launch {
                        if (released) shown.animateTo(1f, tween(60))
                        shown.animateTo(0f, tween(if (released) 480 else 200))
                    }
                },
                onTap = {
                    if (haptic) currentValueOf(LocalHapticFeedback).performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongPress = if (hasLong) {
                    {
                        currentValueOf(LocalHapticFeedback).performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick?.invoke()
                    }
                } else null,
            )
        },
    )

    fun update(scaleDown: Float, haptic: Boolean, light: Shape?, onLongClick: (() -> Unit)?, onClick: () -> Unit) {
        // Callbacks are read when a gesture fires, so swapping them needs no restart; only
        // gaining or losing a long-press handler changes which gestures are detected.
        val restart = (onLongClick == null) != (this.onLongClick == null)
        this.scaleDown = scaleDown
        this.haptic = haptic
        if (this.light != light) outline = null
        this.light = light
        this.onLongClick = onLongClick
        this.onClick = onClick
        if (restart) pointer.resetPointerInputHandler()
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val shape = light ?: return
        val strength = shown.value
        if (strength <= 0f) return
        if (outline == null || outlineSize != size) {
            outlineSize = size
            outline = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@draw)) }
        }
        val color = currentValueOf(LocalPalette).touch
        clipPath(outline!!) { drawTouchLight(color, strength, spread.value, from) }
    }

    override val shouldMergeDescendantSemantics: Boolean get() = true

    override fun SemanticsPropertyReceiver.applySemantics() {
        role = Role.Button
        onClick { onClick(); true }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.placeWithLayer(0, 0, layerBlock = layer) }
    }
}

private const val PRESS_DELAY_MS = 60L

/**
 * Decides which items make an entrance. Only items that appear in the first moments after
 * content arrives animate in, staggered; anything reached later by scrolling, or shown again
 * after navigating back, is simply there. Rows never sit blank waiting for their turn.
 */
class Reveal {
    private val seen = HashSet<Any>()
    private val intros = HashSet<Any>()
    private var start = 0L

    /** True only the first time [key] asks, so an intro plays once per launch, not on every return. */
    fun firstShow(key: Any): Boolean = intros.add(key)

    fun claim(key: Any): Boolean {
        if (!seen.add(key)) return false
        val now = SystemClock.uptimeMillis()
        if (start == 0L) start = now
        return now - start < WINDOW_MS
    }

    private companion object {
        const val WINDOW_MS = 450L
    }
}

/**
 * A soft rise-and-fade for items [reveal] lets in, staggered by [index]. Items it does not let
 * in are placed plainly, with no layer and no animation state at all.
 */
fun Modifier.popInOnce(key: Any, reveal: Reveal, index: Int): Modifier = this then PopInElement(key, reveal, index)

private data class PopInElement(val key: Any, val reveal: Reveal, val index: Int) : ModifierNodeElement<PopInNode>() {
    override fun create() = PopInNode(key, reveal, index)

    override fun update(node: PopInNode) = node.update(key, reveal, index)
}

private class PopInNode(var key: Any, var reveal: Reveal, var index: Int) : Modifier.Node(), LayoutModifierNode {
    private var progress: Animatable<Float, AnimationVector1D>? = null
    private var started = false
    private val layer: GraphicsLayerScope.() -> Unit = {
        val p = progress?.value ?: 1f
        alpha = p.coerceIn(0f, 1f)
        val s = 0.97f + 0.03f * p
        scaleX = s
        scaleY = s
        translationY = (1f - p) * 10.dp.toPx()
    }

    override fun onAttach() = start()

    override fun onDetach() {
        started = false
        progress = null
    }

    fun update(key: Any, reveal: Reveal, index: Int) {
        val changed = key != this.key
        this.key = key
        this.reveal = reveal
        this.index = index
        if (changed && isAttached) {
            started = false
            start()
            invalidatePlacement()
        }
    }

    private fun start() {
        if (started) return
        started = true
        if (!reveal.claim(key)) {
            progress = null
            return
        }
        val a = Animatable(0f)
        progress = a
        val delayMs = minOf(index, 10) * 28L
        coroutineScope.launch {
            delay(delayMs)
            a.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 260f))
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            if (progress != null) placeable.placeWithLayer(0, 0, layerBlock = layer) else placeable.place(0, 0)
        }
    }
}

/** A moving sheen for loading placeholders; animates in the draw phase only. */
fun Modifier.shimmer(shape: Shape): Modifier = composed {
    val p = LocalPalette.current
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-0.6f, 1.6f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "x")
    val sheen = if (p.dark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.7f)
    clip(shape).drawBehind {
        drawRect(p.surfaceHigh)
        val w = size.width
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, sheen, Color.Transparent),
                start = Offset(w * x - w * 0.4f, 0f),
                end = Offset(w * x + w * 0.4f, size.height),
            ),
        )
    }
}
