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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
private val DockGap = 10.dp
private val DockMargin = 10.dp

/** Space a list leaves at its end so the last row clears the dock, and the keyboard when it is up. */
@Composable
fun dockClearance(): Dp {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The target, not the animated inset: lists learn the new size once, not on every frame.
    val ime = WindowInsets.imeAnimationTarget.asPaddingValues().calculateBottomPadding()
    return maxOf(nav, ime) + DockHeight + DockMargin + 16.dp
}

/**
 * The floating controls at the bottom of a screen: a capsule of [tabs] and a round search
 * button. Opening search is one continuous morph: the capsule draws in to a close button while
 * the search button stretches into a text field, and both ride up on the keyboard. The list
 * above keeps everything from the status bar down to the field.
 *
 * The morph is a single float read in layout and drawing, so none of it recomposes.
 */
@Composable
fun GlassDock(
    backdrop: Backdrop,
    searching: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    observe: () -> Unit = {},
    tabs: @Composable () -> Unit,
) {
    val p = palette
    val focusManager = LocalFocusManager.current
    val morph = remember { Animatable(if (searching) 1f else 0f) }
    LaunchedEffect(searching) { morph.animateTo(if (searching) 1f else 0f, spring(dampingRatio = 0.76f, stiffness = 340f)) }
    val showField by remember { derivedStateOf { morph.value > 0.02f } }
    val showTabs by remember { derivedStateOf { morph.value < 0.98f } }

    // The keyboard comes up when search is opened here, not when returning to results already open.
    val focus = remember { FocusRequester() }
    val openedBefore = remember { booleanArrayOf(searching) }
    LaunchedEffect(searching, showField) {
        if (!searching) {
            openedBefore[0] = false
            focusManager.clearFocus()
        } else if (showField && !openedBefore[0]) {
            openedBefore[0] = true
            focus.requestFocus()
        }
    }

    val elevation = if (p.dark) 10.dp else 14.dp
    val shade = Color.Black.copy(alpha = if (p.dark) 0.6f else 0.28f)
    Layout(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .padding(start = 16.dp, end = 16.dp, bottom = DockMargin)
            .fillMaxWidth(),
        content = {
            Box(Modifier.layoutId("left").shadow(elevation, CircleShape, clip = false, ambientColor = shade, spotColor = shade).glass(backdrop, p, observe = observe))
            Box(Modifier.layoutId("right").shadow(elevation, CircleShape, clip = false, ambientColor = shade, spotColor = shade).glass(backdrop, p, observe = observe))
            Box(Modifier.layoutId("tabs").clip(CircleShape), contentAlignment = Alignment.Center) { if (showTabs || !searching) tabs() }
            Box(Modifier.layoutId("close")) {
                if (showField) {
                    Box(Modifier.fillMaxSize().bouncyClickable(scaleDown = 0.85f, haptic = true, onClick = onClose), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close search", tint = p.text, modifier = Modifier.size(22.dp))
                    }
                }
            }
            Box(Modifier.layoutId("field"), contentAlignment = Alignment.CenterStart) {
                if (showField) {
                    SearchInput(query, onQuery, placeholder, Modifier.focusRequester(focus).fillMaxWidth()) { focusManager.clearFocus() }
                }
            }
            Box(Modifier.layoutId("icon")) {
                val open = if (searching) Modifier else Modifier.bouncyClickable(scaleDown = 1.2f, haptic = true, onClick = onOpen)
                Box(Modifier.fillMaxSize().then(open), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Search, contentDescription = if (searching) null else "Search", tint = p.text, modifier = Modifier.size(23.dp))
                }
            }
        },
    ) { measurables, constraints ->
        fun child(id: String) = measurables.first { it.layoutId == id }
        val h = DockHeight.roundToPx()
        val full = constraints.maxWidth
        val wide = full - h - DockGap.roundToPx()
        // Contents keep one size through the morph; only the two empty panes are measured again.
        val tabsP = child("tabs").measure(Constraints(minWidth = h, maxWidth = wide, minHeight = h, maxHeight = h))
        val closeP = child("close").measure(Constraints.fixed(h, h))
        val iconP = child("icon").measure(Constraints.fixed(h, h))
        val fieldP = child("field").measure(Constraints.fixed(wide - h, h))

        val m = morph.value
        val leftW = lerp(tabsP.width.toFloat(), h.toFloat(), m).roundToInt().coerceIn(h * 9 / 10, full)
        val rightW = lerp(h.toFloat(), wide.toFloat(), m).roundToInt().coerceIn(h * 9 / 10, full)
        val leftP = child("left").measure(Constraints.fixed(leftW, h))
        val rightP = child("right").measure(Constraints.fixed(rightW, h))
        layout(full, h) {
            val rightX = full - rightW
            leftP.place(0, 0)
            rightP.place(rightX, 0)
            tabsP.placeWithLayer(0, 0) {
                alpha = (1f - morph.value * 2.6f).coerceIn(0f, 1f)
                val s = 1f - 0.35f * morph.value.coerceIn(0f, 1f)
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            if (searching || m > 0.5f) closeP.placeWithLayer(0, 0) {
                val a = ((morph.value - 0.45f) / 0.55f).coerceIn(0f, 1f)
                alpha = a
                rotationZ = (1f - a) * -90f
            }
            iconP.place(rightX, 0)
            fieldP.placeWithLayer(rightX + h - 8.dp.roundToPx(), 0) {
                alpha = ((morph.value - 0.5f) / 0.5f).coerceIn(0f, 1f)
            }
        }
    }
}

