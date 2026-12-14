package dev.techstack.core

/**
 * Minimal DEX reader. It reads only the header tables, not code:
 * - the packages of the classes the file defines (class_defs -> type_ids -> string_ids)
 * - constant strings that start with a known prefix, for version strings like "okhttp/4.12.0"
 *
 * Format: https://source.android.com/docs/core/runtime/dex-format
 */
internal object DexReader {
    private const val HEADER_SIZE = 0x70
    private const val CLASS_DEF_SIZE = 32
    private const val MAX_VERSION_STRING = 256

    /**
     * @param versionStrings rule id -> prefix and regex; the first group of a match is the version
     * @param packages receives package names in dot form ("okhttp3.internal")
     * @param versions receives rule id -> version for the first matching string
     */
    fun read(
        dex: ByteArray,
        versionStrings: Map<String, VersionString>,
        packages: MutableSet<String>,
        versions: MutableMap<String, String>,
    ) {
        require(dex.size >= HEADER_SIZE && dex[0] == 'd'.code.toByte() && dex[1] == 'e'.code.toByte() && dex[2] == 'x'.code.toByte()) {
            "not a DEX file"
        }
        val stringIdsSize = u32(dex, 0x38)
        val stringIdsOff = u32(dex, 0x3C)
        val typeIdsSize = u32(dex, 0x40)
        val typeIdsOff = u32(dex, 0x44)
        val classDefsSize = u32(dex, 0x60)
        val classDefsOff = u32(dex, 0x64)

        for (i in 0 until classDefsSize) {
            val typeIdx = u32(dex, classDefsOff + i * CLASS_DEF_SIZE)
            if (typeIdx !in 0 until typeIdsSize) continue
            val stringIdx = u32(dex, typeIdsOff + typeIdx * 4)
            if (stringIdx !in 0 until stringIdsSize) continue
            packageOf(dex, stringStart(dex, stringIdsOff, stringIdx))?.let(packages::add)
        }

        val pending = versionStrings.filterKeys { it !in versions }
        if (pending.isEmpty()) return
        for (i in 0 until stringIdsSize) {
            val start = stringStart(dex, stringIdsOff, i)
            for ((id, vs) in pending) {
                if (id in versions || !startsWith(dex, start, vs.prefixBytes)) continue
                vs.regex.find(cString(dex, start))?.groupValues?.getOrNull(1)?.let { versions[id] = it }
            }
        }
    }

    /** Offset of the string's bytes: string_data_item is a ULEB128 length followed by MUTF-8 bytes. */
    private fun stringStart(dex: ByteArray, stringIdsOff: Int, index: Int): Int {
        var p = u32(dex, stringIdsOff + index * 4)
        while (dex[p].toInt() and 0x80 != 0) p++
        return p + 1
    }

    /** "Lcom/foo/Bar;" -> "com.foo". Null for classes in the default package. */
    private fun packageOf(dex: ByteArray, start: Int): String? {
        if (dex[start] != 'L'.code.toByte()) return null
        var lastSlash = -1
        var p = start + 1
        while (p < dex.size) {
            val b = dex[p]
            if (b == ';'.code.toByte() || b == 0.toByte()) break
            if (b == '/'.code.toByte()) lastSlash = p
            p++
        }
        if (lastSlash < 0) return null
        return String(dex, start + 1, lastSlash - start - 1, Charsets.UTF_8).replace('/', '.')
    }

    private fun startsWith(dex: ByteArray, start: Int, prefix: ByteArray): Boolean {
        if (start + prefix.size > dex.size) return false
        for (i in prefix.indices) if (dex[start + i] != prefix[i]) return false
        return true
    }

    private fun cString(dex: ByteArray, start: Int): String {
        var end = start
        val limit = minOf(dex.size, start + MAX_VERSION_STRING)
        while (end < limit && dex[end] != 0.toByte()) end++
        return String(dex, start, end - start, Charsets.UTF_8)
    }

    private fun u32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
}
