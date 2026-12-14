@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.techstack.ui.detail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.techstack.ui.components.bouncyClickable
import dev.techstack.ui.theme.Motion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalFocusManager
import dev.techstack.ui.components.EmptyState
import dev.techstack.ui.components.GroupRadius
import dev.techstack.ui.components.groupCell
import kotlinx.coroutines.flow.filter
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.techstack.core.FullResult
import dev.techstack.ui.components.AnimatedCount
import dev.techstack.ui.components.Reveal
import dev.techstack.ui.components.popInOnce
import dev.techstack.ui.theme.Palette
import dev.techstack.ui.theme.Type
import dev.techstack.ui.theme.frameworkColor
import dev.techstack.ui.theme.palette
import kotlinx.coroutines.delay

/** One kind of thing found inside an app. Every kind is shown the same way. */
enum class PackageKind(val title: String, val note: String) {
    LIBRARIES("Libraries", "Detected in the app's code"),
    DART("Dart packages", "Read from the compiled Dart code"),
    VERSIONS("Exact versions", "Artifact versions the build recorded"),
    NATIVE("Native libraries", "Compiled .so libraries shipped with the app"),
}

/** A row in any package list. [group] is the section it sits in when the full list is shown. */
@Immutable
data class PackageItem(
    val key: String,
    val name: String,
    val detail: String?,
    val version: String?,
    val copyText: String,
    val group: String,
    val mono: String,
) {
    val preRelease: String? get() = version?.let(::preReleaseTag)
}

fun FullResult.count(kind: PackageKind): Int = when (kind) {
    PackageKind.LIBRARIES -> libraries.size
    PackageKind.DART -> flutterPackages.size
    PackageKind.VERSIONS -> artifacts.size
    PackageKind.NATIVE -> nativeLibs.size
}

/** Where this result's list of [kind] came from. */
fun FullResult.note(kind: PackageKind): String =
    if (kind == PackageKind.DART && flutterPackagesFromNotices) {
        "From the license notices: the compiled code was stripped, so no versions, and some may be dev-only"
    } else {
        kind.note
    }

fun FullResult.items(kind: PackageKind): List<PackageItem> = when (kind) {
    PackageKind.LIBRARIES -> libraries
        .sortedWith(compareBy({ it.version == null }, { it.name.lowercase() }))
        .map { PackageItem(it.id, it.name, it.category, it.version, listOfNotNull(it.name, it.version).joinToString(" "), it.category, monogram(it.name)) }
    PackageKind.DART -> flutterPackages
        .map { pkg ->
            val name = pkg.substringBefore(' ')
            val letter = name.firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() }?.toString() ?: "#"
            PackageItem(pkg, name, null, pkg.substringAfter(' ', "").ifEmpty { null }, pkg, letter, monogram(name))
        }
        .sortedBy { it.name.lowercase() }
    PackageKind.VERSIONS -> artifacts
        .map { a ->
            val group = a.coordinate.substringBefore(':', "")
            val name = a.coordinate.substringAfter(':')
            PackageItem(a.coordinate, name, group.ifEmpty { a.source }, a.version, "${a.coordinate}:${a.version}", familyOf(group), monogram(name))
        }
        .sortedBy { it.name.lowercase() }
    PackageKind.NATIVE -> nativeLibs.sorted().map {
        val bare = it.removePrefix("lib").removeSuffix(".so")
        PackageItem(it, it, null, null, it, nativeAbi ?: "Native", monogram(bare))
    }
}

/** Items split into named sections, biggest first; Dart packages run A to Z instead. */
@Immutable
data class Section(val name: String, val items: List<PackageItem>, val hue: Color)

fun sectionsOf(kind: PackageKind, items: List<PackageItem>): List<Section> {
    val grouped = items.groupBy { it.group }.toList()
    // Letters are not categories, so Dart's sections share one colour.
    if (kind == PackageKind.DART) return grouped.sortedBy { it.first }.map { (g, list) -> Section(g, list, frameworkColor("flutter")) }
    // Colours go out in order of size, so the biggest groups never share one.
    return grouped
        .sortedWith(compareBy<Pair<String, List<PackageItem>>> { it.first == OTHER }.thenByDescending { it.second.size }.thenBy { it.first })
        .mapIndexed { i, (g, list) -> Section(g, list, Hues[i % Hues.size]) }
}

