package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.sourceFileOf
import java.nio.file.Files
import java.nio.file.Path

// The default excludedClasses entry; it matches no class name, so a list that drops it mutates generated classes.
internal const val GENERATED_SOURCES: String = "<generated>"

private const val INLINED = "\$\$inlined\$"

// Classes compiled from sources the module does not hold: under a generated root, or with a SourceFile that names no
// main file (Koin's classes). A same-named main file exempts a class. An inline object follows its caller's class.
internal fun generatedClasses(
    classes: List<ClassFile>,
    generatedRoots: List<Path>,
    mainSources: List<Path>,
): Set<String> {
    val generated = filesByName(generatedRoots)
    // Any same-named main file exempts the class, even one no lookup could pick: when unsure, mutate.
    val main = filesByName(mainSources).keys
    val (inlined, own) = classes.partition { INLINED in it.name }
    val names =
        own
            .filter { cls ->
                val file = sourceFileOf(cls.bytes) ?: return@filter false
                val directory = cls.name.substringBeforeLast('.', "").replace('.', '/')
                val relative = if (directory.isEmpty()) file else "$directory/$file"
                val underGenerated = generated[file].orEmpty().any { it == relative || it.endsWith("/$relative") }
                // Without a single source file there is nothing to compare with, so no class counts as sourceless.
                // Java sources may live in directories the module does not list (KMP `src/jvmMain/java`).
                val sourceless = main.isNotEmpty() && file.endsWith(".kt") && file !in generated
                file !in main && (underGenerated || sourceless)
            }.mapTo(mutableSetOf()) { it.name }
    return names + inlined.map { it.name }.filter { it.substringBefore(INLINED).substringBefore('$') in names }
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
