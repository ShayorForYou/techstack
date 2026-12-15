@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.techstack.ui.home

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.techstack.ui.AppRow
import dev.techstack.ui.AppsViewModel
import dev.techstack.ui.HomeState
import dev.techstack.ui.LibraryStat
import dev.techstack.ui.components.AppIcon
import dev.techstack.ui.components.DockHeight
import dev.techstack.ui.components.DockTab
import dev.techstack.ui.components.DockTabs
import dev.techstack.ui.components.EmptyState
import dev.techstack.ui.components.Reveal
import dev.techstack.ui.components.ScanPill
import dev.techstack.ui.components.SearchBar
import dev.techstack.ui.components.TabBar
import dev.techstack.ui.components.backdropSource
import dev.techstack.ui.components.bouncyClickable
import dev.techstack.ui.components.dockClearance
import dev.techstack.ui.components.groupCell
import dev.techstack.ui.components.page
import dev.techstack.ui.components.popInOnce
import dev.techstack.ui.components.rememberBackdrop
import dev.techstack.ui.components.searchClearance
import dev.techstack.ui.components.sheet
import dev.techstack.ui.components.shimmer
import dev.techstack.ui.theme.Motion
import dev.techstack.ui.theme.Type
import dev.techstack.ui.theme.frameworkColor
import dev.techstack.ui.theme.palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** Everything about the home screen that outlives a visit to an app's sheet. */
@Stable
class HomeUi(val pager: PagerState, val apps: LazyListState, val results: LazyListState, val insights: LazyListState, val stacks: PagerState, internal val stackCount: MutableIntState) {
    val reveal = Reveal()

    /** The list under the cards runs newest first instead of A to Z. */
    var recent by mutableStateOf(false)

    /** Reads every scroll that moves content under the glass. */
    val motion: () -> Unit = {
        pager.currentPage
        pager.currentPageOffsetFraction
        apps.firstVisibleItemIndex
        apps.firstVisibleItemScrollOffset
        stacks.currentPage
        stacks.currentPageOffsetFraction
        insights.firstVisibleItemIndex
        insights.firstVisibleItemScrollOffset
        results.firstVisibleItemIndex
        results.firstVisibleItemScrollOffset
    }
}

@Composable
fun rememberHomeUi(): HomeUi {
    // Builds the next screenful in idle time, so a fling never composes on a frame.
    val window = remember { LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 0.5f) }
    val pager = rememberPagerState { HomeTabs.size }
    val apps = rememberLazyListState(cacheWindow = window)
    // The cards that exist set the page count, once home knows them.
    val stackCount = remember { mutableIntStateOf(1) }
    val stacks = rememberPagerState { stackCount.intValue }
    val results = rememberLazyListState(cacheWindow = window)
    val insights = rememberLazyListState(cacheWindow = window)
    return remember { HomeUi(pager, apps, results, insights, stacks, stackCount) }
}

private val HomeTabs = listOf(DockTab("Apps", Icons.Rounded.Apps), DockTab("Insights", Icons.Rounded.DonutLarge))

/**
 * Home: two pages side by side, a grid of apps sorted into their frameworks and the insights,
 * under floating glass: the search bar at the top and the tab bar at the bottom. Search lays its
 * results over the pages as a layer of its own, so they keep their place beneath.
 */
