@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.techstack.ui.detail

import dev.techstack.ui.components.DockTabs
import dev.techstack.ui.components.DockTab
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.techstack.ui.components.Backdrop
import dev.techstack.ui.components.GlassButton
import dev.techstack.ui.components.GlassDock
import dev.techstack.ui.components.GroupRadius
import dev.techstack.ui.components.backdropSource
import dev.techstack.ui.components.dockClearance
import dev.techstack.ui.components.groupCell
import dev.techstack.ui.components.rememberBackdrop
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.techstack.core.Detection
import dev.techstack.core.FullResult
import dev.techstack.data.InstalledApp
import dev.techstack.ui.AppsViewModel
import dev.techstack.ui.components.AppIcon
import dev.techstack.ui.components.EmptyState
import dev.techstack.ui.components.Reveal
import dev.techstack.ui.components.SectionHeader
import dev.techstack.ui.components.Spinner
import dev.techstack.ui.components.VersionPill
import dev.techstack.ui.components.androidName
import dev.techstack.ui.components.card
import dev.techstack.ui.components.formatSize
import dev.techstack.ui.components.popInOnce
import dev.techstack.ui.components.sharedTitle
import dev.techstack.ui.components.shimmer
import dev.techstack.ui.home.FrameworkBadge
import dev.techstack.ui.theme.Motion
import dev.techstack.ui.theme.Type
import dev.techstack.ui.theme.frameworkColor
import dev.techstack.ui.theme.palette
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Lists build a screenful ahead in idle time, so scrolling never composes on a frame. */
internal val PageCacheWindow = LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 0.5f)

private val BarHeight = 56.dp
/** Grows with the system font, so the header's three lines of text always fit. */
private val heroHeight: Dp
    @Composable get() = 150.dp + with(LocalDensity.current) { (Type.hero.lineHeight.value + Type.mono.lineHeight.value + Type.version.lineHeight.value).sp.toDp() }

/**
 * An app's page: a header in the colour of its icon that collapses as you scroll, over a
 * swipeable pager (Overview plus one page per kind of package). The pages' tabs and their search
 * float in the same glass dock as the home screen. The collapse lives in one float that only
 * layout and drawing read, so scrolling never recomposes the screen.
 *
 * [origin] names the list the app was opened from, so its icon and name fly from the right row.
 */
@Composable
fun DetailScreen(vm: AppsViewModel, app: InstalledApp, origin: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val key = app.cacheKey
    val result by remember(key) { vm.fullFor(key) }.collectAsStateWithLifecycle(vm.fullNow(key))
    val failure by remember(key) { vm.failureFor(key) }.collectAsStateWithLifecycle(null)
    val tint by produceState(vm.cachedVisual(app.packageName)?.tint, app.packageName) {
        if (value == null) value = vm.loadVisual(app.packageName)?.tint
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val scope = rememberCoroutineScope()
    val backdrop = rememberBackdrop()

    val hero = heroHeight
    val range = with(density) { hero.toPx() }
    val collapse = remember { mutableFloatStateOf(0f) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val connection = remember(range) { CollapseConnection(collapse, range) { searching } }

    val r = result
    val kinds = remember(r) { r?.let { res -> PackageKind.entries.filter { res.count(it) > 0 } }.orEmpty() }
    val pager = rememberPagerState { 1 + kinds.size }
    val page by remember { derivedStateOf { pager.currentPage } }
    // The scrolls that move content under the glass.
    val scrolls = remember { mutableStateListOf<LazyListState>() }
    val observe: () -> Unit = remember(pager) {
        {
            scrolls.forEach {
                it.firstVisibleItemIndex
                it.firstVisibleItemScrollOffset
            }
            collapse.floatValue
            pager.currentPage
            pager.currentPageOffsetFraction
        }
    }

    fun copy(item: PackageItem) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(item.name, item.copyText))
    }

    // A jump within a list collapses the header too, so the target gets the whole screen.
    fun collapseHeader() {
        scope.launch {
            Animatable(collapse.floatValue).animateTo(range, Motion.smooth()) { collapse.floatValue = value }
        }
    }

    fun openPage(i: Int) {
        scope.launch { pager.animateScrollToPage(i, animationSpec = Motion.smooth()) }
    }

    // Back closes the search, then returns to the overview, then leaves.
    BackHandler(enabled = searching || page != 0) { if (searching) searching = false else openPage(0) }

    Box(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().backdropSource(backdrop).background(p.bg).nestedScroll(connection)) {
            Wash(tint ?: p.accent, collapse, range, top)

            HorizontalPager(
                state = pager,
                key = { if (it == 0) "overview" else kinds.getOrNull(it - 1)?.name ?: "page-$it" },
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(0, (range - collapse.floatValue).roundToInt()) }
                    .padding(top = top + BarHeight),
            ) { index ->
                val padding = PaddingValues(top = 8.dp, bottom = dockClearance())
                if (index == 0) {
                    Overview(app, r, failure, padding, scrolls, onOpen = { k -> openPage(kinds.indexOf(k) + 1) }, onCopy = ::copy)
                } else {
                    val kind = kinds.getOrNull(index - 1)
                    if (r != null && kind != null) {
                        val items = remember(r, kind) { r.items(kind) }
                        PackagePage(kind, items, r.note(kind), ::copy, padding, if (searching) query else "", searching, scrolls, onJump = ::collapseHeader)
                    }
                }
            }

            Hero(app, vm, r, origin, collapse, range, Modifier.padding(top = top + BarHeight))
            BarBackground(top, collapse, range)
        }

        TopBar(app, vm, collapse, range, backdrop, onBack)

        AnimatedVisibility(
            visible = kinds.isNotEmpty(),
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(Motion.smooth()) { it } + fadeIn(tween(200)),
        ) {
            GlassDock(
                backdrop = backdrop,
                searching = searching,
                query = query,
                onQuery = { query = it },
                onOpen = {
                    query = ""
                    searching = true
                    // The overview has nothing to filter; search starts in the first list.
                    if (pager.currentPage == 0) openPage(1)
                    collapseHeader()
                },
                onClose = { searching = false },
                placeholder = "Search ${kinds.getOrNull(page - 1)?.title?.lowercase() ?: "packages"}",
                observe = observe,
            ) { Tabs(kinds, r, pager, ::openPage) }
        }
    }
}

