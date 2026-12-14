package dev.techstack.ui

import android.app.Application
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.techstack.core.ApkAnalyzer
import dev.techstack.core.Detection
import dev.techstack.core.FullResult
import dev.techstack.core.QuickResult
import dev.techstack.core.Rules
import dev.techstack.data.InstalledApp
import dev.techstack.data.InstalledApps
import dev.techstack.data.ScanCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

// ---- UI state ------------------------------------------------------------------------------

@Immutable
data class AppFilters(
    val query: String = "",
    /** Framework id to show, or null for every framework. */
    val framework: String? = null,
    /** Search is its own layer over the list: it looks at every app, whatever [framework] is picked. */
    val searching: Boolean = false,
)

@Immutable
data class Progress(val done: Int = 0, val total: Int = 0) {
    val running: Boolean get() = done < total
    val fraction: Float get() = if (total == 0) 1f else done.toFloat() / total
}

@Immutable
data class AppRow(
    val app: InstalledApp,
    val framework: Detection?,
    /** Null until the app is deep-scanned. */
    val libraryCount: Int?,
    /** Why a search matched when it was not the name, e.g. "OkHttp 4.12.0". */
    val match: String?,
)

@Immutable
data class FrameworkStat(val id: String, val name: String, val count: Int)

/** A library and how many of the installed apps use it. */
@Immutable
data class LibraryStat(val id: String, val name: String, val category: String, val count: Int)

@Immutable
data class HomeState(
    val loaded: Boolean = false,
    /** Every app, or those using the picked framework. */
    val rows: List<AppRow> = emptyList(),
    /** What the search finds, name matches first; every app while the query is blank. */
    val results: List<AppRow> = emptyList(),
    val topLibraries: List<LibraryStat> = emptyList(),
    val poolSize: Int = 0,
    val frameworkStats: List<FrameworkStat> = emptyList(),
    val libraryTotal: Int = 0,
    val quick: Progress = Progress(),
    val deep: Progress = Progress(),
)

@Immutable
data class AppVisual(val icon: ImageBitmap, val tint: Color)

interface VisualSource {
    fun cachedVisual(packageName: String): AppVisual?
    suspend fun loadVisual(packageName: String): AppVisual?
}

// ---- ViewModel -----------------------------------------------------------------------------

class AppsViewModel(application: Application) : AndroidViewModel(application), VisualSource {

    private val rulesText = application.assets.open("rules.json").bufferedReader().use { it.readText() }
    private val analyzer = ApkAnalyzer(Rules.parse(rulesText), Build.SUPPORTED_ABIS.toList())
    private val cache = ScanCache(File(application.filesDir, "scans"), signature = "${rulesText.hashCode()}-$CACHE_FORMAT")

    @OptIn(ExperimentalCoroutinesApi::class)
    private val quickDispatcher = Dispatchers.IO.limitedParallelism(4)