fun PackageKind.icon(): ImageVector = when (this) {
    PackageKind.LIBRARIES -> Icons.Rounded.Inventory2
    PackageKind.DART -> Icons.Rounded.Extension
    PackageKind.VERSIONS -> Icons.Rounded.Sell
    PackageKind.NATIVE -> Icons.Rounded.Memory
}

fun PackageKind.tint(p: Palette): Color = when (this) {
    PackageKind.LIBRARIES -> p.accent
    PackageKind.DART -> frameworkColor("flutter")
    PackageKind.VERSIONS -> Color(0xFFE88FBA)
    PackageKind.NATIVE -> Color(0xFFF2A766)
}

private const val OTHER = "Other"

/** Readable family names for common Maven groups. */
private fun familyOf(group: String): String = when {
    group.isEmpty() -> OTHER
    group.startsWith("androidx.compose") -> "Jetpack Compose"
    group.startsWith("androidx.") -> "AndroidX"
    group.startsWith("com.google.firebase") -> "Firebase"
    group.startsWith("com.google.android.gms") || group.startsWith("com.google.android.play") -> "Google Play"
    group.startsWith("com.google.android.material") -> "Material Components"
    group.startsWith("org.jetbrains.kotlin") -> "Kotlin"
    group.startsWith("com.squareup") -> "Square"
    group.startsWith("io.ktor") -> "Ktor"
    group.startsWith("io.reactivex") -> "RxJava"
    group.startsWith("com.facebook") -> "Meta"
    else -> group.split('.').take(2).joinToString(".")
}

/** Two letters for a tile: "activity-compose" → AC, "AppCompat" → AC, "intl" → In. */
private fun monogram(name: String): String {
    val words = name.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }
    if (words.size >= 2) return "${words[0][0]}${words[1][0]}".uppercase()
    val w = words.firstOrNull() ?: return "?"
    val caps = w.filterIndexed { i, c -> i == 0 || c.isUpperCase() }
    return if (caps.length >= 2) caps.take(2).uppercase() else w.take(2).replaceFirstChar { it.uppercase() }
}

private val PreRelease = Regex("(?i)(?<![a-z])(alpha|beta|rc|dev|snapshot|eap|preview)")

/** "beta" for "1.1.0-beta11", null for a stable version. */
fun preReleaseTag(version: String): String? = PreRelease.find(version)?.value?.lowercase()

/** Ordered so that neighbours in the bar are far apart in hue. */
private val Hues = listOf(
    Color(0xFF5B9DF5), Color(0xFFF2A35E), Color(0xFF5FC48A), Color(0xFFB08BF8),
    Color(0xFFE9C04B), Color(0xFFEC7F9E), Color(0xFF45C5CF), Color(0xFFE8836B),
    Color(0xFF9DBB5C), Color(0xFF8E9BB5),
)

private val PreReleaseTint = Color(0xFFF0B04A)
private val CopiedTint = Color(0xFF6CCF86)

// ---- rows ----------------------------------------------------------------------------------

/**
 * A package: a tinted monogram, its name and detail, and its version. Tapping copies it, and
 * the version briefly turns into a green "Copied" tick.
 */
@Composable
fun PackageRow(item: PackageItem, hue: Color, onCopy: (PackageItem) -> Unit, modifier: Modifier = Modifier, showDetail: Boolean = true) {
    val p = palette
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1400)
            copied = false
        }
    }
    val t by animateFloatAsState(if (copied) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "copied")
    Row(
        modifier
            .fillMaxWidth()
            .clickable { onCopy(item); copied = true }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Monogram(item.mono, hue)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = Type.titleSm, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showDetail) item.detail?.let {
                Spacer(Modifier.height(2.dp))
                Text(it, style = Type.bodySm.copy(fontSize = 12.sp), color = p.textFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.graphicsLayer { alpha = 1f - t; val s = 1f - 0.15f * t; scaleX = s; scaleY = s }) {
                item.version?.let { VersionBadge(it, item.preRelease) }
            }
            if (t > 0.01f) {
                Row(
                    Modifier
                        .graphicsLayer { alpha = t; val s = 0.7f + 0.3f * t; scaleX = s; scaleY = s }
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = CopiedTint, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copied", style = Type.label.copy(fontSize = 12.sp), color = CopiedTint)
                }
            }
        }
    }
}

