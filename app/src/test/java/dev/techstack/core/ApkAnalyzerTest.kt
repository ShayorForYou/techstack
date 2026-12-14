package dev.techstack.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.TreeSet
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkAnalyzerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val rules = Rules.parse(File("src/main/assets/rules.json").readText())
    private val analyzer = ApkAnalyzer(rules, listOf("arm64-v8a", "armeabi-v7a"))

    @Test
    fun rulesFileIsValid() {
        val ids = (rules.frameworks + rules.libraries).map { it.id }
        assertEquals("duplicate rule ids", ids.size, ids.toSet().size)
        assertTrue(rules.frameworks.any { it.id == ApkAnalyzer.NATIVE_ID && it.priority == 0 })
        (rules.frameworks + rules.libraries).forEach { r ->
            assertTrue("${r.id} can never match", r.entries.isNotEmpty() || r.classes.isNotEmpty() || r.versionKeys.isNotEmpty())
        }
    }

    @Test
    fun glob() {
        val entries = TreeSet(listOf("lib/arm64-v8a/libflutter.so", "assets/flutter_assets/a/b.json", "classes.dex", "classes2.dex"))
        assertEquals("lib/arm64-v8a/libflutter.so", Glob("lib/*/libflutter.so").firstMatch(entries))
        assertEquals("assets/flutter_assets/a/b.json", Glob("assets/flutter_assets/").firstMatch(entries))
        assertEquals("classes.dex", Glob("classes.dex").firstMatch(entries))
        assertEquals(null, Glob("lib/*.so").firstMatch(entries))
        assertTrue(Glob("lib/**.so").matches("lib/x86/libfoo.so"))
        assertTrue(Glob("lib/*/libQt5Core*.so").matches("lib/arm64-v8a/libQt5Core_arm64-v8a.so"))
    }

    @Test
    fun coordinates() {
        assertEquals("androidx.core:core", ApkAnalyzer.coordinateOf("androidx.core_core"))
        assertEquals("androidx.compose.ui:ui-tooling", ApkAnalyzer.coordinateOf("androidx.compose.ui_ui-tooling"))
        assertEquals("kotlinx-coroutines-core", ApkAnalyzer.coordinateOf("kotlinx_coroutines_core"))
    }

    @Test
    fun flutterApp() {
        val apk = zip(
            "classes.dex" to dex(
                classes = listOf("Lokhttp3/OkHttpClient;", "Lkotlin/Unit;", "Lio/flutter/embedding/android/FlutterActivity;", "LNoPackage;"),
                strings = listOf("okhttp/4.12.0", "unrelated"),
            ),
            "lib/arm64-v8a/libflutter.so" to bin("junk", "3.5.0 (stable) (Tue Jul 30 02:17:59 2024 -0700) on \"android_arm64\""),
            "lib/arm64-v8a/libapp.so" to bin("package:dio/src/dio.dart", "package:flutter/widgets.dart", "xx package:provider/provider.dart"),
            "lib/x86_64/libflutter.so" to bin("other abi"),
            "assets/flutter_assets/AssetManifest.json" to "{}".toByteArray(),
            "META-INF/androidx.core_core.version" to "1.13.1\n".toByteArray(),
            "META-INF/kotlinx_coroutines_core.version" to "1.8.1".toByteArray(),
            "META-INF/broken.version" to "task ':x' property 'version'".toByteArray(),
            "firebase-messaging.properties" to "version=24.0.0\nclient=firebase-messaging\n".toByteArray(),
        )

        assertEquals("flutter", analyzer.quick(listOf(apk)).primary?.id)

        val r = analyzer.full(listOf(apk))
        assertEquals(listOf("flutter"), r.frameworks.map { it.id })
        assertEquals("Dart 3.5.0", r.frameworks.single().version)
        assertEquals(listOf("dio", "provider"), r.flutterPackages)
        assertEquals("arm64-v8a", r.nativeAbi)
        assertEquals(listOf("libapp.so", "libflutter.so"), r.nativeLibs)

        val libs = r.libraries.associateBy { it.id }
        assertEquals("4.12.0", libs.getValue("okhttp").version)
        assertEquals("package okhttp3", libs.getValue("okhttp").evidence)
        assertNotNull(libs["kotlin"])
        assertEquals("1.8.1", libs.getValue("coroutines").version)
        assertTrue(libs.getValue("coroutines").evidence.startsWith("metadata"))
        assertEquals("24.0.0", libs.getValue("fcm").version)
        assertFalse("compose" in libs)

        val artifacts = r.artifacts.associate { it.coordinate to it.version }
        assertEquals("1.13.1", artifacts["androidx.core:core"])
        assertFalse(artifacts.keys.any { "broken" in it })
        assertEquals(1, r.dexCount)
        assertEquals(3, r.packageCount)
        assertTrue(r.warnings.toString(), r.warnings.isEmpty())
    }

    @Test
    fun flutterDebugBuildReadsKernelWithVersions() {
        // A kernel's string table is one long printable run: names must survive the chunking.
        val filler = "x".repeat(10_000)
        val kernel = bin(
            filler + "package:dio/dio.dart" + filler +
                "file:///home/u/.pub-cache/hosted/pub.dev/dio-5.4.3+1/lib/dio.dart" + filler + "package:http/http.dart",
        )
        val apk = zip(
            "classes.dex" to dex(listOf("Lio/flutter/embedding/engine/FlutterEngine;")),
            "lib/arm64-v8a/libflutter.so" to bin("3.4.0 (stable) (x)"),
            "assets/flutter_assets/kernel_blob.bin" to kernel,
        )
        val r = analyzer.full(listOf(apk))
        assertEquals("Debug build (JIT)", r.frameworks.single().details)
        assertEquals(listOf("dio 5.4.3+1", "http"), r.flutterPackages)
    }

    @Test
    fun strippedFlutterReleaseFallsBackToLicenseNotices() {
        val sep = "-".repeat(80)
        val notices = listOf(
            "dio\n\nMIT License\nCopyright (c) dio authors",
            "skia\nzlib\n\nCopyright The Skia Authors\n\nmore text\nnot_a_heading",
            "abseil-cpp\nflutter\n\nApache License",
            "flutter_lints\nriverpod\nflutter_riverpod\n\nMIT License",
        ).joinToString("\n$sep\n")
        val apk = zip(
            "classes.dex" to dex(listOf("Lio/flutter/embedding/engine/FlutterEngine;")),
            "lib/arm64-v8a/libflutter.so" to bin("3.4.0 (stable) (x)"),
            "lib/arm64-v8a/libapp.so" to bin(
                "6b959e9909a17b8e29b0663a6d99e646product no-asan dwarf_stack_traces arm64 android",
                "package:my_app/main.dart",
            ),
            "assets/flutter_assets/NOTICES.Z" to gzip(notices),
        )
        val r = analyzer.full(listOf(apk))
        assertTrue(r.flutterPackagesFromNotices)
        assertEquals(listOf("dio", "flutter_riverpod", "my_app", "riverpod"), r.flutterPackages)
    }

    @Test
    fun fullSnapshotSkipsLicenseNotices() {
        val names = (1..12).map { "pkg_$it" }
        val apk = zip(
            "classes.dex" to dex(listOf("Lio/flutter/embedding/engine/FlutterEngine;")),
            "lib/arm64-v8a/libflutter.so" to bin("3.4.0 (stable) (x)"),
            "lib/arm64-v8a/libapp.so" to bin("xproduct no-dwarf_stack_traces_mode arm64", *names.map { "package:$it/a.dart" }.toTypedArray()),
            "assets/flutter_assets/NOTICES.Z" to gzip("extra\n\nMIT"),
        )
        val r = analyzer.full(listOf(apk))
        assertFalse(r.flutterPackagesFromNotices)
        assertEquals(names.sorted(), r.flutterPackages)
    }

    private fun gzip(text: String): ByteArray =
        java.io.ByteArrayOutputStream().also { out -> java.util.zip.GZIPOutputStream(out).use { it.write(text.toByteArray()) } }.toByteArray()

    @Test
    fun nativeStringsStopsWhenAsked() {
        val seen = mutableListOf<String>()
        NativeStrings.scan(bin("first-string", "second-string", "third-string").inputStream()) { seen += it; it != "second-string" }
        assertEquals(listOf("first-string", "second-string"), seen)
    }

    @Test
    fun nativeComposeApp() {
        val apk = zip("classes.dex" to dex(listOf("Lkotlin/Unit;", "Landroidx/compose/runtime/Composer;", "Lcom/example/Main;")))
        val r = analyzer.full(listOf(apk))
        val fw = r.frameworks.single()
        assertEquals("native", fw.id)
        assertEquals("Kotlin · Jetpack Compose", fw.details)
    }

    @Test
    fun splitApksAreMerged() {
        val base = zip("classes.dex" to dex(listOf("Lcom/facebook/react/bridge/Bridge;")))
        val split = zip("lib/arm64-v8a/libhermes.so" to bin("x"))
        val r = analyzer.full(listOf(base, split))
        assertEquals("react_native", r.frameworks.first().id)
        assertTrue(r.libraries.any { it.id == "hermes" })
    }

    @Test
    fun brokenDexIsAWarningNotACrash() {
        val apk = zip("classes.dex" to "not a dex".toByteArray())
        val r = analyzer.full(listOf(apk))
        assertEquals("native", r.frameworks.single().id)
        assertTrue(r.warnings.any { "classes.dex" in it })
    }

    /**
     * ./gradlew testDebugUnitTest --tests '*realApk' -PtestApk=/path/to/app.apk
     * A folder means base.apk plus its split APKs; several paths are separated by ':'.
     */
    @Test
    fun realApk() {
        val arg = System.getProperty("testApk")
        assumeTrue("set -PtestApk to run", !arg.isNullOrBlank())
        for (path in arg!!.split(':')) {
            val file = File(path)
            val apks = if (file.isDirectory) {
                file.listFiles { f -> f.extension == "apk" }!!.sortedBy { if (it.name == "base.apk") "" else it.name }
            } else listOf(file)
            val quick = analyzer.quick(apks)
            val r = analyzer.full(apks)
            println("=".repeat(70))
            println(r.toReport(file.name))
            println("-- quick: ${quick.primary?.name}; ${r.dexCount} dex, ${r.packageCount} packages, ${r.scanMillis} ms, warnings=${r.warnings}")
            assertTrue(r.frameworks.isNotEmpty())
        }
    }

    // ---- fixtures --------------------------------------------------------------------------

    private fun zip(vararg entries: Pair<String, ByteArray>): File {
        val file = tmp.newFile("app-${System.nanoTime()}.apk")
        ZipOutputStream(FileOutputStream(file)).use { out ->
            for ((name, bytes) in entries) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
        }
        return file
    }

    /** Printable strings separated by non-printable bytes, like a .so file. */
    private fun bin(vararg strings: String): ByteArray =
        strings.joinToString("\u0000\u0001", prefix = "\u0007\u0000", postfix = "\u0000").toByteArray(Charsets.ISO_8859_1)

    /** A DEX file with just the tables the reader uses: string_ids, type_ids and class_defs. */
    private fun dex(classes: List<String>, strings: List<String> = emptyList()): ByteArray {
        val all = (classes + strings).distinct().sorted()
        val data = all.map { s ->
            val utf = s.toByteArray(Charsets.UTF_8)
            byteArrayOf(*uleb128(s.length), *utf, 0)
        }
        val headerSize = 0x70
        val stringIdsOff = headerSize
        val typeIdsOff = stringIdsOff + all.size * 4
        val classDefsOff = typeIdsOff + classes.size * 4
        val dataOff = classDefsOff + classes.size * 32
        val buf = ByteBuffer.allocate(dataOff + data.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("dex\n035\u0000".toByteArray(Charsets.ISO_8859_1))
        buf.putInt(0x38, all.size).putInt(0x3C, stringIdsOff)
        buf.putInt(0x40, classes.size).putInt(0x44, typeIdsOff)
        buf.putInt(0x60, classes.size).putInt(0x64, classDefsOff)
        var p = dataOff
        all.forEachIndexed { i, _ ->
            buf.putInt(stringIdsOff + i * 4, p)
            buf.position(p); buf.put(data[i]); p += data[i].size
        }
        classes.forEachIndexed { i, c ->
            buf.putInt(typeIdsOff + i * 4, all.indexOf(c))
            buf.putInt(classDefsOff + i * 32, i)
        }
        return buf.array()
    }

    private fun uleb128(value: Int): ByteArray {
        val out = mutableListOf<Byte>()
        var v = value
        do {
            var b = v and 0x7F
            v = v ushr 7
            if (v != 0) b = b or 0x80
            out += b.toByte()
        } while (v != 0)
        return out.toByteArray()
    }
}
