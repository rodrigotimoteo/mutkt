package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup

/** The report key of a class's source file, given its class name and `SourceFile`. */
internal typealias ReportKeys = (String, String?) -> String

// The directory of a Kotlin file need not match its package, so a file that is found is named by where it is. Looked
// up once for each class and source file, since a report asks for every mutant.
internal fun reportKeys(sources: SourceLookup): ReportKeys {
    val known = HashMap<Pair<String, String?>, String>()
    return { className, sourceFile ->
        known.getOrPut(className to sourceFile) {
            sources.relativePath(className, sourceFile) ?: filePath(className, sourceFile)
        }
    }
}

// A class without a SourceFile attribute has no file to show; its path is the class name so it still gets an entry.
internal fun filePath(
    className: String,
    sourceFile: String?,
): String {
    val directory = className.substringBeforeLast('.', "").replace('.', '/')
    return sourceFile?.let { if (directory.isEmpty()) it else "$directory/$it" } ?: className.replace('.', '/')
}
