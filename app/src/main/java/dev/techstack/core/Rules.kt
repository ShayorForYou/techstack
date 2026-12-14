package dev.techstack.core

import org.json.JSONArray
import org.json.JSONObject

/** Reads a version out of a constant string in the DEX, e.g. "okhttp/4.12.0". */
data class VersionString(val prefix: String, val regex: Regex) {
    val prefixBytes: ByteArray = prefix.toByteArray(Charsets.UTF_8)
}

/** Reads a version out of the printable strings of a native library, e.g. libflutter.so. */
data class NativeVersion(val lib: String, val regex: Regex, val label: String?)

data class Rule(
    val id: String,
    val name: String,
    val shortName: String,
    val category: String,
    /** Higher wins when several frameworks match. Libraries ignore it. */
    val priority: Int,
    val entries: List<Glob>,
    /** Java package prefixes, dot form: "okhttp3", "com.bumptech.glide". */
    val classes: List<String>,
    /** Keys into the metadata versions, e.g. "androidx.compose.runtime_runtime". */
    val versionKeys: List<String>,
    val versionString: VersionString?,
    val nativeVersion: NativeVersion?,
)

data class Rules(val frameworks: List<Rule>, val libraries: List<Rule>) {
    companion object {
        fun parse(json: String): Rules {
            val root = JSONObject(json)
            return Rules(
                frameworks = root.optJSONArray("frameworks").rules("Framework")
                    .sortedByDescending { it.priority },
                libraries = root.optJSONArray("libraries").rules("Library"),
            )
        }

        private fun JSONArray?.rules(defaultCategory: String): List<Rule> =
            if (this == null) emptyList() else (0 until length()).map { getJSONObject(it).toRule(defaultCategory) }

        private fun JSONObject.toRule(defaultCategory: String) = Rule(
            id = getString("id"),
            name = getString("name"),
            shortName = optString("short").ifEmpty { getString("name") },
            category = optString("category", defaultCategory),
            priority = optInt("priority", 0),
            entries = strings("entries").map(::Glob),
            classes = strings("classes"),
            versionKeys = strings("versionKey"),
            versionString = optJSONObject("versionString")?.let {
                VersionString(it.getString("prefix"), it.getString("regex").toRegex())
            },
            nativeVersion = optJSONObject("nativeVersion")?.let {
                NativeVersion(it.getString("lib"), it.getString("regex").toRegex(), it.optString("label").ifEmpty { null })
            },
        )

        /** Accepts a single string or an array of strings. */
        private fun JSONObject.strings(key: String): List<String> = when (val v = opt(key)) {
            is String -> listOf(v)
            is JSONArray -> (0 until v.length()).map(v::getString)
            else -> emptyList()
        }
    }
}