@Composable
private fun Monogram(text: String, hue: Color) {
    val p = palette
    Box(
        Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .drawBehind {
                // A soft diagonal wash in the group's colour, brighter at the top-left.
                drawRect(hue.copy(alpha = if (p.dark) 0.16f else 0.13f))
                drawCircle(hue.copy(alpha = if (p.dark) 0.14f else 0.09f), radius = size.width * 0.7f, center = Offset.Zero)
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.label.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp), color = hue)
    }
}

/** The version as a pill: the major number stands out; pre-releases get an amber tag. */
@Composable
private fun VersionBadge(version: String, preRelease: String?) {
    val p = palette
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (preRelease != null) {
            Text(
                preRelease.uppercase(),
                style = Type.overline.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
                color = PreReleaseTint,
                modifier = Modifier.border(1.dp, PreReleaseTint.copy(alpha = 0.45f), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        val major = version.takeWhile { it.isDigit() }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = p.text, fontWeight = FontWeight.SemiBold)) { append(major) }
                withStyle(SpanStyle(color = p.textFaint)) { append(version.removePrefix(major)) }
            },
            style = Type.version,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp),
        )
    }
}

/** The last cell of a preview card: "See all 50". */
@Composable
fun SeeAllRow(total: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("See all $total", style = Type.label.copy(fontSize = 14.sp), color = p.accent, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = p.accent, modifier = Modifier.size(20.dp))
    }
}

/** A summary of one kind: icon, title, a few names, count, chevron. Opens the full list. */
@Composable
fun KindRow(kind: PackageKind, count: Int, preview: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val tint = kind.tint(p)
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = if (p.dark) 0.16f else 0.13f)),
            contentAlignment = Alignment.Center,
        ) { Icon(kind.icon(), contentDescription = null, tint = tint, modifier = Modifier.size(19.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(kind.title, style = Type.titleSm, color = p.text, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(preview, style = Type.bodySm.copy(fontSize = 12.sp), color = p.textFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Text("$count", style = Type.label.copy(fontSize = 15.sp), color = p.textDim)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = p.textFaint, modifier = Modifier.size(20.dp))
    }
}

/** "go_router, http, intl" */
fun previewOf(items: List<PackageItem>): String = items.take(4).joinToString(", ") { it.name }

// ---- full list page -----------------------------------------------------------------------

/**
 * Everything of one [kind], as a page of the detail pager: a summary card, then the items in
 * sections with pinned headers. While [searching], only items matching [query] show.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PackagePage(
    kind: PackageKind,
    items: List<PackageItem>,
    note: String,
    onCopy: (PackageItem) -> Unit,
    contentPadding: PaddingValues,
    query: String,
    searching: Boolean,
    scrolls: MutableList<LazyListState>,
    onJump: () -> Unit,
) {
    val p = palette
    val q = query.trim()
    val allSections = remember(items) { sectionsOf(kind, items) }
    val sections = remember(allSections, q) {
        if (q.isEmpty()) allSections else allSections.mapNotNull { s ->
            val hits = s.items.filter { it.name.contains(q, true) || it.detail?.contains(q, true) == true || it.version?.contains(q, true) == true }
            if (hits.isEmpty()) null else s.copy(items = hits)
        }
    }
    val reveal = remember { Reveal() }
    val listState = rememberLazyListState(cacheWindow = PageCacheWindow)
    ReportScroll(listState, scrolls)
    val focusManager = LocalFocusManager.current
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.filter { it }.collect { focusManager.clearFocus() }
    }
    LaunchedEffect(searching, q) { if (searching) listState.requestScrollToItem(0) }
    val showHeaders = sections.size > 1 || kind != PackageKind.LIBRARIES
    // The group picked from the bar or legend: highlighted there, and the list scrolls to it.
    var focus by rememberSaveable { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<String?>(null) }

    fun pick(name: String) {
        if (focus == name) {
            focus = null
            return
        }
        focus = name
        pending = name
    }

    LaunchedEffect(pending, sections) {
        val target = pending ?: return@LaunchedEffect
        var index = 1 // after the summary
        for (sec in sections) {
            if (sec.name == target) {
                onJump()
                listState.animateScrollToItem(index)
                break
            }
            index += (if (showHeaders) 1 else 0) + sec.items.size
        }
        pending = null
    }

    LazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        if (!searching) item(key = "summary", contentType = "summary") {
            PageSummary(kind, items, allSections, note, focus, ::pick, Modifier.animateItem().popInOnce("summary", reveal, 0))
        }
        if (sections.isEmpty()) {
            item(key = "none") { EmptyState("No results", "Nothing here matches “$q”.", Icons.Rounded.SearchOff, Modifier.animateItem()) }
        }
        var index = 2
        sections.forEach { s ->
            if (showHeaders) stickyHeader(key = "h-" + s.name, contentType = "header") {
                GroupHeader(s, focus == s.name, Modifier.animateItem())
            }
            val start = index
            itemsIndexed(s.items, key = { _, it -> it.key }, contentType = { _, _ -> "row" }) { i, item ->
                PackageRow(
                    item, s.hue, onCopy,
                    Modifier
                        .animateItem()
                        .popInOnce(item.key, reveal, start + i)
                        .groupCell(p, first = i == 0, last = i == s.items.lastIndex),
                    // A library's detail is its category, which the heading above already says.
                    showDetail = kind != PackageKind.LIBRARIES || !showHeaders,
                )
            }
            index += s.items.size
        }
    }
}

/** The page's bento summary: a big count, where the list came from, and how it splits. */
@Composable
private fun PageSummary(
    kind: PackageKind,
    items: List<PackageItem>,
    sections: List<Section>,
    note: String,
    focus: String?,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = palette
    val tint = kind.tint(p)
    Column(
        modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(GroupRadius))
            .background(p.surface)
            .border(1.dp, p.stroke, RoundedCornerShape(GroupRadius))
            .drawBehind {
                val r = size.width * 0.7f
                drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(tint.copy(alpha = if (p.dark) 0.16f else 0.10f), Color.Transparent), center = Offset(size.width, 0f), radius = r), radius = r, center = Offset(size.width, 0f))
            }
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) { Icon(kind.icon(), contentDescription = null, tint = tint, modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(12.dp))
            Text(kind.title, style = Type.titleSm, color = p.text, modifier = Modifier.weight(1f))
            AnimatedCount(items.size, Type.display.copy(fontSize = 30.sp, lineHeight = 32.sp), color = p.text)
        }
        Spacer(Modifier.height(10.dp))
        val pre = items.count { it.preRelease != null }
        val versioned = items.count { it.version != null }
        Text(
            buildList {
                add(note)
                if (kind == PackageKind.DART && versioned > 0) add("$versioned with versions")
                if (pre > 0) add("$pre pre-release")
            }.joinToString("  ·  "),
            style = Type.bodySm, color = p.textDim,
        )
        // How the list splits across its groups; Dart's A–Z sections say nothing, so it has none.
        if (kind != PackageKind.DART && sections.size > 1) {
            val groups = remember(sections) { barGroups(sections) }
            Spacer(Modifier.height(10.dp))
            GroupBar(groups, focus, onPick)
            Spacer(Modifier.height(8.dp))
            Legend(groups, focus, onPick)
        }
    }
}