@Composable
fun HomeScreen(vm: AppsViewModel, ui: HomeUi, modifier: Modifier = Modifier) {
    val home by vm.home.collectAsStateWithLifecycle()
    val filters by vm.filters.collectAsStateWithLifecycle()
    val p = palette
    val scope = rememberCoroutineScope()
    val backdrop = rememberBackdrop()
    val page by remember { derivedStateOf { ui.pager.targetPage } }
    val searching = filters.searching
    val stacks = remember(home.rows, home.frameworkStats) { stacksOf(home) }
    SideEffect { ui.stackCount.intValue = stacks.size }

    fun openPage(i: Int) {
        scope.launch { ui.pager.animateScrollToPage(i, animationSpec = Motion.smooth()) }
    }

    // Back undoes one thing at a time: search, then the page.
    BackHandler(enabled = searching || page != 0) {
        if (searching) vm.closeSearch() else openPage(0)
    }

    // The neighbouring page, then the search layer, are built once things are quiet, so the first
    // swipe and the first tap on search have nothing to wait for.
    var pagesReady by remember { mutableStateOf(false) }
    var searchReady by remember { mutableStateOf(false) }
    LaunchedEffect(home.loaded) {
        if (home.loaded) {
            delay(700)
            pagesReady = true
            delay(300)
            searchReady = true
        }
    }
    val reveal = remember { Animatable(if (searching) 1f else 0f) }
    val revealed by remember { derivedStateOf { reveal.value > 0f } }
    LaunchedEffect(searching) {
        reveal.animateTo(if (searching) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = if (searching) 500f else 700f))
        // Cleared only once out of sight; the full list is then in place for the next search.
        if (!searching) vm.setQuery("")
    }

    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().backdropSource(backdrop).page(p)) {
            Box(
                (if (searching) Modifier.clearAndSetSemantics {} else Modifier).graphicsLayer {
                    // The pages sink back a little as the search layer comes up over them.
                    val s = 1f - 0.05f * reveal.value
                    scaleX = s
                    scaleY = s
                },
            ) {
                HorizontalPager(ui.pager, beyondViewportPageCount = if (pagesReady) 1 else 0, modifier = Modifier.fillMaxSize()) { i ->
                    if (i == 0) {
                        AppsPage(home, stacks, vm, ui)
                    } else {
                        InsightsPage(
                            home, ui.insights,
                            onFramework = { id ->
                                val at = stacks.indexOfFirst { it.id == id }
                                if (at >= 0) scope.launch {
                                    ui.apps.scrollToItem(0)
                                    ui.stacks.scrollToPage(at)
                                }
                                openPage(0)
                            },
                            onLibrary = vm::openSearch,
                        )
                    }
                }
            }
            if (searchReady || searching || revealed) {
                Box(
                    Modifier.layout { measurable, constraints ->
                        val layer = measurable.measure(constraints)
                        layout(layer.width, layer.height) {
                            // Not placed while hidden: nothing to draw, touch or read aloud.
                            if (searching || revealed) layer.placeWithLayer(0, 0) {
                                alpha = reveal.value.coerceIn(0f, 1f)
                                val s = 1.04f - 0.04f * reveal.value
                                scaleX = s
                                scaleY = s
                                transformOrigin = TransformOrigin(0.5f, 0f)
                            }
                        }
                    },
                ) { SearchLayer(home, filters.query, vm, ui.results) }
            }
            TopFade(ui, searching)
        }

        SearchBar(
            backdrop = backdrop,
            searching = searching,
            query = filters.query,
            onQuery = vm::setQuery,
            onOpen = {
                scope.launch { ui.results.scrollToItem(0) }
                vm.openSearch()
            },
            onClose = vm::closeSearch,
            placeholder = "Apps, libraries, versions",
            observe = ui.motion,
        )

        val scanning = home.loaded && !searching && (home.quick.running || home.deep.running)
        AnimatedVisibility(
            visible = scanning,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = DockHeight + 22.dp),
            enter = fadeIn(tween(220)) + slideInVertically(Motion.bouncy()) { it },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(260)) { it },
        ) {
            val quick = home.quick.running
            val text = if (quick) "Detecting frameworks  ${home.quick.done}/${home.quick.total}" else "Reading libraries  ${home.deep.done}/${home.deep.total}"
            ScanPill(text, if (quick) home.quick.fraction else home.deep.fraction, backdrop, observe = ui.motion)
        }

        TabBar(backdrop, hidden = searching, modifier = Modifier.align(Alignment.BottomCenter), observe = ui.motion) {
            DockTabs(
                tabs = HomeTabs,
                selected = page,
                position = { ui.pager.currentPage + ui.pager.currentPageOffsetFraction },
                onSelect = ::openPage,
                // Tapping the page you are on returns it to the top.
                onReselect = { i -> scope.launch { if (i == 0) ui.apps.animateScrollToItem(0) else ui.insights.animateScrollToItem(0) } },
            )
        }
    }
}

/** How far a page has scrolled while its first item shows, in px; large once that is gone. */
internal fun headerScroll(index: Int, offset: Int): Float = if (index == 0) offset.toFloat() else 100_000f

