package dev.techstack.core

import java.io.InputStream

/** Like the `strings` tool: finds runs of printable ASCII in a binary such as a .so file. */
internal object NativeStrings {
    /**
     * Calls [onString] for each run of printable ASCII at least [minLength] long.
     * A run longer than [maxLength] is passed in chunks that overlap by [OVERLAP] characters,
     * so a pattern shorter than that is never split. Scanning stops when [onString] returns false.
     */
    fun scan(input: InputStream, minLength: Int = 6, maxLength: Int = 4096, onString: (String) -> Boolean) {
        val buf = ByteArray(64 * 1024)
        val run = StringBuilder()
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            for (i in 0 until n) {
                val b = buf[i].toInt() and 0xFF
                if (b in 0x20..0x7E) {
                    run.append(b.toChar())
                    if (run.length >= maxLength) {
                        if (!onString(run.toString())) return
                        run.delete(0, run.length - OVERLAP)
                    }
                } else {
                    if (run.length >= minLength && !onString(run.toString())) return
                    run.setLength(0)
                }
            }
        }
        if (run.length >= minLength) onString(run.toString())
    }

    private const val OVERLAP = 256
}