    /** Deep scans read whole DEX files: two background-priority threads keep the UI thread free. */
    private val deepExecutor = Executors.newFixedThreadPool(2) { r ->
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "deep-scan").apply { isDaemon = true }
    }
    private val deepDispatcher = deepExecutor.asCoroutineDispatcher()

    private val apps = MutableStateFlow<List<InstalledApp>?>(null)
    private val quick = MutableStateFlow<Map<String, QuickResult>>(emptyMap())
    private val full = MutableStateFlow<Map<String, FullResult>>(emptyMap())
    private val failures = MutableStateFlow<Map<String, String>>(emptyMap())
    private val inFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val _filters = MutableStateFlow(AppFilters())
    val filters: StateFlow<AppFilters> = _filters.asStateFlow()
    private val _selected = MutableStateFlow<InstalledApp?>(null)
    val selected: StateFlow<InstalledApp?> = _selected.asStateFlow()

    // Scans finish hundreds of times a minute; the UI needs a few frames' worth, not every one.
    private val quickThrottled = quick.throttleLatest(150)
    private val fullThrottled = full.throttleLatest(200)

    val home: StateFlow<HomeState> = combine(
        // Totals depend on scans alone, so typing and filtering never recount them.
        combine(apps, quickThrottled, fullThrottled, failures, ::summarize).flowOn(Dispatchers.Default),
        _filters,
        ::buildHome,
    )
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, HomeState())

    private val visuals = LruCache<String, AppVisual>(600)
    private var cacheLoaded = false
    private var lastLoad = 0L

    init {
        viewModelScope.launch { loadApps() }
        viewModelScope.launch {
            apps.filterNotNull().map { list -> list.filterNot { it.isSystem } }.collectLatest { pool ->
                scanQuick(pool)
                scanDeep(pool)
            }
        }
    }

    // ---- actions ---------------------------------------------------------------------------

    fun setQuery(q: String) = _filters.update { it.copy(query = q) }
    /** Selecting the active framework again shows every framework. */
    fun selectFramework(id: String?) = _filters.update { it.copy(framework = if (it.framework == id) null else id) }
    fun clearFramework() = _filters.update { it.copy(framework = null) }
    fun openSearch(query: String = "") = _filters.update { it.copy(query = query, searching = true) }
    /** Leaves the query to be cleared later, so the results hold still while the search layer fades away. */
    fun closeSearch() = _filters.update { it.copy(searching = false) }

    fun open(app: InstalledApp) {
        _selected.value = app
        if (app.cacheKey !in full.value) viewModelScope.launch(Dispatchers.IO) { deepScan(app, retryFailed = true) }
    }

    fun close() {
        _selected.value = null
    }

    /** Called when the app comes back to the foreground: picks up installs and updates. */
    fun reloadIfStale() {
        if (SystemClock.elapsedRealtime() - lastLoad > RELOAD_AFTER_MS) viewModelScope.launch { loadApps() }
    }

    fun fullFor(key: String): Flow<FullResult?> = full.map { it[key] }.distinctUntilChanged()
    fun fullNow(key: String): FullResult? = full.value[key]
    fun failureFor(key: String): Flow<String?> = failures.map { it[key] }.distinctUntilChanged()

    // ---- visuals ---------------------------------------------------------------------------

    override fun cachedVisual(packageName: String): AppVisual? = visuals.get(packageName)

    override suspend fun loadVisual(packageName: String): AppVisual? {
        visuals.get(packageName)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = getApplication<Application>().packageManager.getApplicationIcon(packageName).toBitmap(ICON_PX, ICON_PX)
                AppVisual(bitmap.asImageBitmap(), dominantColor(bitmap))
            }.getOrNull()?.also { visuals.put(packageName, it) }
        }
    }

    // ---- scanning --------------------------------------------------------------------------

    private suspend fun loadApps() {
        lastLoad = SystemClock.elapsedRealtime()
        val list = withContext(Dispatchers.IO) { InstalledApps.load(getApplication()) }
        if (!cacheLoaded) {
            cacheLoaded = true
            val cached = withContext(Dispatchers.IO) { cache.loadAll(list.map { it.cacheKey }.toSet()) }
            full.update { cached + it }
        }
        apps.value = list
    }

    private suspend fun scanQuick(pool: List<InstalledApp>) = coroutineScope {
        pool.filter { it.cacheKey !in quick.value && it.cacheKey !in full.value }.map { app ->
            async(quickDispatcher) {
                runCatching { analyzer.quick(app.apkFiles) }.onSuccess { r -> quick.update { it + (app.cacheKey to r) } }
            }
        }.awaitAll()
    }

    private suspend fun scanDeep(pool: List<InstalledApp>) = coroutineScope {
        pool.filter { it.cacheKey !in full.value && it.cacheKey !in failures.value }
            .map { app -> async(deepDispatcher) { deepScan(app, retryFailed = false) } }
            .awaitAll()
    }

    private fun deepScan(app: InstalledApp, retryFailed: Boolean) {
        val key = app.cacheKey
        if (key in full.value || (!retryFailed && key in failures.value) || !inFlight.add(key)) return
        try {
            val result = analyzer.full(app.apkFiles)
            full.update { it + (key to result) }
            failures.update { it - key }
            cache.save(key, result)
        } catch (e: Throwable) {
            failures.update { it + (key to (e.message ?: e.javaClass.simpleName)) }
        } finally {
            inFlight.remove(key)
        }
    }

    override fun onCleared() {
        deepExecutor.shutdownNow()
    }

    // ---- state builders (run on Dispatchers.Default) ----------------------------------------

    private class Summary(val home: HomeState, val all: List<AppRow>, val results: Map<String, FullResult>)

    private fun summarize(
        list: List<InstalledApp>?,
        q: Map<String, QuickResult>,
        f: Map<String, FullResult>,
        failed: Map<String, String>,
    ): Summary {
        if (list == null) return Summary(HomeState(), emptyList(), emptyMap())
        val pool = list.filterNot { it.isSystem }
        val rows = pool.map { app ->
            val result = f[app.cacheKey]
            AppRow(app, result?.frameworks?.firstOrNull() ?: q[app.cacheKey]?.primary, result?.libraries?.size, null)
        }
        val stats = rows.mapNotNull { it.framework }
            .groupBy { it.id }
            .map { (id, l) -> FrameworkStat(id, l.first().shortName, l.size) }
            .sortedByDescending { it.count }
        val libraries = pool.flatMap { app -> f[app.cacheKey]?.libraries?.distinctBy { it.id }.orEmpty() }
            .groupBy { it.id }
            .map { (id, l) -> LibraryStat(id, l.first().name, l.first().category, l.size) }
            .sortedWith(compareByDescending<LibraryStat> { it.count }.thenBy { it.name })
        val home = HomeState(
            loaded = true,
            poolSize = pool.size,
            frameworkStats = stats,
            topLibraries = libraries.take(TOP_LIBRARIES),
            libraryTotal = libraries.size,
            quick = Progress(pool.count { it.cacheKey in q || it.cacheKey in f }, pool.size),
            deep = Progress(pool.count { it.cacheKey in f || it.cacheKey in failed }, pool.size),
        )
        return Summary(home, rows, f)
    }

    private fun buildHome(s: Summary, flt: AppFilters): HomeState {
        val query = flt.query.trim()
        return s.home.copy(
            rows = if (flt.framework == null) s.all else s.all.filter { it.framework?.id == flt.framework },
            results = if (query.isEmpty()) s.all else s.all
                .mapNotNull { row ->
                    val match = matchOf(row.app, row.framework, s.results[row.app.cacheKey], query) ?: return@mapNotNull null
                    row.copy(match = match.ifEmpty { null })
                }
                .sortedBy { row -> if (row.match != null) 2 else if (row.app.label.startsWith(query, true)) 0 else 1 },
        )
    }

    /** "" for a name match, a description for a deeper match, null for no match. */
    private fun matchOf(app: InstalledApp, fw: Detection?, r: FullResult?, q: String): String? {
        if (app.label.contains(q, true) || app.packageName.contains(q, true)) return ""
        if (fw != null && fw.name.contains(q, true)) return fw.name
        if (r == null) return null
        r.libraries.firstOrNull { it.name.contains(q, true) }?.let { return listOfNotNull(it.name, it.version).joinToString(" ") }
        r.flutterPackages.firstOrNull { it.contains(q, true) }?.let { return "Dart · $it" }
        r.artifacts.firstOrNull { it.coordinate.contains(q, true) }?.let { return "${it.coordinate} ${it.version}" }
        r.nativeLibs.firstOrNull { it.contains(q, true) }?.let { return it }
        return null
    }

    private companion object {
        const val TOP_LIBRARIES = 12
        const val ICON_PX = 160
        const val CACHE_FORMAT = 2
        const val RELOAD_AFTER_MS = 20_000L
    }
}