/** Content fades out under the search bar instead of sliding under it with a hard edge. */
@Composable
private fun TopFade(ui: HomeUi, searching: Boolean) {
    val p = palette
    Box(
        Modifier
            .fillMaxWidth()
            .height(searchClearance() + 6.dp)
            .graphicsLayer {
                val s = when {
                    searching -> headerScroll(ui.results.firstVisibleItemIndex, ui.results.firstVisibleItemScrollOffset)
                    ui.pager.currentPage == 0 -> headerScroll(ui.apps.firstVisibleItemIndex, ui.apps.firstVisibleItemScrollOffset)
                    else -> headerScroll(ui.insights.firstVisibleItemIndex, ui.insights.firstVisibleItemScrollOffset)
                }
                alpha = (s / 40.dp.toPx()).coerceIn(0f, 1f)
            }
            .drawBehind { drawRect(Brush.verticalGradient(0f to p.bgTop, 0.6f to p.bgTop.copy(alpha = 0.85f), 1f to p.bgTop.copy(alpha = 0f))) },
    )
}

/** A large title that sinks back and fades as its page scrolls; [scroll] is read while drawing. */
@Composable
internal fun LargeTitle(title: String, subtitle: String, scroll: () -> Float, modifier: Modifier = Modifier) =
    LargeTitle(title, AnnotatedString(subtitle), scroll, modifier)

@Composable
internal fun LargeTitle(title: String, subtitle: AnnotatedString, scroll: () -> Float, modifier: Modifier = Modifier) {
    val p = palette
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = scroll()
                alpha = (1f - s / 72.dp.toPx()).coerceIn(0f, 1f)
                val k = 1f - 0.08f * (s / 72.dp.toPx()).coerceIn(0f, 1f)
                scaleX = k
                scaleY = k
                transformOrigin = TransformOrigin(0f, 1f)
            }
            .padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
    ) {
        Text(title, style = Type.largeTitle, color = p.text, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = Type.body, color = p.textDim)
    }
}

// ---- apps ----------------------------------------------------------------------------------

/** A card in the stack: every app, or the apps of one framework. */
@Immutable
internal data class Stack(val id: String?, val name: String, val rows: List<AppRow>, val share: Float)

/** "All apps" first, then each framework, the largest first. */
private fun stacksOf(home: HomeState): List<Stack> {
    val total = home.rows.size.coerceAtLeast(1)
    val byFramework = home.rows.groupBy { it.framework?.id }
    return buildList {
        add(Stack(null, "All apps", home.rows, 1f))
        home.frameworkStats.forEach { s ->
            val rows = byFramework[s.id] ?: return@forEach
            add(Stack(s.id, s.name, rows, rows.size / total.toFloat()))
        }
    }
}

private val placement = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)
private val CardShape = RoundedCornerShape(30.dp)

/**
 * Apps, by framework: a row of cards to swipe through, one per framework, and under it the apps
 * of the card in front. Rows in both the old and the new card glide to their new place.
 */
@Composable
private fun AppsPage(home: HomeState, stacks: List<Stack>, vm: AppsViewModel, ui: HomeUi) {
    val p = palette
    val state = ui.apps
    val scope = rememberCoroutineScope()
    val current by remember(stacks) { derivedStateOf { stacks.getOrNull(ui.stacks.targetPage) ?: stacks.firstOrNull() } }
    val rows = remember(current, ui.recent) {
        val r = current?.rows.orEmpty()
        if (ui.recent) r.sortedByDescending { it.app.lastUpdateTime } else r.sortedBy { it.app.label.lowercase() }
    }
    LazyColumn(
        state = state,
        contentPadding = PaddingValues(top = searchClearance(), bottom = dockClearance()),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "title", contentType = "title") {
            val sub = when {
                !home.loaded -> "Looking around…"
                home.frameworkStats.size == 1 -> "${home.poolSize} installed, all ${home.frameworkStats[0].name}"
                else -> "${home.poolSize} installed · ${home.frameworkStats.size} frameworks"
            }
            LargeTitle("Apps", sub, { headerScroll(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset) }, Modifier.padding(horizontal = 10.dp))
        }
        item(key = "stacks", contentType = "stacks") {
            if (!home.loaded) {
                Box(Modifier.padding(start = 28.dp, end = 28.dp, top = 14.dp).fillMaxWidth().height(CardHeight).shimmer(CardShape))
            } else {
                Stacks(stacks, ui.stacks, vm) { i -> scope.launch { ui.stacks.animateScrollToPage(i, animationSpec = Motion.smooth()) } }
            }
        }
        item(key = "controls", contentType = "controls") {
            ListHeading(if (home.loaded) rows.size else null, ui.recent) { ui.recent = it }
        }
        if (!home.loaded) {
            items(8, key = { "skeleton-$it" }, contentType = { "skeleton" }) { i -> SkeletonRow(Modifier.groupCell(p, first = i == 0, last = i == 7, dividerInset = RowInset)) }
        }
        itemsIndexed(rows, key = { _, row -> row.app.packageName }, contentType = { _, _ -> "app" }) { index, row ->
            AppRowView(
                row, vm, "",
                Modifier
                    .animateItem(fadeInSpec = tween(220), placementSpec = placement, fadeOutSpec = tween(120))
                    .popInOnce(row.app.packageName, ui.reveal, minOf(index, 12))
                    .groupCell(p, first = index == 0, last = index == rows.lastIndex, dividerInset = RowInset),
                updated = if (ui.recent) row.app.lastUpdateTime else null,
            )
        }
        if (home.loaded && home.rows.isEmpty()) item(key = "empty") {
            EmptyState("Nothing here", "No apps were found.", Icons.Rounded.SearchOff)
        }
    }
}

