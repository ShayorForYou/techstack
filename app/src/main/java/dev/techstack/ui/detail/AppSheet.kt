@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.techstack.ui.detail

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.techstack.core.Detection
import dev.techstack.core.FullResult
import dev.techstack.data.InstalledApp
import dev.techstack.ui.AppsViewModel
import dev.techstack.ui.components.AppIcon
import dev.techstack.ui.components.EmptyState
import dev.techstack.ui.components.GroupRadius
import dev.techstack.ui.components.LiquidPillRow
import dev.techstack.ui.components.Reveal
import dev.techstack.ui.components.SectionHeader
import dev.techstack.ui.components.Spinner
import dev.techstack.ui.components.VersionPill
import dev.techstack.ui.components.androidName
import dev.techstack.ui.components.bouncyClickable
import dev.techstack.ui.components.formatSize
import dev.techstack.ui.components.groupCell
import dev.techstack.ui.components.popInOnce
import dev.techstack.ui.components.sheet
import dev.techstack.ui.components.shimmer
import dev.techstack.ui.home.FrameworkBadge
import dev.techstack.ui.theme.Type
import dev.techstack.ui.theme.frameworkColor
import dev.techstack.ui.theme.palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Lists build a screenful ahead in idle time, so scrolling never composes on a frame. */
internal val PageCacheWindow = LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 0.5f)

private val SheetRadius = 34.dp
/** The sheet runs this far past the bottom of the screen, so its lower corners never show. */
private val Overhang = 40.dp
private const val HALF = 0.42f

/**
 * Where the app sheet is: [y] is the top edge of the sheet in pixels, from [top] (fully open)
 * through [half] to [height] (gone). Only drawing and placement read it, so dragging the sheet
 * never recomposes. The page behind reads [openness] to sink back as the sheet comes up.
 */
@Stable
class SheetMotion {
    val y = mutableFloatStateOf(Float.NaN)
    internal var height = 0f
    internal var top = 0f
    internal var half = 0f
    private var job: Job? = null

    /** 0 while the sheet is away, 1 while fully open. */
    fun openness(): Float {
        val v = y.floatValue
        if (v.isNaN() || height <= top) return 0f
        return ((height - v) / (height - top)).coerceIn(0f, 1f)
    }

    internal fun stop() {
        job?.cancel()
        job = null
    }

    internal fun animateTo(scope: CoroutineScope, target: Float, velocity: Float = 0f, then: () -> Unit = {}) {
        stop()
        job = scope.launch {
            animate(y.floatValue, target, velocity, spring(dampingRatio = 0.86f, stiffness = 340f)) { v, _ -> y.floatValue = v }
            then()
        }
    }

    /** Where a release at [velocity] comes to rest: the stop nearest to where it would coast. */
    internal fun restFor(velocity: Float): Float {
        val coast = y.floatValue + velocity * 0.16f
        return listOf(top, half, height).minBy { abs(it - coast) }
    }
}

/**
 * The open app, on a sheet of glass that rises over home. It opens halfway; dragging it, or
 * scrolling its list, lifts it to the top, and pulling it down past halfway lets it go. The list
 * scrolls only once the sheet is all the way up, as on iOS.
 */