/** Emits the first value at once, then at most one value per [ms], always the latest. */
private fun <T> Flow<T>.throttleLatest(ms: Long): Flow<T> = conflate().transform {
    emit(it)
    delay(ms)
}

/** The vivid average colour of an icon, for tinting its detail screen. */
private fun dominantColor(bitmap: android.graphics.Bitmap): Color {
    val hsv = FloatArray(3)
    var r = 0.0
    var g = 0.0
    var b = 0.0
    var total = 0.0
    val step = maxOf(1, bitmap.width / 20)
    for (y in 0 until bitmap.height step step) {
        for (x in 0 until bitmap.width step step) {
            val c = bitmap.getPixel(x, y)
            if (android.graphics.Color.alpha(c) < 128) continue
            android.graphics.Color.colorToHSV(c, hsv)
            val w = (hsv[1] * hsv[2]).toDouble().let { it * it } + 0.002
            r += android.graphics.Color.red(c) * w
            g += android.graphics.Color.green(c) * w
            b += android.graphics.Color.blue(c) * w
            total += w
        }
    }
    if (total == 0.0) return Color(0xFF8D7BFF)
    val avg = android.graphics.Color.rgb((r / total).toInt(), (g / total).toInt(), (b / total).toInt())
    android.graphics.Color.colorToHSV(avg, hsv)
    hsv[1] = (hsv[1] * 1.25f).coerceIn(0.35f, 0.9f)
    hsv[2] = hsv[2].coerceIn(0.55f, 0.95f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}