private val CardHeight = 164.dp

/** The cards, one in front and its neighbours peeking in at either side, smaller and dimmer. */
@Composable
private fun Stacks(stacks: List<Stack>, pager: PagerState, vm: AppsViewModel, onPick: (Int) -> Unit) {
    val density = LocalDensity.current
    // Past the last card the swipe stays with the cards and goes round to the first, rather
    // than spilling over into the pages behind.
    val wrap = remember(pager) {
        object : NestedScrollConnection {
            var pulled = 0f
            val atEnd get() = pager.pageCount > 1 && pager.currentPage == pager.pageCount - 1

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!atEnd || available.x >= 0f) return Offset.Zero
                pulled += available.x
                return Offset(available.x, 0f)
            }

            var wrapping = false

            override suspend fun onPreFling(available: Velocity): Velocity {
                wrapping = atEnd && (pulled < -with(density) { 48.dp.toPx() } || (pulled < 0f && available.x < -600f))
                pulled = 0f
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                pulled = 0f
                // Once the cards have settled on the last one, they go round to the first.
                if (wrapping) {
                    wrapping = false
                    pager.animateScrollToPage(0, animationSpec = Motion.smooth())
                    return available
                }
                // A fling that ends at the last card stops there too.
                return if (atEnd && available.x < 0f) available else Velocity.Zero
            }
        }
    }
    HorizontalPager(
        state = pager,
        contentPadding = PaddingValues(horizontal = 28.dp),
        pageSpacing = 12.dp,
        key = { stacks.getOrNull(it)?.id ?: "all" },
        modifier = Modifier.padding(top = 14.dp).fillMaxWidth().nestedScroll(wrap),
    ) { i ->
        val stack = stacks[i]
        StackCard(
            stack, vm,
            Modifier.graphicsLayer {
                val away = abs(pager.currentPage - i + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                val s = 1f - 0.07f * away
                scaleX = s
                scaleY = s
                alpha = 1f - 0.4f * away
            },
        ) { onPick(i) }
    }
    // Where you are among the cards.
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
        val p = palette
        stacks.forEachIndexed { i, s ->
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(6.dp)
                    .graphicsLayer {
                        val near = 1f - abs(pager.currentPage - i + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                        alpha = 0.25f + 0.75f * near
                        val k = 1f + 0.35f * near
                        scaleX = k
                        scaleY = k
                    }
                    .clip(CircleShape)
                    .background(s.id?.let(::frameworkColor) ?: p.text),
            )
        }
    }
}

