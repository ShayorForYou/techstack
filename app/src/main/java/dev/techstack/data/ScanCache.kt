package dev.techstack.data

import dev.techstack.core.Artifact
import dev.techstack.core.Detection
import dev.techstack.core.FullResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Full scans on disk, one JSON file per app version: "<package>@<lastUpdateTime>.json".
 * [signature] changes with the rules file, so new rules invalidate old scans.
 */
class ScanCache(private val dir: File, private val signature: String) {

    private fun file(key: String) = File(dir, key.replace(UNSAFE, "_") + ".json")

    fun save(key: String, result: FullResult) {
        runCatching {
            dir.mkdirs()
            val target = file(key)
            val tmp = File(dir, target.name + ".tmp")
            tmp.writeText(encode(result).toString())
            if (!tmp.renameTo(target)) tmp.delete()
        }
    }

    fun delete(key: String) {
        file(key).delete()
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    /** Loads scans for [keys] and deletes every other file (old app versions, other rules). */
    fun loadAll(keys: Set<String>): Map<String, FullResult> {
        val wanted = keys.associateBy { file(it).name }
        val out = HashMap<String, FullResult>()
        dir.listFiles()?.forEach { f ->
            val key = wanted[f.name]
            val result = if (key == null) null else runCatching { decode(JSONObject(f.readText())) }.getOrNull()
            if (key == null || result == null) f.delete() else out[key] = result
        }
        return out
    }

    private fun encode(r: FullResult) = JSONObject()
        .put("sig", signature)
        .put("frameworks", JSONArray(r.frameworks.map(::encode)))
        .put("libraries", JSONArray(r.libraries.map(::encode)))
        .put("artifacts", JSONArray(r.artifacts.map { JSONObject().put("c", it.coordinate).put("v", it.version).put("s", it.source) }))
        .put("flutter", JSONArray(r.flutterPackages))
        .put("flutterNotices", r.flutterPackagesFromNotices)
        .put("native", JSONArray(r.nativeLibs))
        .put("abi", r.nativeAbi ?: JSONObject.NULL)
        .put("dex", r.dexCount)
        .put("pkgs", r.packageCount)
        .put("ms", r.scanMillis)
        .put("warnings", JSONArray(r.warnings))

    private fun encode(d: Detection) = JSONObject()
        .put("id", d.id).put("name", d.name).put("category", d.category)
        .put("version", d.version ?: JSONObject.NULL).put("evidence", d.evidence)
        .put("short", d.shortName).put("details", d.details ?: JSONObject.NULL)

    private fun decode(o: JSONObject): FullResult? {
        if (o.optString("sig") != signature) return null
        return FullResult(
            frameworks = o.getJSONArray("frameworks").objects().map(::decodeDetection),
            libraries = o.getJSONArray("libraries").objects().map(::decodeDetection),
            artifacts = o.getJSONArray("artifacts").objects().map { Artifact(it.getString("c"), it.getString("v"), it.getString("s")) },
            flutterPackages = o.getJSONArray("flutter").strings(),
            flutterPackagesFromNotices = o.optBoolean("flutterNotices"),
            nativeLibs = o.getJSONArray("native").strings(),
            nativeAbi = o.optStringOrNull("abi"),
            dexCount = o.getInt("dex"),
            packageCount = o.getInt("pkgs"),
            scanMillis = o.getLong("ms"),
            warnings = o.getJSONArray("warnings").strings(),
        )
    }

    private fun decodeDetection(o: JSONObject) = Detection(
        id = o.getString("id"),
        name = o.getString("name"),
        category = o.getString("category"),
        version = o.optStringOrNull("version"),
        evidence = o.getString("evidence"),
        shortName = o.getString("short"),
        details = o.optStringOrNull("details"),
    )

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
    private fun JSONArray.strings() = (0 until length()).map(::getString)
    private fun JSONObject.optStringOrNull(key: String) = if (isNull(key)) null else optString(key).ifEmpty { null }

    private companion object {
        val UNSAFE = Regex("[^A-Za-z0-9._@-]")
    }
}