/**
 * Scrolling up first collapses the header, then scrolls the list; scrolling down scrolls the
 * list back to its top, then expands the header. Works the same for drags and flings.
 */
private class CollapseConnection(private val collapse: MutableFloatState, private val range: Float, private val locked: () -> Boolean) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y >= 0f) return Offset.Zero
        val old = collapse.floatValue
        val new = (old - available.y).coerceAtMost(range)
        collapse.floatValue = new
        return Offset(0f, old - new)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // While searching the header stays away, leaving the room to results.
        if (available.y <= 0f || locked()) return Offset.Zero
        val old = collapse.floatValue
        val new = (old - available.y).coerceAtLeast(0f)
        collapse.floatValue = new
        return Offset(0f, old - new)
    }
}

// ---- header --------------------------------------------------------------------------------

/** A wash in the icon's colour that blooms in, then rides up and fades as the header collapses. */
@Composable
private fun Wash(tint: Color, collapse: MutableFloatState, range: Float, top: Dp) {
    val p = palette
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(800, delayMillis = 80, easing = FastOutSlowInEasing)) }
    val color = animateColorAsState(tint, tween(500), label = "tint")
    val strength = if (p.dark) 0.42f else 0.30f
    Box(
        Modifier
            .fillMaxWidth()
            .height(top + BarHeight + heroHeight + 170.dp)
            .graphicsLayer {
                val c = (collapse.floatValue / range).coerceIn(0f, 1f)
                translationY = -collapse.floatValue * 0.6f
                alpha = appear.value * (1f - 0.75f * c)
            }
            .drawBehind {
                val w = size.width
                val h = size.height
                drawCircle(
                    Brush.radialGradient(listOf(color.value.copy(alpha = strength), Color.Transparent), center = Offset(w * 0.5f, h * 0.30f), radius = w * 0.9f),
                    radius = w * 0.9f, center = Offset(w * 0.5f, h * 0.30f),
                )
                drawCircle(
                    Brush.radialGradient(listOf(p.accent2.copy(alpha = strength * 0.35f), Color.Transparent), center = Offset(w, 0f), radius = w * 0.6f),
                    radius = w * 0.6f, center = Offset(w, 0f),
                )
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, p.bg), startY = h * 0.5f, endY = h))
            },
    )
}

/** Icon, name and quick facts. Scales down and fades as it slides under the top bar. */
@Composable
private fun Hero(app: InstalledApp, vm: AppsViewModel, r: FullResult?, origin: String, collapse: MutableFloatState, range: Float, modifier: Modifier = Modifier) {
    val p = palette
    Column(
        modifier
            .fillMaxWidth()
            .height(heroHeight)
            .graphicsLayer {
                val c = (collapse.floatValue / range).coerceIn(0f, 1f)
                translationY = -collapse.floatValue * 0.75f
                alpha = (1f - c * 1.6f).coerceIn(0f, 1f)
                val s = 1f - 0.12f * c
                scaleX = s
                scaleY = s
            }
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(app.packageName, vm, 88.dp, sharedKey = "icon-$origin-${app.packageName}", glow = true)
        Spacer(Modifier.height(16.dp))
        Text(
            app.label, style = Type.hero.copy(textAlign = TextAlign.Center), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.sharedTitle("title-$origin-${app.packageName}"),
        )
        Spacer(Modifier.height(4.dp))
        Text(app.packageName, style = Type.mono, color = p.textFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            app.versionName?.let { VersionPill("v$it") }
            val main = r?.frameworks?.firstOrNull()
            AnimatedVisibility(
                visible = main != null,
                enter = fadeIn(tween(200)) + scaleIn(Motion.bouncy(), initialScale = 0.6f),
            ) {
                if (main != null) FrameworkBadge(main.id, main.shortName)
            }
        }
    }
}