/** A framework's card: its name large, how much of the phone it is, and a few of its apps. */
@Composable
private fun StackCard(stack: Stack, vm: AppsViewModel, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = palette
    val color = stack.id?.let(::frameworkColor) ?: p.accent
    val fill = remember(color, p) { lerp(p.raised, color, if (stack.id == null) 0.04f else if (p.dark) 0.15f else 0.10f) }
    Column(
        modifier
            .fillMaxWidth()
            .height(CardHeight)
            .bouncyClickable(scaleDown = 0.97f, light = CardShape, onClick = onClick)
            .sheet(CardShape, p, fill = fill)
            .drawBehind {
                // Light falls on the card from above: its colour is a shade stronger at the top.
                drawRect(Brush.verticalGradient(0f to color.copy(alpha = if (p.dark) 0.14f else 0.10f), 0.7f to Color.Transparent))
            }
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
            Text(if (stack.id == null) "EVERYTHING" else "FRAMEWORK", style = Type.overline, color = p.textDim, modifier = Modifier.weight(1f))
            if (stack.id != null) Text("${(stack.share * 100).roundToInt()}%", style = Type.label, color = p.textDim)
        }
        Spacer(Modifier.weight(1f))
        Text(stack.name, style = Type.largeTitle.copy(fontSize = 30.sp, lineHeight = 36.sp), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Faces(stack.rows, vm, fill, Modifier.weight(1f))
            Text(if (stack.rows.size == 1) "1 app" else "${stack.rows.size} apps", style = Type.label.copy(fontSize = 14.sp), color = p.textDim)
        }
    }
}

/** The first few apps' icons, overlapping like a hand of cards. */
@Composable
private fun Faces(rows: List<AppRow>, vm: AppsViewModel, ring: Color, modifier: Modifier = Modifier) {
    val p = palette
    val shown = remember(rows) { rows.take(5) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy((-7).dp), verticalAlignment = Alignment.CenterVertically) {
        shown.forEach { row ->
            key(row.app.packageName) {
                // A ring in the card's colour parts each icon from the one it overlaps.
                Box(Modifier.size(34.dp).clip(CircleShape).background(ring), contentAlignment = Alignment.Center) {
                    AppIcon(row.app.packageName, vm, 29.dp, Modifier.clip(CircleShape))
                }
            }
        }
        val more = rows.size - shown.size
        if (more > 0) {
            Spacer(Modifier.width(14.dp))
            Text("+$more", style = Type.label, color = p.textDim)
        }
    }
}

/** How many apps the list holds, and whether it runs A to Z or newest first. */
@Composable
private fun ListHeading(count: Int?, recent: Boolean, onRecent: (Boolean) -> Unit) {
    val p = palette
    Row(Modifier.fillMaxWidth().padding(start = 26.dp, end = 16.dp, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when (count) {
                null -> "APPS"
                1 -> "1 APP"
                else -> "$count APPS"
            },
            style = Type.overline, color = p.textDim, modifier = Modifier.weight(1f),
        )
        Row(Modifier.sheet(CircleShape, p).padding(3.dp)) {
            SortChip("A–Z", !recent) { onRecent(false) }
            SortChip("Recent", recent) { onRecent(true) }
        }
    }
}

@Composable
private fun SortChip(text: String, on: Boolean, onClick: () -> Unit) {
    val p = palette
    val bg by animateColorAsState(if (on) p.thumb else Color.Transparent, tween(220), label = "chip")
    Box(
        Modifier
            .clip(CircleShape)
            .background(bg)
            .bouncyClickable(scaleDown = 0.94f, haptic = true, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp),
    ) { Text(text, style = Type.label.copy(fontSize = 12.sp), color = if (on) p.text else p.textDim) }
}

@Composable
private fun SkeletonRow(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).shimmer(RoundedCornerShape(14.dp)))
        Spacer(Modifier.width(16.dp))
        Column {
            Box(Modifier.size(120.dp, 12.dp).shimmer(CircleShape))
            Spacer(Modifier.height(8.dp))
            Box(Modifier.size(80.dp, 10.dp).shimmer(CircleShape))
        }
    }
}

// ---- search --------------------------------------------------------------------------------

/** Results from under the search bar down to the keyboard. Scrolling them puts the keyboard away. */
@Composable
private fun SearchLayer(home: HomeState, query: String, vm: AppsViewModel, list: LazyListState) {
    val p = palette
    val focusManager = LocalFocusManager.current
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress }.filter { it }.collect { focusManager.clearFocus() }
    }
    // Each new query shows its best matches, not wherever the last list was scrolled to.
    val lastQuery = remember { arrayOf(query) }
    LaunchedEffect(query) {
        if (lastQuery[0] != query) {
            lastQuery[0] = query
            list.requestScrollToItem(0)
        }
    }
    val q = query.trim()
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(top = searchClearance() + 6.dp, bottom = dockClearance()),
        modifier = Modifier
            .fillMaxSize()
            .page(p)
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
    ) {
        if (q.isEmpty() && home.topLibraries.isNotEmpty()) {
            item(key = "suggestions-h", contentType = "label") {
                Text("Common libraries", style = Type.label, color = p.textDim, modifier = Modifier.padding(start = 22.dp, top = 6.dp, bottom = 10.dp))
            }
            item(key = "suggestions", contentType = "suggestions") { Suggestions(home.topLibraries, vm::setQuery) }
        }
        appRows(home.results, vm, q)
        if (home.loaded && home.results.isEmpty()) item(key = "empty", contentType = "empty") {
            EmptyState("No results", "No app, library or version matches “$q”.", Icons.Rounded.SearchOff, Modifier.animateItem())
        }
    }
}