@Composable
fun AppSheet(vm: AppsViewModel, motion: SheetMotion, modifier: Modifier = Modifier) {
    val p = palette
    val selected by vm.selected.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val height = LocalWindowInfo.current.containerSize.height.toFloat()
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val top = with(density) { (statusBar + 10.dp).toPx() }
    motion.height = height
    motion.top = top
    motion.half = height * HALF
    if (motion.y.floatValue.isNaN()) motion.y.floatValue = height

    // The app on show outlives the selection while the sheet slides away.
    var shown by remember { mutableStateOf(vm.selected.value) }
    LaunchedEffect(selected) {
        val app = selected
        if (app != null) {
            shown = app
            motion.animateTo(this, motion.half)
        } else if (shown != null) {
            motion.animateTo(this, height) { shown = null }
        }
    }

    // The back gesture lowers the sheet under the finger; letting go closes it.
    PredictiveBackHandler(enabled = selected != null) { events ->
        val start = motion.y.floatValue
        try {
            events.collect {
                motion.stop()
                motion.y.floatValue = start + (height - start) * it.progress * 0.3f
            }
            vm.close()
        } catch (e: CancellationException) {
            motion.animateTo(scope, start)
            throw e
        }
    }

    val drag = remember(motion) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Pushing up lifts the sheet before the list moves.
                if (source != NestedScrollSource.UserInput || available.y >= 0f || motion.y.floatValue <= motion.top) return Offset.Zero
                motion.stop()
                val old = motion.y.floatValue
                val new = (old + available.y).coerceAtLeast(motion.top)
                motion.y.floatValue = new
                return Offset(0f, new - old)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Pulling down past the top of the list lowers the sheet.
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                motion.stop()
                val old = motion.y.floatValue
                motion.y.floatValue = (old + available.y).coerceAtMost(motion.height)
                return Offset(0f, motion.y.floatValue - old)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (motion.y.floatValue <= motion.top + 0.5f) return Velocity.Zero
                val rest = motion.restFor(available.y)
                motion.animateTo(scope, rest, available.y) { if (rest >= motion.height) vm.close() }
                return available
            }
        }
    }

    val app = shown ?: return
    val sheetHeight = with(density) { (height - top).toDp() } + Overhang
    Box(modifier.fillMaxSize()) {
        // The page behind darkens as the sheet rises; a tap on it closes the sheet.
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black.copy(alpha = 0.32f * motion.openness())) }
                .clickable(remember { MutableInteractionSource() }, indication = null) { vm.close() },
        )
        Box(
            Modifier
                .offset { IntOffset(0, motion.y.floatValue.roundToInt()) }
                .fillMaxWidth()
                .height(sheetHeight)
                .shadow(28.dp, RoundedCornerShape(SheetRadius), ambientColor = Color.Black, spotColor = Color.Black)
                .clip(RoundedCornerShape(SheetRadius))
                .background(p.sheetGlass)
                .border(1.dp, p.stroke, RoundedCornerShape(SheetRadius))
                .nestedScroll(drag),
        ) {
            key(app.packageName) { SheetContent(vm, app) { vm.close() } }
        }
    }
}

@Composable
private fun SheetContent(vm: AppsViewModel, app: InstalledApp, onClose: () -> Unit) {
    val key = app.cacheKey
    val result by remember(key) { vm.fullFor(key) }.collectAsStateWithLifecycle(vm.fullNow(key))
    val failure by remember(key) { vm.failureFor(key) }.collectAsStateWithLifecycle(null)
    val r = result
    val kinds = remember(r) { r?.let { res -> PackageKind.entries.filter { res.count(it) > 0 } }.orEmpty() }
    var segment by remember { mutableIntStateOf(0) }
    val kind = kinds.getOrNull(segment - 1)
    val filters = remember { HashMap<PackageKind, PackageFilter>() }
    val reveal = remember { Reveal() }
    val list = rememberLazyListState(cacheWindow = PageCacheWindow)
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + Overhang + 28.dp

    // A new segment starts at its top, with the segments still pinned above it.
    LaunchedEffect(segment) { if (list.firstVisibleItemIndex > SEGMENTS) list.requestScrollToItem(SEGMENTS) }

    LazyColumn(
        state = list,
        contentPadding = PaddingValues(bottom = bottom),
        // Its own layer: scrolling redraws the list and never the glass under it.
        modifier = Modifier.fillMaxSize().graphicsLayer(),
    ) {
        item(key = "handle", contentType = "handle") { Handle() }
        item(key = "head", contentType = "head") { Head(app, vm, r, onClose) }
        item(key = "facts", contentType = "facts") { Facts(app) }
        if (kinds.isNotEmpty()) {
            stickyHeader(key = "segments", contentType = "segments") {
                Segments(kinds, r, segment, { list.firstVisibleItemIndex >= SEGMENTS }) { segment = it }
            }
        } else {
            item(key = "segments", contentType = "segments") { Spacer(Modifier.height(12.dp)) }
        }

        when {
            r == null && failure != null -> item(key = "failure") {
                EmptyState("Couldn't read this app", failure.orEmpty(), Icons.Rounded.ErrorOutline, Modifier.animateItem())
            }
            r == null -> item(key = "loading") { Loading(app.label, Modifier.animateItem()) }
            kind == null -> overview(r, reveal) { k -> segment = kinds.indexOf(k) + 1 }
            else -> {
                val items = r.items(kind)
                packageList(kind, items, sectionsOf(kind, items), r.note(kind), filters.getOrPut(kind) { PackageFilter() }, reveal)
            }
        }
    }
}