/** One destination in the dock. [hint] is read aloud with the label but not shown, e.g. a count. */
@Immutable
data class DockTab(val label: String, val icon: ImageVector, val hint: String? = null)

private val TabInset = 5.dp
private val TabMaxWidth = 88.dp
private val TabLabel = 11.dp

/**
 * The dock's tabs. Every tab gets an equal share of the space there is, so all of them are
 * always whole and in view: nothing scrolls and nothing is cut off. Labels are sized in dp and
 * step down when a share is very narrow, because the bar cannot grow with the system font.
 *
 * The pill follows [position], a float read only while drawing. Sliding a finger along the
 * tabs picks each one it crosses.
 */
@Composable
fun DockTabs(tabs: List<DockTab>, selected: Int, position: () -> Float, onSelect: (Int) -> Unit, onReselect: (Int) -> Unit = {}) {
    val p = palette
    val haptics = LocalHapticFeedback.current
    val pick by rememberUpdatedState(onSelect)
    val current by rememberUpdatedState(selected)
    val longest = remember(tabs) { tabs.maxOf { it.label.length } }
    val pill = p.text.copy(alpha = if (p.dark) 0.13f else 0.08f)
    BoxWithConstraints {
        val slot = minOf(TabMaxWidth, (maxWidth - TabInset * 2) / tabs.size)
        // A medium-weight letter is a little over half as wide as it is tall.
        val label = minOf(TabLabel, (slot - 2.dp) / (longest * 0.56f))
        val labelSp = with(LocalDensity.current) { label.toSp() }
        Row(
            Modifier
                .padding(TabInset)
                .drawBehind {
                    val w = size.width / tabs.size
                    val x = position().coerceIn(0f, tabs.lastIndex.toFloat()) * w
                    drawRoundRect(pill, Offset(x, 0f), Size(w, size.height), CornerRadius(size.height / 2))
                }
                .pointerInput(tabs.size) {
                    var last = -1
                    detectHorizontalDragGestures(onDragStart = { last = current }) { change, _ ->
                        val i = (change.position.x / (size.width / tabs.size.toFloat())).toInt().coerceIn(0, tabs.lastIndex)
                        if (i != last) {
                            last = i
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            pick(i)
                        }
                        change.consume()
                    }
                },
        ) {
            tabs.forEachIndexed { i, tab ->
                val on = i == selected
                val fg by animateColorAsState(if (on) p.accent else p.text, tween(200), label = "tab")
                Column(
                    Modifier
                        .size(slot, DockHeight - TabInset * 2)
                        .clearAndSetSemantics {
                            contentDescription = if (tab.hint != null) "${tab.label}, ${tab.hint}" else tab.label
                            this.selected = on
                            role = Role.Tab
                            onClick { if (on) onReselect(i) else onSelect(i); true }
                        }
                        .bouncyClickable(scaleDown = 1.1f, haptic = true) { if (on) onReselect(i) else onSelect(i) },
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
                Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                    if (value.isEmpty()) Text(placeholder, style = Type.body, color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                AnimatedVisibility(
                    visible = value.isNotEmpty(),
                    enter = fadeIn(tween(150)) + scaleIn(spring(dampingRatio = 0.6f, stiffness = 600f), initialScale = 0.6f),
                    exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.6f),
                ) {
                    Box(Modifier.size(44.dp).bouncyClickable(scaleDown = 0.85f) { onValueChange("") }, contentAlignment = Alignment.Center) {
                        Text("Clear", style = Type.label, color = p.accent)
                    }
                }
            }
        },
    )
}
