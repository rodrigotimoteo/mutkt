package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.sourceFileOf
import java.nio.file.Files
import java.nio.file.Path

// The default excludedClasses entry; it matches no class name, so a list that drops it mutates generated classes.
internal const val GENERATED_SOURCES: String = "<generated>"

private const val INLINED = "\$\$inlined\$"

private const val NAMED_IN_WARNING = 10

// Classes compiled from sources the module does not hold: under a generated root, or with a SourceFile that names no
// main file (Koin's classes). A same-named main file exempts a class. An inline object follows its caller's class.
// The second kind is warned about by name: a source directory the build does not list would hide the user's own code.
internal fun generatedClasses(
    classes: List<ClassFile>,
    generatedRoots: List<Path>,
    mainSources: List<Path>,
    warn: (String) -> Unit = {},
): Set<String> {
    val generated = filesByName(generatedRoots)
    // Any same-named main file exempts the class, even one no lookup could pick: when unsure, mutate.
    val main = filesByName(mainSources).keys
    val (inlined, own) = classes.partition { INLINED in it.name }
    val absent = own.mapNotNull { cls -> sourceFileOf(cls.bytes)?.takeIf { it !in main }?.let { cls.name to it } }
    val underGenerated =
        absent.filter { (name, file) -> isUnder(generated, name, file) }.mapTo(mutableSetOf()) { it.first }
    // Without a single source file there is nothing to compare with, so no class counts as sourceless.
    // Java sources may live in directories the module does not list (KMP `src/jvmMain/java`).
    val sourceless =
        absent
            .filter { (_, file) -> main.isNotEmpty() && file.endsWith(".kt") && file !in generated }
            .mapTo(mutableSetOf()) { it.first }

    fun withInlined(names: Set<String>) =
        names + inlined.map { it.name }.filter { it.substringBefore(INLINED).substringBefore('$') in names }
    if (sourceless.isNotEmpty()) warn(sourcelessWarning(withInlined(sourceless)))
    return withInlined(underGenerated + sourceless)
}

private fun sourcelessWarning(names: Set<String>) =
    "MutKt skips ${names.size} classes whose Kotlin source file is in no source directory of the module: " +
        names.sorted().joinToString(limit = NAMED_IN_WARNING, truncated = "and ${names.size - NAMED_IN_WARNING} more")

private fun isUnder(
    generated: Map<String, List<String>>,
    className: String,
    file: String,
): Boolean {
    val directory = className.substringBeforeLast('.', "").replace('.', '/')
    val relative = if (directory.isEmpty()) file else "$directory/$file"
    return generated[file].orEmpty().any { it == relative || it.endsWith("/$relative") }
}

// Paths relative to their root, by file name. Generators write each file into its package directory under an output
// root of their own (`ksp/<variant>/kotlin`, `source/kapt/<variant>`, `antlr/main`), so a path that ends with that
// directory matches.
private fun filesByName(roots: List<Path>): Map<String, List<String>> =
    roots
        .filter(Files::isDirectory)
        .flatMap { root ->
            Files.walk(root).use { paths ->
                paths
                    .filter(Files::isRegularFile)
                    .map { root.relativize(it).joinToString("/") }
                    .toList()
            }
        }.groupBy { it.substringAfterLast('/') }
