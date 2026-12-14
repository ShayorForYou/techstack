@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.techstack.ui.home

import dev.techstack.ui.components.DockTabs
import dev.techstack.ui.components.DockTab
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.techstack.ui.AppRow
import dev.techstack.ui.AppsViewModel
import dev.techstack.ui.FrameworkStat
import dev.techstack.ui.HomeState
import dev.techstack.ui.LibraryStat
import dev.techstack.ui.components.AppIcon
import dev.techstack.ui.components.Backdrop
import dev.techstack.ui.components.DockHeight
import dev.techstack.ui.components.EmptyState
import dev.techstack.ui.components.GlassDock
import dev.techstack.ui.components.Reveal
import dev.techstack.ui.components.ScanPill
import dev.techstack.ui.components.SlidingPillRow
import dev.techstack.ui.components.backdropSource
import dev.techstack.ui.components.bouncyClickable
import dev.techstack.ui.components.card
import dev.techstack.ui.components.dockClearance
import dev.techstack.ui.components.glass
import dev.techstack.ui.components.groupCell
import dev.techstack.ui.components.popInOnce
import dev.techstack.ui.components.rememberBackdrop
import dev.techstack.ui.components.sharedTitle
import dev.techstack.ui.components.shimmer
import dev.techstack.ui.theme.Motion
import dev.techstack.ui.theme.Palette
import dev.techstack.ui.theme.Type
import dev.techstack.ui.theme.frameworkColor
import dev.techstack.ui.theme.palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Everything about the home screen that outlives a visit to an app's page. */
@Stable
class HomeUi(val pager: PagerState, val apps: LazyListState, val results: LazyListState, val insights: LazyListState) {
    val reveal = Reveal()

    /** Reads every scroll that moves content under the glass. */
    val motion: () -> Unit = {
        pager.currentPage
        pager.currentPageOffsetFraction
        apps.firstVisibleItemIndex
        apps.firstVisibleItemScrollOffset
        insights.firstVisibleItemIndex
        insights.firstVisibleItemScrollOffset
        results.firstVisibleItemIndex
        results.firstVisibleItemScrollOffset
    }
}

@Composable
fun rememberHomeUi(): HomeUi {
    // Builds the next screenful of rows in idle time, so a fling never composes on a frame.
    val window = remember { LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 0.5f) }
    val pager = rememberPagerState { HomeTabs.size }
    val apps = rememberLazyListState(cacheWindow = window)
    val results = rememberLazyListState(cacheWindow = window)
    val insights = rememberLazyListState(cacheWindow = window)
    return remember { HomeUi(pager, apps, results, insights) }
}

private val HomeTabs = listOf(DockTab("Apps", Icons.Rounded.Apps), DockTab("Insights", Icons.Rounded.DonutLarge))
private val ChipsHeight = 44.dp

/**
 * Two pages side by side, Apps and Insights, under floating glass: the framework filter at the
 * top and the dock at the bottom. Search fades in as its own layer, so the pages beneath keep
 * their place.
 */
