package dev.techstack.core

import java.util.NavigableSet

/**
 * Matches zip entry paths against simple glob patterns.
 *
 * - `*` matches any run of characters except `/`
 * - `**` matches anything, including `/`
 * - a pattern ending in `/` matches any entry under that folder
 */
class Glob(val pattern: String) {
    private val regex: Regex = buildString {
        append('^')
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '*' && pattern.getOrNull(i + 1) == '*' -> { append(".*"); i++ }
                c == '*' -> append("[^/]*")
                c == '?' -> append("[^/]")
                else -> append(Regex.escape(c.toString()))
            }
            i++
        }
        if (pattern.endsWith("/")) append(".*")
        append('$')
    }.toRegex()

    /** The part before the first wildcard: every match starts with it. */
    private val literalPrefix: String = pattern.takeWhile { it != '*' && it != '?' }

    fun matches(path: String): Boolean = regex.matches(path)

    /** First entry that matches, or null. Only entries sharing the literal prefix are tested. */
    fun firstMatch(paths: NavigableSet<String>): String? =
        paths.subSet(literalPrefix, true, literalPrefix + '￿', false).firstOrNull(::matches)
}
