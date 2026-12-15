@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.techstack.ui.components

import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Immutable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.Density
import dev.techstack.ui.theme.Motion
import kotlinx.coroutines.launch
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.techstack.ui.theme.Type
import dev.techstack.ui.theme.palette
import kotlin.math.roundToInt

val DockHeight = 58.dp
val SearchHeight = 48.dp
private val BarGap = 10.dp
private val BarMargin = 10.dp
private val TabWidth = 92.dp

/** Space a list leaves at its end so the last row clears the tab bar, and the keyboard when it is up. */
@Composable
fun dockClearance(): Dp {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The target, not the animated inset: lists learn the new size once, not on every frame.
    val ime = WindowInsets.imeAnimationTarget.asPaddingValues().calculateBottomPadding()
    return maxOf(nav, ime) + DockHeight + BarMargin + 16.dp
}

/** Space a page leaves at its top for the floating search bar. */
@Composable
fun searchClearance(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp + SearchHeight + 8.dp

/**
 * The floating search bar: a capsule of glass at the top of the page. Opening it is one
 * continuous morph: the capsule draws in from the right while a round close button buds out of
 * its end, two drops of glass pulling apart. The morph is one float read in layout and drawing,
 * so none of it recomposes.
 */
@Composable
fun SearchBar(
    backdrop: Backdrop,
    searching: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    observe: () -> Unit = {},
) {
    val p = palette
    val focusManager = LocalFocusManager.current
    val morph = remember { Animatable(if (searching) 1f else 0f) }
    LaunchedEffect(searching) { morph.animateTo(if (searching) 1f else 0f, spring(dampingRatio = 0.68f, stiffness = 380f)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(searching) {
        if (searching) focus.requestFocus() else focusManager.clearFocus()
    }
    val shade = Color.Black.copy(alpha = if (p.dark) 0.5f else 0.16f)
    Layout(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp)
            .fillMaxWidth(),
        content = {
            Row(
                Modifier
                    .layoutId("bar")
                    .shadow(12.dp, CircleShape, clip = false, ambientColor = shade, spotColor = shade)
                    .then(if (searching) Modifier else Modifier.bouncyClickable(scaleDown = 0.97f, light = CircleShape, onClick = onOpen))
                    .glass(backdrop, p, observe = observe)
                    .padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = p.textDim, modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (searching) {
                        SearchInput(query, onQuery, placeholder, Modifier.focusRequester(focus).fillMaxWidth()) { focusManager.clearFocus() }
                    } else {
                        Text(placeholder, style = Type.body, color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Box(
                Modifier
                    .layoutId("close")
                    .shadow(12.dp, CircleShape, clip = false, ambientColor = shade, spotColor = shade)
                    .bouncyClickable(scaleDown = 0.88f, haptic = true, light = CircleShape, onClick = onClose)
                    .glass(backdrop, p, observe = observe),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, contentDescription = "Close search", tint = p.text, modifier = Modifier.size(21.dp)) }
        },
    ) { measurables, constraints ->
        val h = SearchHeight.roundToPx()
        val full = constraints.maxWidth
        val gap = BarGap.roundToPx()
        val m = morph.value
        val barW = lerp(full.toFloat(), (full - h - gap).toFloat(), m.coerceIn(0f, 1.1f)).roundToInt().coerceIn(h, full)
        val bar = measurables.first { it.layoutId == "bar" }.measure(Constraints.fixed(barW, h))
        val close = measurables.first { it.layoutId == "close" }.measure(Constraints.fixed(h, h))
        layout(full, h) {
            bar.place(0, 0)
            if (searching || m > 0.01f) close.placeWithLayer(full - h, 0) {
                // Buds out of the end of the bar: starts tucked inside it, small, and swells into place.
                val k = morph.value
                translationX = (1f - k.coerceIn(0f, 1f)) * -(h + gap) * 0.6f
                val s = 0.45f + 0.55f * k
                scaleX = s
                scaleY = s
                alpha = (k * 3f).coerceIn(0f, 1f)
            }
        }
    }
}

/**
 * The tab bar: a compact capsule of glass centred at the bottom, holding [DockTabs]. It sinks out of
 * the way while [hidden].
 */
@Composable
fun TabBar(
    backdrop: Backdrop,
    hidden: Boolean,
    modifier: Modifier = Modifier,
    observe: () -> Unit = {},
    tabs: @Composable () -> Unit,
) {
    val p = palette
    val away = remember { Animatable(if (hidden) 1f else 0f) }
    LaunchedEffect(hidden) { away.animateTo(if (hidden) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 380f)) }
    val shade = Color.Black.copy(alpha = if (p.dark) 0.55f else 0.2f)
    Box(
        modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = BarMargin)
            .graphicsLayer {
                val a = away.value
                translationY = a * (DockHeight + BarMargin * 3).toPx()
                alpha = 1f - a
                val s = 1f - 0.12f * a
                scaleX = s
                scaleY = s
            }
            .height(DockHeight)
            .shadow(14.dp, CircleShape, clip = false, ambientColor = shade, spotColor = shade)
            .glass(backdrop, p, observe = observe),
        contentAlignment = Alignment.Center,
    ) { tabs() }
}

/** One destination in the dock. [hint] is read aloud with the label but not shown, e.g. a count. */
@Immutable
data class DockTab(val label: String, val icon: ImageVector, val hint: String? = null)

private val TabInset = 5.dp
private val TabMaxWidth = TabWidth
private val TabLabel = 11.dp
/** Room around the tabs for the drop of glass to swell and cast its shadow into. */
private val TabRoom = 8.dp

/**
 * The dock's tabs. Every tab gets an equal share of the space there is, so all of them are
 * always whole and in view: nothing scrolls and nothing is cut off. Labels are sized in dp and
 * step down when a share is very narrow, because the bar cannot grow with the system font.
 *
 * The chosen tab sits under a drop of glass. It follows [position] (a pager's page and swipe) as
 * liquid: its front leads and its back catches up, so it stretches as it travels. Touched, it lifts
 * off the bar and magnifies the tab beneath; dragged, it follows the finger and picks each tab it
 * crosses. All of it is read while drawing, so none of it recomposes.
 */
@Composable
fun DockTabs(tabs: List<DockTab>, selected: Int, position: () -> Float, onSelect: (Int) -> Unit, onReselect: (Int) -> Unit = {}) {
    val p = palette
    val haptics = LocalHapticFeedback.current
    val water = LocalWater.current
    val place = remember { Place() }
    val pick by rememberUpdatedState(onSelect)
    val current by rememberUpdatedState(selected)
    val longest = remember(tabs) { tabs.maxOf { it.label.length } }
    val last = tabs.lastIndex.toFloat()

    // Where the finger holds the drop, in tabs; NaN while it is not dragging.
    val drag = remember { mutableFloatStateOf(Float.NaN) }
    var holding by remember { mutableStateOf(false) }
    val held = remember { Animatable(0f) }
    LaunchedEffect(holding) { held.animateTo(if (holding) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 420f)) }
    val front = remember { Animatable(position()) }
    val back = remember { Animatable(position()) }
    LaunchedEffect(Unit) {
        snapshotFlow { drag.floatValue.takeUnless { it.isNaN() } ?: position() }.collect { target ->
            launch { front.animateTo(target, Motion.front()) }
            launch { back.animateTo(target, Motion.back()) }
        }
    }
    val thumb = if (p.dark) Color.White.copy(alpha = 0.15f) else p.text.copy(alpha = 0.07f)

    fun Density.lens(size: androidx.compose.ui.geometry.Size): Lens {
        val room = TabRoom.toPx()
        val w = (size.width - 2 * room) / tabs.size
        val h = size.height - 2 * room
        val start = minOf(front.value, back.value).coerceIn(0f, last)
        val end = maxOf(front.value, back.value).coerceIn(0f, last)
        val stretch = (end - start).coerceIn(0f, 1f)
        val lift = maxOf(held.value, (stretch * 2.5f).coerceAtMost(1f))
        val grow = 4.dp.toPx() * lift
        return Lens(
            center = Offset(room + w * ((start + end) / 2 + 0.5f), room + h / 2),
            half = androidx.compose.ui.geometry.Size((end - start) * w / 2 + w / 2 + grow, h / 2 * (1f - 0.14f * stretch) + grow),
            lift = lift * 0.9f,
        )
    }

    BoxWithConstraints {
        val slot = minOf(TabMaxWidth, (maxWidth - TabInset * 2) / tabs.size)
        // A medium-weight letter is a little over half as wide as it is tall.
        val label = minOf(TabLabel, (slot - 2.dp) / (longest * 0.56f))
        val labelSp = with(LocalDensity.current) { label.toSp() }
        Row(
            Modifier
                .padding(TabInset)
                .place(place)
                .pointerInput(tabs.size) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        holding = true
                        var at = current
                        val width = size.width / tabs.size.toFloat()
                        val moved = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        if (moved != null) {
                            drag.floatValue = (moved.position.x / width - 0.5f).coerceIn(0f, last)
                            horizontalDrag(moved.id) { change ->
                                drag.floatValue = (change.position.x / width - 0.5f).coerceIn(0f, last)
                                val i = (change.position.x / width).toInt().coerceIn(0, tabs.lastIndex)
                                if (i != at) {
                                    at = i
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    pick(i)
                                }
                                change.consume()
                            }
                        }
                        drag.floatValue = Float.NaN
                        holding = false
                    }
                }
                .bleed(TabRoom)
                .glassLens(p) { lens(it) }
                .drawBehind { drawThumb(lens(size), thumb, p, clear = 0.35f) }
                .padding(TabRoom),
        ) {
            tabs.forEachIndexed { i, tab ->
                val on = i == selected
                val fg by animateColorAsState(if (on) p.accent else p.text, tween(220), label = "tab")
                val choose = {
                    if (on) {
                        onReselect(i)
                    } else {
                        place.drop(water, Splash.Control, x = (i + 0.5f) / tabs.size)
                        onSelect(i)
                    }
                }
                Column(
                    Modifier
                        .size(slot, DockHeight - TabInset * 2)
                        .clearAndSetSemantics {
                            contentDescription = if (tab.hint != null) "${tab.label}, ${tab.hint}" else tab.label
                            this.selected = on
                            role = Role.Tab
                            onClick { choose(); true }
                        }
                        .bouncyClickable(scaleDown = 1.1f, haptic = true, onClick = choose),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(tab.icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(1.dp))
                    Text(
                        tab.label, color = fg, maxLines = 1, softWrap = false,
                        style = Type.label.copy(fontSize = labelSp, lineHeight = labelSp * 1.25f, letterSpacing = 0.sp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchInput(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier, onDone: () -> Unit) {
    val p = palette
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = true,
        textStyle = Type.body.copy(color = p.text),
        cursorBrush = SolidColor(p.accent),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onDone() }),
        decorationBox = { inner ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                    if (value.isEmpty()) Text(placeholder, style = Type.body, color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                AnimatedVisibility(
                    visible = value.isNotEmpty(),
                    enter = fadeIn(tween(150)) + scaleIn(spring(dampingRatio = 0.6f, stiffness = 600f), initialScale = 0.5f),
                    exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.5f),
                ) {
                    Box(
                        Modifier.size(36.dp).bouncyClickable(scaleDown = 0.85f, light = CircleShape) { onValueChange("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(20.dp).clip(CircleShape).background(p.textFaint.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = p.bg, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        },
    )
}