@Composable
fun HomeScreen(vm: AppsViewModel, ui: HomeUi) {
    val home by vm.home.collectAsStateWithLifecycle()
    val filters by vm.filters.collectAsStateWithLifecycle()
    val p = palette
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val scope = rememberCoroutineScope()
    val backdrop = rememberBackdrop()
    val page by remember { derivedStateOf { ui.pager.targetPage } }
    val searching = filters.searching

    fun openPage(i: Int) {
        scope.launch { ui.pager.animateScrollToPage(i, animationSpec = Motion.smooth()) }
    }

    fun pickFramework(id: String?) {
        if (id == null) vm.clearFramework() else vm.selectFramework(id)
        // A new list starts at its top, with the filter still pinned in view.
        if (ui.apps.firstVisibleItemIndex > 1) scope.launch { ui.apps.scrollToItem(1) }
    }

    // Back undoes one thing at a time: search, then the page, then the filter.
    BackHandler(enabled = searching || page != 0 || filters.framework != null) {
        when {
            searching -> vm.closeSearch()
            page != 0 -> openPage(0)
            else -> vm.clearFramework()
        }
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
        reveal.animateTo(if (searching) 1f else 0f, tween(if (searching) 220 else 180))
        // Cleared only once out of sight; the full list is then in place for the next search.
        if (!searching) vm.setQuery("")
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().backdropSource(backdrop).background(p.bg)) {
            Box(if (searching) Modifier.clearAndSetSemantics {} else Modifier) {
                Ambient(filters.framework, ui)
                HorizontalPager(ui.pager, beyondViewportPageCount = if (pagesReady) 1 else 0, modifier = Modifier.fillMaxSize()) { i ->
                    if (i == 0) {
                        AppsPage(home, vm, ui, top)
                    } else {
                        InsightsPage(
                            home, ui.insights, top,
                            onFramework = { id ->
                                if (filters.framework != id) vm.selectFramework(id)
                                scope.launch { ui.apps.scrollToItem(0) }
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
                                alpha = reveal.value
                                translationY = (1f - reveal.value) * 48.dp.toPx()
                            }
                        }
                    },
                ) { SearchLayer(home, filters.query, vm, ui.results, top) }
            }
            TopEdge(top, ui, searching)
        }

        AnimatedVisibility(
            visible = !searching && home.frameworkStats.size > 1,
            modifier = Modifier.offset {
                val item = ui.apps.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "chips" }
                val rest = item?.offset ?: if (ui.apps.firstVisibleItemIndex == 0) 10_000 else 0
                val x = -(ui.pager.currentPage + ui.pager.currentPageOffsetFraction) * ui.pager.layoutInfo.pageSize
                IntOffset(x.roundToInt(), top.roundToPx() + rest.coerceAtLeast(6.dp.roundToPx()))
            },
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(120)),
        ) {
            FrameworkChips(home.frameworkStats, filters.framework, ::pickFramework, backdrop, ui.motion)
        }

        val scanning = home.loaded && !searching && (home.quick.running || home.deep.running)
        AnimatedVisibility(
            visible = scanning,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = DockHeight + 20.dp),
            enter = fadeIn(tween(220)) + slideInVertically(Motion.bouncy()) { it },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(260)) { it },
        ) {
            val quick = home.quick.running
            val text = if (quick) "Detecting frameworks  ${home.quick.done}/${home.quick.total}" else "Reading libraries  ${home.deep.done}/${home.deep.total}"
            ScanPill(text, if (quick) home.quick.fraction else home.deep.fraction, backdrop, observe = ui.motion)
        }

        GlassDock(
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
            modifier = Modifier.align(Alignment.BottomCenter),
            observe = ui.motion,
        ) {
            DockTabs(
                tabs = HomeTabs,
                selected = page,
                position = { ui.pager.currentPage + ui.pager.currentPageOffsetFraction },
                onSelect = ::openPage,
                // Tapping the page you are on returns it to the top.
                onReselect = { i -> scope.launch { (if (i == 0) ui.apps else ui.insights).animateScrollToItem(0) } },
            )
        }
    }
}

/** A list's scroll while its first item is showing, in px; large once that is gone. */
private fun LazyListState.headerScroll(): Float =
    if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset.toFloat() else 100_000f

// ---- backdrop ------------------------------------------------------------------------------

