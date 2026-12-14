package dev.techstack.core

/** Plain-text summary of a scan, for the share sheet. */
fun FullResult.toReport(title: String): String = buildString {
    appendLine(title)
    appendLine()
    appendLine("Framework")
    frameworks.forEach { f ->
        append("  • ").append(f.name)
        f.version?.let { append(" (").append(it).append(')') }
        f.details?.let { append(" — ").append(it) }
        appendLine()
    }
    if (libraries.isNotEmpty()) {
        appendLine()
        appendLine("Libraries (${libraries.size})")
        libraries.groupBy { it.category }.forEach { (category, libs) ->
            appendLine("  $category")
            libs.forEach { l -> appendLine("    • ${l.name}${l.version?.let { " $it" } ?: ""}") }
        }
    }
    if (flutterPackages.isNotEmpty()) {
        appendLine()
        appendLine("Dart packages (${flutterPackages.size})" + if (flutterPackagesFromNotices) ", from the license notices" else "")
        appendLine("  " + flutterPackages.joinToString(", "))
    }
    if (artifacts.isNotEmpty()) {
        appendLine()
        appendLine("Artifact versions (${artifacts.size})")
        artifacts.forEach { appendLine("  ${it.coordinate} ${it.version}") }
    }
    if (nativeLibs.isNotEmpty()) {
        appendLine()
        appendLine("Native libraries, $nativeAbi (${nativeLibs.size})")
        appendLine("  " + nativeLibs.joinToString(", "))
    }
}.trimEnd()
