package dev.techstack.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Javascript
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import dev.techstack.ui.FrameworkStat
import dev.techstack.ui.LibraryStat
import kotlin.math.roundToInt
import dev.techstack.ui.HomeState
import dev.techstack.ui.components.AnimatedCount
import dev.techstack.ui.components.GroupRadius
import dev.techstack.ui.components.dockClearance
import dev.techstack.ui.components.groupCell
import dev.techstack.ui.components.searchClearance
import dev.techstack.ui.components.sheet
import dev.techstack.ui.theme.Motion
import dev.techstack.ui.theme.Type
import dev.techstack.ui.theme.frameworkColor
import dev.techstack.ui.theme.palette
import kotlinx.coroutines.delay

/**
 * The whole phone at a glance: the totals, how the apps split by framework, and the libraries
 * they share, ranked. One face and one weight for every figure, so the page reads calmly.
 */
@Composable
internal fun InsightsPage(home: HomeState, list: LazyListState, onFramework: (String) -> Unit, onLibrary: (String) -> Unit) {
    val p = palette
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(top = searchClearance(), bottom = dockClearance()),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "title") {
            LargeTitle(
                "Insights", summaryOf(home),
                { headerScroll(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) },
                Modifier.padding(horizontal = 10.dp),
            )
        }
        if (home.frameworkStats.isNotEmpty()) {
            item(key = "split-h") { Overline("Frameworks") }
            item(key = "split") { Split(home.frameworkStats, onFramework) }
        }
        if (home.topLibraries.isNotEmpty()) item(key = "lib-h") { Overline("Most used libraries") }
        val top = home.topLibraries.take(3)
        val rest = home.topLibraries.drop(3)
        if (top.isNotEmpty()) item(key = "lib-top") { TopThree(top, onLibrary) }
        itemsIndexed(rest, key = { _, l -> "lib-" + l.id }, contentType = { _, _ -> "rank" }) { i, l ->
            RankRow(
                i + 4, l, { onLibrary(l.name) },
                Modifier
                    .animateItem()
                    .padding(top = if (i == 0) 10.dp else 0.dp)
                    .groupCell(p, first = i == 0, last = i == rest.lastIndex, dividerInset = 98.dp),
            )
        }
    }
}

/** A small capitalised label over a card, the same as over the list of apps. */
@Composable
private fun Overline(text: String) {
    Text(
        text.uppercase(), style = Type.overline, color = palette.textDim,
        modifier = Modifier.padding(start = 26.dp, end = 26.dp, top = 28.dp, bottom = 10.dp),
    )
}

/** "110 apps · 4 frameworks · 111 libraries", the figures bright and the words dim. */
@Composable
private fun summaryOf(home: HomeState): AnnotatedString {
    val p = palette
    val figure = SpanStyle(color = p.text, fontWeight = FontWeight.SemiBold)
    return remember(home.poolSize, home.frameworkStats.size, home.libraryTotal, p) {
        buildAnnotatedString {
            fun part(n: Int, one: String, many: String) {
                withStyle(figure) { append("%,d".format(n)) }
                append(if (n == 1) " $one" else " $many")
            }
            part(home.poolSize, "app", "apps")
            append("  ·  ")
            part(home.frameworkStats.size, "framework", "frameworks")
            append("  ·  ")
            part(home.libraryTotal, "library", "libraries")
        }
    }
}

/**
 * How the apps split by framework: one bar cut into a piece per framework, each growing into
 * place, over a row per framework that opens its card on the Apps page. The pieces are read only
 * while drawing.
 */
@Composable
private fun Split(stats: List<FrameworkStat>, onFramework: (String) -> Unit) {
    val p = palette
    val total = stats.sumOf { it.count }.coerceAtLeast(1)
    val widths = remember { HashMap<String, Animatable<Float, AnimationVector1D>>() }
    stats.forEachIndexed { i, s ->
        key(s.id) {
            val w = remember { Animatable(0f) }
            widths[s.id] = w
            LaunchedEffect(s.count) {
                delay(80L + i * 60L)
                w.animateTo(s.count.toFloat(), spring(dampingRatio = 0.85f, stiffness = 110f))
            }
        }
    }
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().sheet(RoundedCornerShape(GroupRadius), p)) {
        Box(
            Modifier.padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 12.dp).fillMaxWidth().height(10.dp).drawBehind {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(p.text.copy(alpha = 0.06f), cornerRadius = r)
                val sum = stats.sumOf { (widths[it.id]?.value ?: 0f).toDouble() }.toFloat()
                if (sum <= 0f) return@drawBehind
                val gap = 3.dp.toPx()
                val usable = size.width - gap * (stats.size - 1)
                val grown = (sum / total).coerceAtMost(1f)
                var x = 0f
                stats.forEach { s ->
                    val w = (widths[s.id]?.value ?: 0f) / sum * usable * grown
                    if (w > 0.5f) drawRoundRect(frameworkColor(s.id), Offset(x, 0f), Size(w.coerceAtLeast(size.height), size.height), r)
                    x += w + gap
                }
            },
        )
        stats.forEachIndexed { i, s ->
            key(s.id) {
                FrameworkRow(s, s.count * 100f / total, i == stats.lastIndex) { onFramework(s.id) }
            }
        }
    }
}

