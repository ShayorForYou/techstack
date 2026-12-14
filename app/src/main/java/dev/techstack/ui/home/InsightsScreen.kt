package dev.techstack.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.techstack.ui.FrameworkStat
import dev.techstack.ui.HomeState
import dev.techstack.ui.components.AnimatedCount
import dev.techstack.ui.components.GroupRadius
import dev.techstack.ui.components.SectionHeader
import dev.techstack.ui.components.dockClearance
import dev.techstack.ui.components.groupCell
import dev.techstack.ui.theme.Motion
import dev.techstack.ui.theme.Type
import dev.techstack.ui.theme.frameworkColor
import dev.techstack.ui.theme.palette

/** The whole phone at a glance: how apps split by framework, and the libraries they share. */
@Composable
internal fun InsightsPage(home: HomeState, list: LazyListState, top: Dp, onFramework: (String) -> Unit, onLibrary: (String) -> Unit) {
    val p = palette
    val total = home.frameworkStats.sumOf { it.count }.coerceAtLeast(1)
    val most = home.topLibraries.firstOrNull()?.count?.coerceAtLeast(1) ?: 1
    LazyColumn(state = list, contentPadding = PaddingValues(top = top, bottom = dockClearance()), modifier = Modifier.fillMaxSize()) {
        item(key = "title") { LargeTitle("Insights", "What your apps are made of", list) }
        item(key = "split") { Split(home) }
        if (home.frameworkStats.isNotEmpty()) item(key = "fw-h") { Heading("Frameworks") }
        itemsIndexed(home.frameworkStats, key = { _, s -> "fw-" + s.id }, contentType = { _, _ -> "bar" }) { i, s ->
            BarRow(
                s.name, s.count, s.count / total.toFloat(), frameworkColor(s.id), { onFramework(s.id) },
                Modifier.animateItem().groupCell(p, first = i == 0, last = i == home.frameworkStats.lastIndex, dividerInset = 18.dp),
            )
        }
        if (home.topLibraries.isNotEmpty()) item(key = "lib-h") { Heading("Most used libraries") }
        itemsIndexed(home.topLibraries, key = { _, l -> "lib-" + l.id }, contentType = { _, _ -> "bar" }) { i, l ->
            BarRow(
                l.name, l.count, l.count / most.toFloat(), p.accent, { onLibrary(l.name) },
                Modifier.animateItem().groupCell(p, first = i == 0, last = i == home.topLibraries.lastIndex, dividerInset = 18.dp),
            )
        }
    }
}

@Composable
private fun Heading(text: String) = SectionHeader(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 10.dp))

/** A name, its count and a bar that grows to its share. The bar is read only while drawing. */
@Composable
private fun BarRow(name: String, count: Int, share: Float, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val fill = remember { Animatable(0f) }
    LaunchedEffect(share) { fill.animateTo(share, Motion.slow()) }
    Column(modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = Type.titleSm, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (count == 1) "1 app" else "$count apps", style = Type.label, color = p.textDim)
        }
        Spacer(Modifier.height(9.dp))
        Box(
            Modifier.fillMaxWidth().height(5.dp).drawBehind {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(p.surfaceHigh, cornerRadius = r)
                val w = size.width * fill.value
                if (w > 0f) drawRoundRect(color, size = Size(w.coerceAtLeast(size.height), size.height), cornerRadius = r)
            },
        )
    }
}

/** The donut beside the totals. */
@Composable
private fun Split(home: HomeState) {
    val p = palette
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(GroupRadius)).background(p.surface).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Donut(home.frameworkStats, Modifier.size(148.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedCount(home.poolSize, Type.display.copy(fontSize = 34.sp, lineHeight = 38.sp), color = p.text)
                Text("apps", style = Type.bodySm, color = p.textDim)
            }
        }
        Spacer(Modifier.width(26.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Total(home.frameworkStats.size, if (home.frameworkStats.size == 1) "framework" else "frameworks")
            Total(home.libraryTotal, if (home.libraryTotal == 1) "library" else "libraries")
            val scanned = if (home.deep.total == 0) 1f else home.deep.fraction
            Total((scanned * 100).toInt(), "scanned", suffix = "%")
        }
    }
}

@Composable
private fun Total(value: Int, label: String, modifier: Modifier = Modifier, suffix: String = "") {
    val p = palette
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            AnimatedCount(value, Type.title, color = p.text)
            if (suffix.isNotEmpty()) Text(suffix, style = Type.title, color = p.textDim)
        }
        Text(label, style = Type.bodySm.copy(fontSize = 12.sp), color = p.textFaint, maxLines = 1)
    }
}

/**
 * A ring with one arc per framework. It sweeps in on first show, and arcs resize smoothly as
 * the scan finds more. All of it is read in the draw phase.
 */
@Composable
private fun Donut(stats: List<FrameworkStat>, modifier: Modifier = Modifier, center: @Composable () -> Unit) {
    val p = palette
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(stats.isNotEmpty()) {
        if (stats.isNotEmpty()) sweep.animateTo(1f, tween(1000, easing = FastOutSlowInEasing))
    }
    val values = remember { HashMap<String, Animatable<Float, AnimationVector1D>>() }
    stats.forEach { s ->
        key(s.id) {
            val v = remember { Animatable(s.count.toFloat()) }
            values[s.id] = v
            LaunchedEffect(s.count) { v.animateTo(s.count.toFloat(), Motion.slow()) }
        }
    }
    Box(
        modifier.drawBehind {
            val stroke = 15.dp.toPx()
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            drawArc(p.surfaceHigh, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            val total = stats.sumOf { (values[it.id]?.value ?: 0f).toDouble() }.toFloat()
            if (total <= 0f) return@drawBehind
            val gap = if (stats.size > 1) 2.5f else 0f
            var start = -90f
            val full = 360f * sweep.value
            stats.forEach { s ->
                val arc = (values[s.id]?.value ?: 0f) / total * full
                // Every framework keeps a visible sliver, however few apps use it.
                val draw = (arc - gap).coerceAtLeast(minOf(arc, 1.2f))
                if (draw > 0f) drawArc(frameworkColor(s.id), start + (arc - draw) / 2, draw, false, topLeft, arcSize, style = Stroke(stroke))
                start += arc
            }
        },
        contentAlignment = Alignment.Center,
    ) { center() }
}