/** One slice of the bar: a group, or the groups past the eighth lumped together. */
@Immutable
private data class BarGroup(val key: String, val label: String, val count: Int, val color: Color?, val target: String)

private const val BAR_GROUPS = 8

private fun barGroups(sections: List<Section>): List<BarGroup> {
    val shown = sections.take(BAR_GROUPS).map { BarGroup(it.name, it.name, it.items.size, it.hue, it.name) }
    val hidden = sections.drop(BAR_GROUPS)
    if (hidden.isEmpty()) return shown
    return shown + BarGroup("rest", "+${hidden.size} more", hidden.sumOf { it.items.size }, null, hidden.first().name)
}

/** A group's bar and legend colour; the lumped remainder is neutral. */
@Composable
@ReadOnlyComposable
private fun BarGroup.tone(): Color = color ?: palette.textFaint

/**
 * The split as one segmented bar. Segments grow into place, and a picked group stands out
 * while the rest fade back. It is a single drawing: widths and emphasis are read only while
 * drawing, so its animations never recompose anything. Tapping a segment picks its group;
 * the touch area is taller than the bar so it is easy to hit.
 */
@Composable
private fun GroupBar(groups: List<BarGroup>, focus: String?, onPick: (String) -> Unit) {
    val p = palette
    val haptics = LocalHapticFeedback.current
    val widths = remember { HashMap<String, Animatable<Float, AnimationVector1D>>() }
    val emphasis = remember { HashMap<String, Animatable<Float, AnimationVector1D>>() }
    groups.forEachIndexed { i, g ->
        key(g.key) {
            val w = remember { Animatable(0f) }
            val e = remember { Animatable(1f) }
            widths[g.key] = w
            emphasis[g.key] = e
            LaunchedEffect(g.count) {
                delay(120L + i * 50L)
                w.animateTo(g.count.toFloat(), spring(dampingRatio = 0.85f, stiffness = 90f))
            }
            LaunchedEffect(focus) {
                e.animateTo(if (focus == null || focus == g.target) 1f else 0f, Motion.smooth())
            }
        }
    }
    val colors = groups.map { it.tone() }
    val faint = p.surfaceHigh
    Box(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(groups) {
                detectTapGestures { pos ->
                    val gap = 2.dp.toPx()
                    val total = groups.sumOf { (widths[it.key]?.value ?: 0f).toDouble() }.toFloat()
                    if (total <= 0f) return@detectTapGestures
                    val usable = size.width - gap * (groups.size - 1)
                    var x = 0f
                    for (g in groups) {
                        val w = (widths[g.key]?.value ?: 0f) / total * usable
                        if (pos.x <= x + w + gap / 2) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPick(g.target)
                            return@detectTapGestures
                        }
                        x += w + gap
                    }
                }
            }
            .drawBehind {
                val gap = 2.dp.toPx()
                val total = groups.sumOf { (widths[it.key]?.value ?: 0f).toDouble() }.toFloat()
                val base = 4.dp.toPx()
                drawRoundRect(faint, Offset(0f, (size.height - base) / 2), Size(size.width, base), CornerRadius(base / 2))
                if (total <= 0f) return@drawBehind
                val usable = size.width - gap * (groups.size - 1)
                var x = 0f
                groups.forEachIndexed { i, g ->
                    val w = (widths[g.key]?.value ?: 0f) / total * usable
                    val e = emphasis[g.key]?.value ?: 1f
                    val picked = if (focus == g.target) 1f else 0f
                    val h = base + 4.dp.toPx() * picked * e
                    if (w > 0.5f) {
                        drawRoundRect(colors[i].copy(alpha = 0.25f + 0.75f * e), Offset(x, (size.height - h) / 2), Size(w, h), CornerRadius(h / 2))
                    }
                    x += w + gap
                }
            },
    )
}