/** Fades in behind the top bar as the header collapses, and lets rows dissolve just below it. */
@Composable
private fun BarBackground(top: Dp, collapse: MutableFloatState, range: Float) {
    val p = palette
    Box(
        Modifier
            .fillMaxWidth()
            .height(top + BarHeight + 14.dp)
            .graphicsLayer { alpha = ((collapse.floatValue / range - 0.5f) * 2f).coerceIn(0f, 1f) }
            .drawBehind {
                val solid = 1f - 14.dp.toPx() / size.height
                drawRect(Brush.verticalGradient(0f to p.bg, solid to p.bg, 1f to p.bg.copy(alpha = 0f)))
            },
    )
}

@Composable
private fun TopBar(app: InstalledApp, vm: AppsViewModel, collapse: MutableFloatState, range: Float, backdrop: Backdrop, onBack: () -> Unit) {
    val p = palette
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
            .height(BarHeight)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", backdrop, onBack)
        // The small title rises into place as the hero slides away.
        Row(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
                .graphicsLayer {
                    val c = ((collapse.floatValue / range - 0.55f) / 0.45f).coerceIn(0f, 1f)
                    alpha = c
                    translationY = (1f - c) * 12.dp.toPx()
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            AppIcon(app.packageName, vm, 26.dp)
            Spacer(Modifier.width(10.dp))
            Text(app.label, style = Type.titleSm.copy(fontSize = 16.sp), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Balances the back button so the title stays centred.
        Spacer(Modifier.width(44.dp))
    }
}

/** Overview plus one tab per kind; the pill follows the pager, finger and all. */
@Composable
private fun Tabs(kinds: List<PackageKind>, result: FullResult?, pager: PagerState, onSelect: (Int) -> Unit) {
    val current by remember { derivedStateOf { pager.targetPage } }
    val tabs = remember(kinds, result) {
        listOf(DockTab("Overview", Icons.Rounded.AutoAwesomeMosaic)) + kinds.map { DockTab(it.short, it.icon(), result?.count(it)?.toString()) }
    }
    DockTabs(tabs, current, { pager.currentPage + pager.currentPageOffsetFraction }, onSelect)
}

private val PackageKind.short: String
    get() = when (this) {
        PackageKind.LIBRARIES -> "Libraries"
        PackageKind.DART -> "Dart"
        PackageKind.VERSIONS -> "Versions"
        PackageKind.NATIVE -> "Native"
    }

// ---- overview page -------------------------------------------------------------------------

private const val LIBS_PREVIEW = 5

@Composable
private fun Overview(
    app: InstalledApp,
    r: FullResult?,
    failure: String?,
    padding: PaddingValues,
    scrolls: MutableList<LazyListState>,
    onOpen: (PackageKind) -> Unit,
    onCopy: (PackageItem) -> Unit,
) {
    val seen = remember { Reveal() }
    val list = rememberLazyListState(cacheWindow = PageCacheWindow)
    ReportScroll(list, scrolls)
    val libraries = remember(r) { r?.items(PackageKind.LIBRARIES).orEmpty() }
    val shown = remember(libraries) { libraries.take(LIBS_PREVIEW) }
    val hues = remember(libraries) { sectionsOf(PackageKind.LIBRARIES, libraries).associate { it.name to it.hue } }
    val others = remember(r) {
        if (r == null) emptyList() else PackageKind.entries.filter { it != PackageKind.LIBRARIES && r.count(it) > 0 }.map { it to previewOf(r.items(it)) }
    }
    LazyColumn(state = list, contentPadding = padding, modifier = Modifier.fillMaxSize()) {
        when {
            r == null && failure != null -> item(key = "failure") {
                EmptyState("Couldn't read this app", failure, Icons.Rounded.ErrorOutline, Modifier.animateItem())
            }
            r == null -> item(key = "loading") { Loading(app.label, Modifier.animateItem()) }
            else -> {
                item(key = "built") { BuiltWith(r.frameworks, Modifier.animateItem().popInOnce("built", seen, 0)) }
                item(key = "facts") { Facts(app, Modifier.animateItem().popInOnce("facts", seen, 1)) }

                if (shown.isNotEmpty()) {
                    val more = libraries.size > shown.size
                    item(key = "libs-h") { Header("Top libraries", Modifier.popInOnce("libs-h", seen, 2)) }
                    itemsIndexed(shown, key = { _, it -> "lib-" + it.key }) { i, item ->
                        PackageRow(
                            item, hues[item.group] ?: palette.accent, onCopy,
                            Modifier
                                .animateItem()
                                .popInOnce("lib-" + item.key, seen, 3 + i)
                                .groupCell(palette, first = i == 0, last = i == shown.lastIndex && !more),
                        )
                    }
                    if (more) item(key = "libs-all") {
                        SeeAllRow(
                            libraries.size, { onOpen(PackageKind.LIBRARIES) },
                            Modifier.animateItem().popInOnce("libs-all", seen, 3 + LIBS_PREVIEW).groupCell(palette, first = false, last = true),
                        )
                    }
                }

                if (others.isNotEmpty()) {
                    item(key = "inside-h") { Header("Also inside", Modifier.popInOnce("inside-h", seen, 9)) }
                    itemsIndexed(others, key = { _, k -> "kind-" + k.first.name }) { i, (k, preview) ->
                        KindRow(
                            k, r.count(k), preview, { onOpen(k) },
                            Modifier
                                .animateItem()
                                .popInOnce("kind-" + k.name, seen, 10 + i)
                                .groupCell(palette, first = i == 0, last = i == others.lastIndex, dividerInset = 70.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Lists [list] among the [scrolls] the glass watches, for as long as its page exists. */
@Composable
internal fun ReportScroll(list: LazyListState, scrolls: MutableList<LazyListState>) {
    DisposableEffect(list, scrolls) {
        scrolls.add(list)
        onDispose { scrolls.remove(list) }
    }
}

@Composable
private fun Header(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    SectionHeader(title, modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 10.dp), trailing)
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
        Box(Modifier.fillMaxWidth().height(130.dp).shimmer(RoundedCornerShape(GroupRadius)))
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(150.dp).shimmer(RoundedCornerShape(GroupRadius)))
    }
}

/** The framework, large, beside a glowing orb in its colour. */
@Composable
private fun BuiltWith(frameworks: List<Detection>, modifier: Modifier = Modifier) {
    val p = palette
    val main = frameworks.firstOrNull() ?: return
    val color = frameworkColor(main.id)
    Column(
        modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .card(RoundedCornerShape(GroupRadius), p)
            .drawBehind {
                val r = size.height * 1.1f
                val c = Offset(size.width - 36.dp.toPx(), size.height / 2)
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = if (p.dark) 0.30f else 0.20f), Color.Transparent), center = c, radius = r), radius = r, center = c)
                drawCircle(color, radius = 9.dp.toPx(), center = c)
                drawCircle(color.copy(alpha = 0.25f), radius = 18.dp.toPx(), center = c)
            }
            .padding(22.dp),
    ) {
        Text("Built with", style = Type.label, color = p.textDim)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(main.name, style = Type.hero, color = p.text, modifier = Modifier.weight(1f, fill = false))
            main.version?.let {
                Spacer(Modifier.width(10.dp))
                VersionPill(it, tint = color)
            }
        }
        main.details?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = Type.bodySm, color = p.textDim, modifier = Modifier.padding(end = 64.dp))
        }
        val others = frameworks.drop(1)
        if (others.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Also " + others.joinToString(", ") { listOfNotNull(it.name, it.version).joinToString(" ") },
                style = Type.bodySm, color = p.textFaint, modifier = Modifier.padding(end = 64.dp),
            )
        }
    }
}

/** Size and Android versions as plain label and value rows, attached below [BuiltWith]. */
@Composable
private fun Facts(app: InstalledApp, modifier: Modifier = Modifier) {
    val p = palette
    Column(modifier.padding(top = 10.dp)) {
        Fact("Size", formatSize(app.sizeBytes), Modifier.groupCell(p, first = true, last = false, dividerInset = 20.dp))
        Fact("Made for", androidName(app.targetSdk), Modifier.groupCell(p, first = false, last = false, dividerInset = 20.dp))
        Fact("Runs on", "${androidName(app.minSdk)} and later", Modifier.groupCell(p, first = false, last = true, dividerInset = 20.dp))
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier = Modifier) {
    val p = palette
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Type.body, color = p.textDim)
        Spacer(Modifier.width(16.dp))
        Text(value, style = Type.titleSm.copy(textAlign = TextAlign.End), color = p.text, modifier = Modifier.weight(1f))
    }
}