/** Soft light behind the large title. It takes the picked framework's colour and leaves with the scroll. */
@Composable
private fun Ambient(selected: String?, ui: HomeUi) {
    val p = palette
    val c1 = animateColorAsState(selected?.let(::frameworkColor) ?: p.accent, tween(700), label = "c1")
    val c2 = animateColorAsState(selected?.let(::frameworkColor) ?: p.accent2, tween(700), label = "c2")
    val strength = if (p.dark) 0.24f else 0.16f
    Box(
        Modifier
            .fillMaxWidth()
            .height(380.dp)
            .graphicsLayer {
                // Each page has its own scroll; blend between them as they slide past.
                val x = (ui.pager.currentPage + ui.pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                val fade = 300.dp.toPx()
                val a = (1f - ui.apps.headerScroll() / fade).coerceIn(0f, 1f)
                val b = (1f - ui.insights.headerScroll() / fade).coerceIn(0f, 1f)
                alpha = a + (b - a) * x
                translationX = -x * 60.dp.toPx()
            }
            .drawBehind {
                fun pool(color: Color, cx: Float, cy: Float, r: Float) = drawCircle(
                    Brush.radialGradient(listOf(color.copy(alpha = strength), Color.Transparent), center = Offset(cx, cy), radius = r),
                    radius = r, center = Offset(cx, cy),
                )
                pool(c1.value, size.width * 0.15f, 0f, size.width * 0.8f)
                pool(c2.value, size.width * 1.0f, size.height * 0.1f, size.width * 0.65f)
            },
    )
}

/** Content dissolves under the status bar instead of meeting a hard line. */
@Composable
private fun TopEdge(top: Dp, ui: HomeUi, searching: Boolean) {
    val p = palette
    Box(
        Modifier
            .fillMaxWidth()
            .height(top + 34.dp)
            .graphicsLayer {
                val list = if (searching) ui.results else if (ui.pager.currentPage == 0) ui.apps else ui.insights
                alpha = (list.headerScroll() / 48.dp.toPx()).coerceIn(0f, 1f)
            }
            .drawBehind { drawRect(Brush.verticalGradient(0f to p.bg, 0.5f to p.bg.copy(alpha = 0.8f), 1f to Color.Transparent)) },
    )
}

// ---- apps page -----------------------------------------------------------------------------

@Composable
private fun AppsPage(home: HomeState, vm: AppsViewModel, ui: HomeUi, top: Dp) {
    val p = palette
    LazyColumn(
        state = ui.apps,
        contentPadding = PaddingValues(top = top, bottom = dockClearance()),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "title", contentType = "title") {
            LargeTitle("Apps", if (home.loaded) "${home.poolSize} installed" else "Looking around…", ui.apps)
        }
        // Holds the place the floating filter rests in before it pins to the top.
        item(key = "chips", contentType = "chips") { Spacer(Modifier.fillMaxWidth().height(ChipsHeight + 14.dp)) }

        if (!home.loaded) {
            items(8, key = { "skeleton-$it" }, contentType = { "skeleton" }) { SkeletonRow(Modifier.groupCell(p, it == 0, it == 7, RowInset)) }
        }
        appRows(home.rows, vm, "", "app", p, ui.reveal)
        if (home.loaded && home.rows.isEmpty()) item(key = "empty", contentType = "empty") {
            EmptyState("Nothing here", "No apps use this framework.", Icons.Rounded.SearchOff, Modifier.animateItem())
        }
    }
}

@Composable
internal fun LargeTitle(title: String, subtitle: String, list: LazyListState) {
    val p = palette
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                // Sinks back and fades as the list takes over.
                val s = list.headerScroll()
                alpha = (1f - s / 72.dp.toPx()).coerceIn(0f, 1f)
                val k = 1f - 0.08f * (s / 72.dp.toPx()).coerceIn(0f, 1f)
                scaleX = k
                scaleY = k
                transformOrigin = TransformOrigin(0f, 1f)
            }
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 16.dp),
    ) {
        Text(title, style = Type.largeTitle, color = p.text, modifier = Modifier.semantics { heading() })
        Text(subtitle, style = Type.body, color = p.textDim)
    }
}

/** "All" plus one chip per framework in a glass capsule; a pill glides to the picked one. */
@Composable
private fun FrameworkChips(stats: List<FrameworkStat>, selected: String?, onSelect: (String?) -> Unit, backdrop: Backdrop, observe: () -> Unit) {
    val p = palette
    val index = if (selected == null) 0 else (stats.indexOfFirst { it.id == selected } + 1)
    val pos = remember { Animatable(index.toFloat()) }
    LaunchedEffect(index) { pos.animateTo(index.toFloat(), Motion.snappy()) }
    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(ChipsHeight).glass(backdrop, p, observe = observe).clip(CircleShape), contentAlignment = Alignment.CenterStart) {
        SlidingPillRow(
            count = stats.size + 1,
            selected = index,
            position = { pos.value },
            pill = p.text.copy(alpha = if (p.dark) 0.15f else 0.09f),
            contentPadding = 4.dp,
            spacing = 0.dp,
        ) { i ->
            val s = if (i == 0) null else stats.getOrNull(i - 1)
            val on = i == index
            val fg by animateColorAsState(if (on) p.text else p.textDim, tween(200), label = "fg")
            Row(
                Modifier
                    .height(ChipsHeight - 8.dp)
                    .semantics { this.selected = on }
                    .bouncyClickable(scaleDown = 0.94f, haptic = true) { onSelect(s?.id) }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (s != null) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(frameworkColor(s.id)))
                    Spacer(Modifier.width(7.dp))
                }
                Text(s?.name ?: "All", style = Type.label.copy(fontSize = 14.sp), color = fg, maxLines = 1)
                if (s != null) {
                    Spacer(Modifier.width(6.dp))
                    Text("${s.count}", style = Type.label, color = p.textDim)
                }
            }
        }
    }
}