/** Every group in the bar, as chips that wrap onto more lines. Tapping one picks its group. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(groups: List<BarGroup>, focus: String?, onPick: (String) -> Unit) {
    val p = palette
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxWidth().offset(x = (-8).dp),
    ) {
        groups.forEach { g ->
            key(g.key) {
                val color = g.tone()
                val on = focus == g.target
                val dim = animateFloatAsState(if (focus == null || on) 1f else 0.4f, tween(220), label = "dim")
                val bg by animateColorAsState(if (on) color.copy(alpha = if (p.dark) 0.18f else 0.14f) else color.copy(alpha = 0f), tween(220), label = "bg")
                Row(
                    Modifier
                        .graphicsLayer { alpha = dim.value }
                        .clip(CircleShape)
                        .background(bg)
                        .bouncyClickable(scaleDown = 0.94f, haptic = true) { onPick(g.target) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(color))
                    Spacer(Modifier.width(6.dp))
                    Text(g.label, style = Type.bodySm.copy(fontSize = 12.sp), color = if (on) p.text else p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 170.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("${g.count}", style = Type.label.copy(fontSize = 12.sp), color = p.textFaint)
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(s: Section, focused: Boolean, modifier: Modifier = Modifier) {
    val p = palette
    // A picked group's heading lights up in its colour, so a jump from the bar lands somewhere visible.
    val glow = animateFloatAsState(if (focused) 1f else 0f, tween(260), label = "glow")
    val fg by animateColorAsState(if (focused) p.text else p.textDim, tween(260), label = "fg")
    // A capsule rather than a full-width bar: rows slide past on either side of it. It is a plain
    // fill, not glass, because it sits inside the list the glass looks at.
    Box(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(p.raised)
                .drawBehind {
                    val a = glow.value
                    if (a > 0f) drawRect(s.hue.copy(alpha = (if (p.dark) 0.28f else 0.20f) * a))
                }
                .border(1.dp, p.stroke, CircleShape)
                .padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(s.hue))
            Spacer(Modifier.width(8.dp))
            Text(s.name, style = Type.label, color = fg, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(8.dp))
            Text("${s.items.size}", style = Type.label, color = p.textFaint)
        }
    }
}