/** Common libraries to search for with one tap. */
@Composable
private fun Suggestions(libraries: List<LibraryStat>, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    LazyRow(
        modifier.fillMaxWidth().padding(bottom = 16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(libraries, key = { it.id }) { lib ->
            Box(
                Modifier
                    .height(38.dp)
                    .bouncyClickable(scaleDown = 0.94f, haptic = true, light = CircleShape) { onPick(lib.name) }
                    .sheet(CircleShape, p)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text(lib.name, style = Type.label, color = p.text, maxLines = 1) }
        }
    }
}

private val RowInset = 76.dp

/** Results as one glass card. */
private fun LazyListScope.appRows(rows: List<AppRow>, vm: AppsViewModel, query: String) {
    itemsIndexed(rows, key = { _, row -> row.app.packageName }, contentType = { _, _ -> "app" }) { index, row ->
        AppRowView(
            row, vm, query,
            Modifier
                .animateItem(fadeInSpec = tween(200), placementSpec = placement, fadeOutSpec = tween(120))
                .groupCell(palette, first = index == 0, last = index == rows.lastIndex, dividerInset = RowInset),
        )
    }
}

@Composable
private fun AppRowView(row: AppRow, vm: AppsViewModel, query: String, modifier: Modifier = Modifier, updated: Long? = null) {
    val p = palette
    Row(
        modifier
            .fillMaxWidth()
            .clickable { vm.open(row.app) }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(row.app.packageName, vm, 42.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(highlighted(row.app.label, query, p.accent), style = Type.titleSm, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            val fw = row.framework
            when {
                row.match != null -> Text(highlighted(row.match, query, p.accent), style = Type.bodySm, color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                fw != null -> FrameworkLabel(fw.id, fw.shortName, row.libraryCount)
                else -> Box(Modifier.padding(vertical = 2.dp).size(84.dp, 14.dp).shimmer(CircleShape))
            }
        }
        Spacer(Modifier.width(8.dp))
        if (updated != null) {
            val ago = remember(updated) { DateUtils.getRelativeTimeSpanString(updated, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString() }
            Text(ago, style = Type.label.copy(fontSize = 12.sp), color = p.textFaint, maxLines = 1)
            Spacer(Modifier.width(4.dp))
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = p.textFaint.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
    }
}

/** [text] with the part that matched [query] in [color]. */
@Composable
private fun highlighted(text: String, query: String, color: Color): AnnotatedString = remember(text, query, color) {
    val at = if (query.isEmpty()) -1 else text.indexOf(query, ignoreCase = true)
    buildAnnotatedString {
        append(text)
        if (at >= 0) addStyle(SpanStyle(color = color), at, at + query.length)
    }
}

/** "Flutter · 50 libraries" beside a dot in the framework's colour; the count joins once it is known. */
@Composable
private fun FrameworkLabel(id: String, name: String, libraries: Int?) {
    val p = palette
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(frameworkColor(id)))
        Spacer(Modifier.width(7.dp))
        val text = when (libraries) {
            null, 0 -> name
            1 -> "$name  ·  1 library"
            else -> "$name  ·  $libraries libraries"
        }
        Text(text, style = Type.bodySm, color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small tinted capsule of glass naming the framework. */
@Composable
fun FrameworkBadge(id: String, name: String, modifier: Modifier = Modifier) {
    val p = palette
    val color = frameworkColor(id)
    Row(
        modifier
            .sheet(CircleShape, p, fill = color.copy(alpha = if (p.dark) 0.16f else 0.14f))
            .padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(name, style = Type.label.copy(fontSize = 12.sp), color = if (p.dark) color else p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
