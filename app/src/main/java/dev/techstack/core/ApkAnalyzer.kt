package dev.techstack.core

import java.io.File
import java.util.NavigableSet
import java.util.Properties
import java.util.TreeMap
import java.util.TreeSet
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile

/**
 * Finds the framework and libraries of an installed app from its APK files (base plus splits).
 * Uses only java.util.zip, so it runs on Android and in JVM unit tests.
 *
 * @param preferredAbis the device's ABIs in order of preference (Build.SUPPORTED_ABIS)
 */
class ApkAnalyzer(private val rules: Rules, private val preferredAbis: List<String>) {

    /** Reads only each zip's file list. Fast enough to run on every installed app. */
    fun quick(apks: List<File>): QuickResult {
        val entries = TreeSet<String>()
        for (apk in apks) ZipFile(apk).use { zip -> zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entries += it.name } }
        val frameworks = matchFrameworks(entries, packages = null).map { (rule, evidence) -> rule.toDetection(evidence) }
        return QuickResult(frameworks)
    }

    fun full(apks: List<File>): FullResult {
        val started = System.currentTimeMillis()
        val warnings = mutableListOf<String>()
        val zips = apks.map(::ZipFile)
        try {
            // Entry path -> the zip holding it. The base APK comes first and wins on duplicates.
            val owner = TreeMap<String, ZipFile>()
            for (zip in zips) zip.entries().asSequence().filterNot { it.isDirectory }.forEach { owner.putIfAbsent(it.name, zip) }
            val entries: NavigableSet<String> = owner.navigableKeySet()

            val metadata = readMetadata(owner)

            // DEX: defined packages and version strings.
            val versionStrings = (rules.frameworks + rules.libraries).mapNotNull { r -> r.versionString?.let { r.id to it } }.toMap()
            val packages = HashSet<String>()
            val dexVersions = HashMap<String, String>()
            val dexFiles = owner.keys.filter { DEX_NAME.matches(it) }
            for (name in dexFiles) {
                try {
                    val bytes = owner.getValue(name).let { zip -> zip.getInputStream(zip.getEntry(name)).use { it.readBytes() } }
                    DexReader.read(bytes, versionStrings, packages, dexVersions)
                } catch (e: Exception) {
                    warnings += "Could not read $name: ${e.message ?: e.javaClass.simpleName}"
                }
            }
            val sortedPackages = TreeSet(packages)
            if (dexFiles.isNotEmpty() && packages.isEmpty()) {
                warnings += "The DEX files define no named packages. The app may be packed or protected, so libraries can be missed."
            }

            // Native libraries for one ABI.
            val abis = entries.mapNotNull { NATIVE_LIB.matchEntire(it)?.groupValues?.get(1) }.toSet()
            val abi = preferredAbis.firstOrNull { it in abis } ?: abis.sorted().firstOrNull()
            val nativeLibs = if (abi == null) emptyList() else entries.filter { it.startsWith("lib/$abi/") && it.endsWith(".so") }.map { it.substringAfterLast('/') }

            fun nativeVersion(nv: NativeVersion): String? {
                val path = abi?.let { "lib/$it/${nv.lib}" }?.takeIf { it in entries }
                    ?: entries.firstOrNull { it.startsWith("lib/") && it.endsWith("/${nv.lib}") }
                    ?: return null
                var found: String? = null
                try {
                    val zip = owner.getValue(path)
                    zip.getInputStream(zip.getEntry(path)).use { input ->
                        NativeStrings.scan(input) { s -> found = nv.regex.find(s)?.groupValues?.getOrNull(1); found == null }
                    }
                } catch (e: Exception) {
                    warnings += "Could not read $path: ${e.message ?: e.javaClass.simpleName}"
                }
                return found?.let { v -> nv.label?.let { "$it $v" } ?: v }
            }

            fun versionOf(rule: Rule): String? =
                rule.nativeVersion?.let(::nativeVersion)
                    ?: rule.versionKeys.firstNotNullOfOrNull { metadata[it]?.version }
                    ?: dexVersions[rule.id]

            val libraries = rules.libraries.mapNotNull { rule ->
                val evidence = matchEvidence(rule, entries, sortedPackages)
                    ?: rule.versionKeys.firstNotNullOfOrNull { metadata[it]?.source?.let { s -> "metadata $s" } }
                    ?: return@mapNotNull null
                rule.toDetection(evidence, version = versionOf(rule))
            }.sortedWith(compareBy({ it.category }, { it.name.lowercase() }))
            val libraryIds = libraries.map { it.id }.toSet()

            val frameworks = matchFrameworks(entries, sortedPackages).map { (rule, evidence) ->
                val details = when (rule.id) {
                    NATIVE_ID -> listOf(
                        if (KOTLIN_ID in libraryIds) "Kotlin" else "Java",
                        if (COMPOSE_ID in libraryIds) "Jetpack Compose" else "Android Views",
                    ).joinToString(" · ")
                    FLUTTER_ID -> if (FLUTTER_KERNEL in entries) "Debug build (JIT)" else "Release build (AOT)"
                    else -> null
                }
                rule.toDetection(evidence, version = versionOf(rule), details = details)
            }

            val dart = if (frameworks.any { it.id == FLUTTER_ID }) flutterPackages(owner, entries, abi, warnings) else null

            return FullResult(
                frameworks = frameworks,
                libraries = libraries,
                artifacts = metadata.values.map { Artifact(it.coordinate, it.version, it.source) }.sortedBy { it.coordinate },
                flutterPackages = dart?.list.orEmpty(),
                flutterPackagesFromNotices = dart?.fromNotices == true,
                nativeLibs = nativeLibs.sorted(),
                nativeAbi = abi,
                dexCount = dexFiles.size,
                packageCount = packages.size,
                scanMillis = System.currentTimeMillis() - started,
                warnings = warnings,
            )
        } finally {
            zips.forEach { runCatching { it.close() } }
        }
    }

    /** Frameworks that match, best first. The native fallback is dropped when another framework matches. */
    private fun matchFrameworks(entries: NavigableSet<String>, packages: NavigableSet<String>?): List<Pair<Rule, String>> {
        val matched = rules.frameworks.mapNotNull { rule ->
            matchEvidence(rule, entries, packages)?.let { rule to it }
        }
        val specific = matched.filter { it.first.priority > 0 }
        return specific.ifEmpty { matched.take(1) }
    }

    /** Why [rule] matches, or null. [packages] is null in a quick scan. */
    private fun matchEvidence(rule: Rule, entries: NavigableSet<String>, packages: NavigableSet<String>?): String? {
        rule.entries.firstNotNullOfOrNull { it.firstMatch(entries) }?.let { return "file $it" }
        if (packages != null) {
            for (prefix in rule.classes) {
                val hit = packages.subSet(prefix, true, "$prefix￿", false).firstOrNull { it == prefix || it.startsWith("$prefix.") }
                if (hit != null) return "package $hit"
            }
        }
        return null
    }

    private class Meta(val coordinate: String, val version: String, val source: String)

    /**
     * Versions recorded by the build, keyed for rules' versionKey:
     * - META-INF/<group>_<artifact>.version (AndroidX, Kotlin coroutines, …) -> key "<group>_<artifact>"
     * - <name>.properties at the root with client= and version= (Play services, Firebase) -> key "<client>"
     * - META-INF/maven/<group>/<artifact>/pom.properties -> key "<group>:<artifact>"
     */
    private fun readMetadata(owner: Map<String, ZipFile>): Map<String, Meta> {
        val out = LinkedHashMap<String, Meta>()
        for ((name, zip) in owner) {
            when {
                name.startsWith("META-INF/") && name.endsWith(".version") && name.count { it == '/' } == 1 -> {
                    val key = name.removePrefix("META-INF/").removeSuffix(".version")
                    val version = readSmall(zip, name)?.lineSequence()?.firstOrNull()?.trim() ?: continue
                    if (VERSION.matches(version)) out[key] = Meta(coordinateOf(key), version, name)
                }
                '/' !in name && name.endsWith(".properties") -> {
                    val props = readSmall(zip, name)?.let(::properties) ?: continue
                    val client = props.getProperty("client") ?: continue
                    val version = props.getProperty("version")?.trim() ?: continue
                    if (VERSION.matches(version)) out[client] = Meta(client, version, name)
                }
                name.startsWith("META-INF/maven/") && name.endsWith("/pom.properties") -> {
                    val props = readSmall(zip, name)?.let(::properties) ?: continue
                    val key = "${props.getProperty("groupId") ?: continue}:${props.getProperty("artifactId") ?: continue}"
                    val version = props.getProperty("version")?.trim() ?: continue
                    if (VERSION.matches(version)) out[key] = Meta(key, version, name)
                }
            }
        }
        return out
    }

    private class DartPackages(val list: List<String>, val fromNotices: Boolean)

    /**
     * Dart packages, from "package:<name>/" library URIs in the compiled Dart code: the AOT snapshot
     * (libapp.so) of a release build, or the kernel (kernel_blob.bin) of a debug build.
     * Versions come from pub-cache paths ("pub.dev/<name>-<version>/"), which mostly debug builds keep.
     *
     * A release built with --split-debug-info or --obfuscate (snapshot flag "dwarf_stack_traces") keeps
     * almost no library URIs. Then the names in the license notices (NOTICES.Z) are added: every
     * package the build bundled, without versions, and possibly some dev dependencies.
     * Returns "name" or "name version".
     */
    private fun flutterPackages(owner: Map<String, ZipFile>, entries: NavigableSet<String>, abi: String?, warnings: MutableList<String>): DartPackages {
        val path = abi?.let { "lib/$it/libapp.so" }?.takeIf { it in entries }
            ?: entries.firstOrNull { it.startsWith("lib/") && it.endsWith("/libapp.so") }
            ?: FLUTTER_KERNEL.takeIf { it in entries }
        val names = TreeSet<String>()
        val versions = HashMap<String, String>()
        var stripped = false
        if (path != null) {
            try {
                val zip = owner.getValue(path)
                zip.getInputStream(zip.getEntry(path)).use { input ->
                    NativeStrings.scan(input, minLength = 10) { s ->
                        DART_PACKAGE.findAll(s).forEach { names += it.groupValues[1] }
                        PUB_CACHE_PATH.findAll(s).forEach { versions[it.groupValues[1]] = it.groupValues[2] }
                        if (!stripped && "product " in s && STRIPPED_SNAPSHOT.containsMatchIn(s)) stripped = true
                        true
                    }
                }
            } catch (e: Exception) {
                warnings += "Could not read $path: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        names -= DART_SDK_PACKAGES
        var fromNotices = false
        if ((stripped || names.size < MIN_SNAPSHOT_PACKAGES) && FLUTTER_NOTICES in entries) {
            val noticed = noticePackages(owner.getValue(FLUTTER_NOTICES), warnings)
            if (noticed.isNotEmpty()) {
                fromNotices = true
                names += noticed
            }
        }
        return DartPackages(names.map { name -> versions[name]?.let { "$name $it" } ?: name }, fromNotices)
    }

    /**
     * Package names from the gzipped license notices. Sections are split by a line of 80 dashes
     * and open with the names they cover, one per line, up to the first blank line. Engine and SDK
     * libraries (skia, zlib, …) and test-only tooling are dropped.
     */
    private fun noticePackages(zip: ZipFile, warnings: MutableList<String>): Set<String> {
        val out = HashSet<String>()
        try {
            GZIPInputStream(zip.getInputStream(zip.getEntry(FLUTTER_NOTICES))).bufferedReader().useLines { lines ->
                var heading = true
                for (line in lines) {
                    when {
                        line == NOTICES_SEPARATOR -> heading = true
                        !heading -> Unit
                        line.isBlank() -> heading = false
                        else -> line.trim().takeIf { DART_NAME.matches(it) }?.let { out += it }
                    }
                }
            }
        } catch (e: Exception) {
            warnings += "Could not read $FLUTTER_NOTICES: ${e.message ?: e.javaClass.simpleName}"
        }
        return out - DART_SDK_PACKAGES - NOTICES_NOT_PACKAGES
    }

    private fun readSmall(zip: ZipFile, name: String): String? {
        val entry = zip.getEntry(name) ?: return null
        if (entry.size > MAX_METADATA_SIZE) return null
        return zip.getInputStream(entry).use { it.readBytes() }.toString(Charsets.UTF_8)
    }

    private fun properties(text: String) = Properties().apply { load(text.reader()) }

    private fun Rule.toDetection(evidence: String, version: String? = null, details: String? = null) =
        Detection(id = id, name = name, category = category, version = version, evidence = evidence, shortName = shortName, details = details)

    companion object {
        const val NATIVE_ID = "native"
        const val FLUTTER_ID = "flutter"
        const val KOTLIN_ID = "kotlin"
        const val COMPOSE_ID = "compose"

        private const val MAX_METADATA_SIZE = 8 * 1024
        private val DEX_NAME = Regex("classes\\d*\\.dex")
        private val NATIVE_LIB = Regex("lib/([^/]+)/[^/]+\\.so")
        private val VERSION = Regex("[0-9][0-9A-Za-z.+_-]{0,39}")
        private val DART_PACKAGE = Regex("package:([a-z][a-z0-9_]*)/")
        private val PUB_CACHE_PATH = Regex("(?:pub\\.dev|pub\\.dartlang\\.org)/([a-z][a-z0-9_]*)-([0-9][0-9A-Za-z.+-]*)/")
        private val DART_SDK_PACKAGES = setOf("flutter", "flutter_web_plugins", "sky_engine")
        private const val FLUTTER_KERNEL = "assets/flutter_assets/kernel_blob.bin"
        private const val FLUTTER_NOTICES = "assets/flutter_assets/NOTICES.Z"
        private val NOTICES_SEPARATOR = "-".repeat(80)
        private val DART_NAME = Regex("[a-z][a-z0-9_]*")

        /** Fewer names than this from the snapshot means its library URIs were most likely stripped. */
        private const val MIN_SNAPSHOT_PACKAGES = 10

        /** The snapshot's feature flags say "dwarf_stack_traces" (stripped) or "no-dwarf_stack_traces_mode". */
        private val STRIPPED_SNAPSHOT = Regex("(?<!no-)\\bdwarf_stack_traces\\b")

        /** Notice headings that name Flutter engine or Dart SDK sources, or test-only tooling, not app packages. */
        private val NOTICES_NOT_PACKAGES = setOf(
            // Engine and SDK third-party code.
            "accessibility", "ai", "angle", "benchmark", "boringssl", "brotli", "ceval", "cpu_features", "dart",
            "dawn", "devtools", "etc1", "etc_decoder", "expat", "ffx_spd", "fiat", "flatbuffers", "freetype2",
            "fuchsia_sdk", "glfw", "glslang", "harfbuzz", "icu", "include", "inja", "json", "khronos", "libcxx",
            "libcxxabi", "libjxl", "libpng", "libtess2", "libwebp", "llvm_libc", "perfetto",
            "process_runner", "rapidjson", "re2", "shaderc", "skia", "sqlite", "swiftshader", "test_shaders",
            "tonic", "volk", "vulkan", "vulkan_memory_allocator", "web_locale_keymap", "web_test_fonts", "wuffs",
            "wycheproof_testvectors", "xxhash", "yapf", "yapf_diff", "zlib",
            // Test and lint tooling that is never compiled into the app.
            "flutter_test", "flutter_driver", "integration_test", "flutter_lints", "lints", "test_api", "matcher",
            "fake_async", "boolean_selector", "leak_tracker_flutter_testing", "leak_tracker_testing",
        )

        /** "androidx.core_core" -> "androidx.core:core"; "kotlinx_coroutines_core" -> "kotlinx-coroutines-core". */
        fun coordinateOf(key: String): String {
            val underscore = key.indexOf('_')
            return if (underscore > 0 && '.' in key.substring(0, underscore)) {
                key.substring(0, underscore) + ":" + key.substring(underscore + 1)
            } else {
                key.replace('_', '-')
            }
        }
    }
}