/** The index of the pinned segments in the sheet's list. */
private const val SEGMENTS = 3

@Composable
private fun Handle() {
    val p = palette
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 38.dp, height = 5.dp).clip(CircleShape).background(p.text.copy(alpha = 0.22f)))
    }
}

/** The app, centred: its icon large, then its name, package and version. Close sits in the corner. */
@Composable
private fun Head(app: InstalledApp, vm: AppsViewModel, r: FullResult?, onClose: () -> Unit) {
    val p = palette
    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(start = 56.dp, end = 56.dp, top = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIcon(app.packageName, vm, 76.dp)
            Spacer(Modifier.height(14.dp))
            Text(
                app.label, style = Type.hero.copy(fontSize = 24.sp, lineHeight = 29.sp, textAlign = TextAlign.Center), color = p.text,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(app.packageName, style = Type.bodySm, color = p.textFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                app.versionName?.let { VersionPill("v$it") }
                val main = r?.frameworks?.firstOrNull()
                AnimatedVisibility(visible = main != null, enter = fadeIn(tween(200)) + scaleIn(spring(0.6f, 420f), initialScale = 0.6f)) {
                    if (main != null) FrameworkBadge(main.id, main.shortName)
                }
            }
        }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 14.dp)) { RoundButton(Icons.Rounded.Close, "Close", onClose) }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    val p = palette
    Box(
        Modifier
            .size(32.dp)
            .bouncyClickable(scaleDown = 0.88f, haptic = true, light = CircleShape, onClick = onClick)
            .sheet(CircleShape, p),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = desc, tint = p.textDim, modifier = Modifier.size(17.dp)) }
}

/** Size and Android versions, as three columns of one card parted by hairlines. */
@Composable
private fun Facts(app: InstalledApp) {
    val p = palette
    Row(
        Modifier
            .padding(start = 16.dp, end = 16.dp, top = 20.dp)
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .sheet(RoundedCornerShape(20.dp), p)
            .padding(vertical = 14.dp),
    ) {
        Fact("Size", formatSize(app.sizeBytes), Modifier.weight(1f))
        Hairline()
        Fact("Made for", androidName(app.targetSdk), Modifier.weight(1f))
        Hairline()
        Fact("Runs on", androidName(app.minSdk) + "+", Modifier.weight(1f))
    }
}

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxHeight().width(1.dp).background(palette.stroke))
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier = Modifier) {
    val p = palette
    Column(modifier.padding(horizontal = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label.uppercase(), style = Type.overline.copy(fontSize = 10.sp), color = p.textFaint, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, style = Type.title.copy(fontSize = 16.sp, lineHeight = 21.sp, textAlign = TextAlign.Center), color = p.text, maxLines = 2)
    }
}

/**
 * Overview and one segment per kind of package, on a capsule that stays pinned while the list
 * scrolls under it. A drop of glass flows to the chosen segment.
 */
@Composable
private fun Segments(kinds: List<PackageKind>, r: FullResult?, selected: Int, pinned: () -> Boolean, onSelect: (Int) -> Unit) {
    val p = palette
    val solid = p.sheetGlass.copy(alpha = 1f)
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                // Only once pinned: the sheet's own colour, fading out below, so rows slide under it cleanly.
                if (pinned()) drawRect(Brush.verticalGradient(0f to solid, 0.78f to solid.copy(alpha = 0.92f), 1f to solid.copy(alpha = 0f)))
            }
            .padding(top = 16.dp, bottom = 12.dp),
    ) {
        Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().sheet(CircleShape, p).padding(vertical = 4.dp)) {
            LiquidPillRow(1 + kinds.size, selected, contentPadding = 4.dp, spacing = 2.dp) { i ->
                val on = i == selected
                val label = if (i == 0) "Overview" else kinds[i - 1].short
                val count = if (i == 0) null else r?.count(kinds[i - 1])
                Row(
                    Modifier
                        .clip(CircleShape)
                        .bouncyClickable(scaleDown = 0.94f, haptic = true) { onSelect(i) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, style = Type.label.copy(fontSize = 14.sp), color = if (on) p.text else p.textDim, maxLines = 1)
                    if (count != null) {
                        Spacer(Modifier.width(6.dp))
                        Text("$count", style = Type.label.copy(fontSize = 12.sp), color = p.textFaint)
                    }
                }
            }
        }
    }
}