// ---- search --------------------------------------------------------------------------------

/** Results from the status bar down to the keyboard. Scrolling them puts the keyboard away. */
@Composable
private fun SearchLayer(home: HomeState, query: String, vm: AppsViewModel, list: LazyListState, top: Dp) {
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
        contentPadding = PaddingValues(top = top + 8.dp, bottom = dockClearance()),
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
    ) {
        if (q.isEmpty() && home.topLibraries.isNotEmpty()) {
            item(key = "suggestions", contentType = "suggestions") { Suggestions(home.topLibraries, vm::setQuery, Modifier.animateItem()) }
        }
        appRows(home.results, vm, q, "result", p, null)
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
        modifier.fillMaxWidth().padding(bottom = 10.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(libraries, key = { it.id }) { lib ->
            Box(
                Modifier
                    .height(38.dp)
                    .bouncyClickable(scaleDown = 0.94f, haptic = true) { onPick(lib.name) }
                    .card(CircleShape, p)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text(lib.name, style = Type.label, color = p.text, maxLines = 1) }
        }
    }
}

// ---- app rows ------------------------------------------------------------------------------

private val placement = spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)
private val RowInset = 76.dp

/**
 * Apps as one grouped surface. [origin] keeps the shared icon and title of a search result
 * apart from the same app's row in the list beneath it.
 */
private fun LazyListScope.appRows(rows: List<AppRow>, vm: AppsViewModel, query: String, origin: String, p: Palette, reveal: Reveal?) {
    itemsIndexed(rows, key = { _, row -> row.app.packageName }, contentType = { _, _ -> "app" }) { index, row ->
        val moving = Modifier.animateItem(fadeInSpec = tween(200), placementSpec = placement, fadeOutSpec = tween(120))
        AppRowView(
            row, vm, query, origin,
            (if (reveal != null) moving.popInOnce(row.app.packageName, reveal, index + 1) else moving)
                .groupCell(p, first = index == 0, last = index == rows.lastIndex, dividerInset = RowInset),
        )
    }
}

@Composable
private fun AppRowView(row: AppRow, vm: AppsViewModel, query: String, origin: String, modifier: Modifier = Modifier) {
    val p = palette
    val pkg = row.app.packageName
    Row(
        modifier
            .fillMaxWidth()
            .clickable { vm.open(row.app) }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(pkg, vm, 46.dp, sharedKey = "icon-$origin-$pkg")
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                highlighted(row.app.label, query, p.accent), style = Type.titleSm.copy(fontSize = 16.sp), color = p.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.sharedTitle("title-$origin-$pkg"),
            )
            Spacer(Modifier.height(3.dp))
            val fw = row.framework
            when {
                row.match != null -> Text(highlighted(row.match, query, p.accent), style = Type.bodySm, color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                fw != null -> FrameworkLabel(fw.id, fw.shortName, row.libraryCount)
                else -> Box(Modifier.padding(vertical = 2.dp).size(84.dp, 14.dp).shimmer(CircleShape))
            }
        }
        Spacer(Modifier.width(8.dp))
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

/** A small tinted capsule naming the framework. */
@Composable
fun FrameworkBadge(id: String, name: String, modifier: Modifier = Modifier) {
    val p = palette
    val color = frameworkColor(id)
    Row(
        modifier
            .clip(CircleShape)
            .background(color.copy(alpha = if (p.dark) 0.14f else 0.12f))
            .padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(name, style = Type.label.copy(fontSize = 12.sp), color = if (p.dark) color else p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SkeletonRow(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).shimmer(RoundedCornerShape(14.dp)))
        Spacer(Modifier.width(16.dp))
        Column {
            Box(Modifier.size(150.dp, 13.dp).shimmer(CircleShape))
            Spacer(Modifier.height(10.dp))
            Box(Modifier.size(72.dp, 12.dp).shimmer(CircleShape))
        }
    }
}
