package dev.techstack.core

/** A framework or library found in an APK, with the evidence that matched. */
data class Detection(
    val id: String,
    val name: String,
    val category: String,
    val version: String? = null,
    val evidence: String,
    /** Badge label in the app list. */
    val shortName: String = name,
    /** Extra facts, e.g. "Kotlin · Jetpack Compose" for a native app. */
    val details: String? = null,
)

/** A Maven artifact whose version the APK records in its metadata (META-INF/[name].version and similar). */
data class Artifact(
    val coordinate: String,
    val version: String,
    val source: String,
)

/** Cheap result: only the zip's file list is read. Enough to tell the framework. */
data class QuickResult(
    val frameworks: List<Detection>,
) {
    val primary: Detection? get() = frameworks.firstOrNull()
}

/** Full result: file list, metadata files, DEX type names and native library strings. */
data class FullResult(
    val frameworks: List<Detection>,
    val libraries: List<Detection>,
    val artifacts: List<Artifact>,
    val flutterPackages: List<String>,
    /** True when [flutterPackages] includes names from the license notices, because the snapshot keeps too few. */
    val flutterPackagesFromNotices: Boolean = false,
    val nativeLibs: List<String>,
    /** The ABI whose native libraries were listed, or null if the app has none. */
    val nativeAbi: String?,
    val dexCount: Int,
    val packageCount: Int,
    val scanMillis: Long,
    val warnings: List<String>,
)