private val PackageKind.short: String
    get() = when (this) {
        PackageKind.LIBRARIES -> "Libraries"
        PackageKind.DART -> "Dart"
        PackageKind.VERSIONS -> "Versions"
        PackageKind.NATIVE -> "Native"
    }

// ---- overview ------------------------------------------------------------------------------

private const val LIBS_PREVIEW = 5

private fun LazyListScope.overview(r: FullResult, reveal: Reveal, onOpen: (PackageKind) -> Unit) {
    val libraries = r.items(PackageKind.LIBRARIES)
    val shown = libraries.take(LIBS_PREVIEW)
    val hues = sectionsOf(PackageKind.LIBRARIES, libraries).associate { it.name to it.hue }
    val others = PackageKind.entries.filter { it != PackageKind.LIBRARIES && r.count(it) > 0 }

    item(key = "built", contentType = "built") { BuiltWith(r.frameworks, Modifier.animateItem().popInOnce("built", reveal, 0)) }
    if (shown.isNotEmpty()) {
        val more = libraries.size > shown.size
        item(key = "libs-h") { Header("Top libraries", Modifier.animateItem().popInOnce("libs-h", reveal, 1)) }
        itemsIndexed(shown, key = { _, it -> "top-" + it.key }, contentType = { _, _ -> "row" }) { i, item ->
            PackageRow(
                item, hues[item.group] ?: palette.accent,
                Modifier
                    .animateItem()
                    .popInOnce("top-" + item.key, reveal, 2 + i)
                    .groupCell(palette, first = i == 0, last = i == shown.lastIndex && !more),
            )
        }
        if (more) item(key = "libs-all") {
            SeeAllRow(
                libraries.size, { onOpen(PackageKind.LIBRARIES) },
                Modifier.animateItem().popInOnce("libs-all", reveal, 2 + LIBS_PREVIEW).groupCell(palette, first = false, last = true),
            )
        }
    }
    if (others.isNotEmpty()) {
        item(key = "inside-h") { Header("Also inside", Modifier.animateItem().popInOnce("inside-h", reveal, 8)) }
        itemsIndexed(others, key = { _, k -> "kind-" + k.name }, contentType = { _, _ -> "kind" }) { i, k ->
            KindRow(
                k, r.count(k), previewOf(r.items(k)), { onOpen(k) },
                Modifier
                    .animateItem()
                    .popInOnce("kind-" + k.name, reveal, 9 + i)
                    .groupCell(palette, first = i == 0, last = i == others.lastIndex, dividerInset = 70.dp),
            )
        }
    }
}

@Composable
private fun Header(title: String, modifier: Modifier = Modifier) {
    SectionHeader(title, modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 10.dp))
}

@Composable
private fun Loading(label: String, modifier: Modifier = Modifier) {
    val p = palette
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Spinner(p.accent, size = 16.dp)
            Spacer(Modifier.width(10.dp))
            Text("Reading $label…", style = Type.label, color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(120.dp).shimmer(RoundedCornerShape(GroupRadius)))
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(150.dp).shimmer(RoundedCornerShape(GroupRadius)))
    }
}

/** The framework, large, with a bar of its colour down the side. */
@Composable
private fun BuiltWith(frameworks: List<Detection>, modifier: Modifier = Modifier) {
    val p = palette
    val main = frameworks.firstOrNull() ?: return
    val color = frameworkColor(main.id)
    Row(
        modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .sheet(RoundedCornerShape(GroupRadius), p)
            .padding(18.dp),
    ) {
        Box(Modifier.width(4.dp).height(44.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Built with", style = Type.label, color = p.textDim)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(main.name, style = Type.hero.copy(fontSize = 24.sp, lineHeight = 29.sp), color = p.text, modifier = Modifier.weight(1f, fill = false))
                main.version?.let {
                    Spacer(Modifier.width(10.dp))
                    VersionPill(it)
                }
            }
            main.details?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = Type.bodySm, color = p.textDim)
            }
            val others = frameworks.drop(1)
            if (others.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Also " + others.joinToString(", ") { listOfNotNull(it.name, it.version).joinToString(" ") },
                    style = Type.bodySm, color = p.textFaint,
                )
            }
        }
    }
}