@Composable
private fun FrameworkRow(s: FrameworkStat, percent: Float, last: Boolean, onClick: () -> Unit) {
    val p = palette
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 13.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(frameworkColor(s.id)))
            Spacer(Modifier.width(14.dp))
            Text(s.name, style = Type.titleSm, color = p.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (s.count == 1) "1 app" else "${s.count} apps", style = Type.bodySm, color = p.textDim)
            Spacer(Modifier.width(10.dp))
            Text(
                if (percent < 1f) "<1%" else "${percent.toInt()}%",
                style = Type.label.copy(fontSize = 12.sp), color = p.textFaint,
                modifier = Modifier.sheet(CircleShape, p).padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = p.textFaint.copy(alpha = 0.6f), modifier = Modifier.padding(start = 4.dp).size(18.dp))
        }
        if (!last) Box(Modifier.padding(start = 42.dp).fillMaxWidth().height(1.dp).background(p.stroke))
    }
}

// ---- libraries -----------------------------------------------------------------------------

/** A symbol for each kind of library, drawn in one neutral tone. */
private fun iconOf(category: String): ImageVector = when (category) {
    "UI" -> Icons.Rounded.Widgets
    "Language" -> Icons.Rounded.Code
    "Jetpack" -> Icons.Rounded.Layers
    "Database" -> Icons.Rounded.Storage
    "Networking" -> Icons.Rounded.Public
    "Google & Firebase" -> Icons.Rounded.Cloud
    "Analytics & crash reporting" -> Icons.Rounded.QueryStats
    "Ads" -> Icons.Rounded.Campaign
    "Payments" -> Icons.Rounded.CreditCard
    "Serialization" -> Icons.Rounded.DataObject
    "Media" -> Icons.Rounded.PlayCircle
    "Images" -> Icons.Rounded.Image
    "Security" -> Icons.Rounded.Lock
    "Machine learning" -> Icons.Rounded.Psychology
    "Real-time communication", "Messaging" -> Icons.Rounded.Forum
    "Dependency injection" -> Icons.Rounded.Hub
    "Reactive" -> Icons.Rounded.Bolt
    "Maps" -> Icons.Rounded.Map
    "JavaScript engine", "React Native" -> Icons.Rounded.Javascript
    "Developer tools" -> Icons.Rounded.Build
    else -> Icons.Rounded.Extension
}

/** A library's category tile: the symbol of its kind on a quiet square. */
@Composable
private fun KindTile(category: String, size: Dp) {
    val p = palette
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(p.text.copy(alpha = if (p.dark) 0.08f else 0.06f)),
        contentAlignment = Alignment.Center,
    ) { Icon(iconOf(category), contentDescription = null, tint = p.textDim, modifier = Modifier.size(size * 0.5f)) }
}

/** The three most used, side by side in one card, each with its place on a badge at the tile's corner. */
@Composable
private fun TopThree(top: List<LibraryStat>, onLibrary: (String) -> Unit) {
    val p = palette
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .sheet(RoundedCornerShape(GroupRadius), p),
    ) {
        top.forEachIndexed { i, lib ->
            if (i > 0) Box(Modifier.padding(vertical = 18.dp).fillMaxHeight().width(1.dp).background(p.stroke))
            Column(
                Modifier.weight(1f).clickable { onLibrary(lib.name) }.padding(horizontal = 8.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    Box(Modifier.padding(6.dp)) { KindTile(lib.category, 48.dp) }
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(p.sheetGlass)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(p.accent),
                        contentAlignment = Alignment.Center,
                    ) { Text("${i + 1}", style = Type.label.copy(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold), color = Color.White) }
                }
                Spacer(Modifier.height(10.dp))
                // Single words like "ConstraintLayout" may wrap between their parts; names with spaces wrap only at them.
                val wrapped = remember(lib.name) { if (' ' in lib.name) lib.name else lib.name.replace(Regex("(?<=[a-z])(?=[A-Z])"), "​") }
                Text(
                    wrapped, style = Type.titleSm.copy(fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center), color = p.text,
                    maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(if (lib.count == 1) "1 app" else "${lib.count} apps", style = Type.bodySm.copy(fontSize = 12.sp), color = p.textFaint, maxLines = 1)
            }
        }
        repeat(3 - top.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** A library from fourth place down: its place, its tile, its name and kind, and its count. */
@Composable
private fun RankRow(rank: Int, lib: LibraryStat, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 12.dp, end = 18.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$rank", style = Type.label.copy(fontSize = 13.sp, textAlign = TextAlign.Center), color = p.textFaint,
            modifier = Modifier.width(26.dp),
        )
        Spacer(Modifier.width(8.dp))
        KindTile(lib.category, 38.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(lib.name, style = Type.titleSm, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(lib.category, style = Type.bodySm.copy(fontSize = 12.sp), color = p.textFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text("${lib.count}", style = Type.label.copy(fontSize = 15.sp, lineHeight = 18.sp), color = p.text)
            Text(if (lib.count == 1) "app" else "apps", style = Type.bodySm.copy(fontSize = 11.sp, lineHeight = 13.sp), color = p.textFaint)
        }
    }
}
