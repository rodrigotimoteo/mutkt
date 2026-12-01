package com.github.rodrigotimoteo.mutkt.junit.fork

import com.github.rodrigotimoteo.mutkt.application.TestNameFilter
import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.junit.ForkSettings
import java.nio.file.Files
import java.nio.file.Path

// Parsed from a key=value file (repeatable keys) because the classpath can exceed the OS command-line limit.
internal data class ForkStartup(
    val projectClassDir: Path,
    val testClassDir: Path,
    val classpath: List<Path>,
    val engines: List<String>,
    val includeTags: List<String> = emptyList(),
    val excludeTags: List<String> = emptyList(),
    val codeSources: Map<String, Path> = emptyMap(),
    val includeTests: List<String> = emptyList(),
    val excludeTests: List<String> = emptyList(),
    val testNameFilter: TestNameFilter = TestNameFilter(),
    val token: String = "",
) {
    companion object {
        fun parse(file: Path): ForkStartup {
            val entries =
                Files
                    .readAllLines(file)
                    .filter { it.isNotBlank() }
                    .map { line ->
                        require('=' in line) { "Malformed startup line: $line" }
                        line.substringBefore('=') to line.substringAfter('=')
                    }.groupBy({ it.first }, { it.second })
            val unknown = entries.keys - KEYS
            require(unknown.isEmpty()) { "Unknown startup keys: $unknown" }
            val engines = entries["engine"].orEmpty()
            require(engines.isNotEmpty()) { "Startup file needs at least one engine" }
            return ForkStartup(
                Path.of(entries.single("projectClassDir")),
                Path.of(entries.single("testClassDir")),
                entries["classpath"].orEmpty().map(Path::of),
                engines,
                entries["includeTag"].orEmpty(),
                entries["excludeTag"].orEmpty(),
                // A binary name has no '=', so the first one ends it and the path may hold more.
                entries["codeSource"].orEmpty().associate { entry ->
                    entry.substringBefore('=') to Path.of(entry.substringAfter('='))
                },
                entries["includeTest"].orEmpty(),
                entries["excludeTest"].orEmpty(),
                TestNameFilter(entries["includeTestPattern"].orEmpty(), entries["excludeTestPattern"].orEmpty()),
                entries.single("token"),
            )
        }

        private val KEYS =
            setOf(
                "projectClassDir",
                "testClassDir",
                "classpath",
                "engine",
                "includeTag",
                "excludeTag",
                "codeSource",
                "includeTest",
                "excludeTest",
                "includeTestPattern",
                "excludeTestPattern",
                "token",
            )

        private fun Map<String, List<String>>.single(key: String): String =
            requireNotNull(this[key]?.singleOrNull()) { "Startup file needs exactly one $key" }
    }
}

/**
 * The startup file's lines for [settings], the project's [classpath] and the children's [token], in the format
 * [ForkStartup.parse] reads.
 */
internal fun startupLines(
    settings: ForkSettings,
    classpath: List<Path>,
    token: String,
): List<String> =
    listOf("projectClassDir=${settings.projectClassDir}", "testClassDir=${settings.testClassDir}") +
        classpath.map { "classpath=$it" } +
        settings.engines.map { "engine=$it" } +
        settings.includeTags.map { "includeTag=$it" } +
        settings.excludeTags.map { "excludeTag=$it" } +
        settings.codeSources.map { (name, location) -> "codeSource=$name=$location" } +
        settings.includeTests.map { "includeTest=$it" } +
        settings.excludeTests.map { "excludeTest=$it" } +
        settings.testNameFilter.includes.map { "includeTestPattern=$it" } +
        settings.testNameFilter.excludes.map { "excludeTestPattern=$it" } +
        "token=$token"

/** The tests' loader classpath: each class directory stands where [classpath] has it, first when it has not. */
internal fun loaderClasspath(
    projectClassDir: Path,
    testClassDir: Path,
    classpath: List<Path>,
): List<Path> = listOf(projectClassDir, testClassDir).filterNot { it in classpath } + classpath

/** Writes [classes] as class files under [root], the layout [readClassFiles] reads; returns [root]. */
internal fun writeClassFiles(
    root: Path,
    classes: List<ClassFile>,
): Path {
    classes.forEach {
        val file = root.resolve(it.name.replace('.', '/') + ".class")
        Files.createDirectories(file.parent)
        Files.write(file, it.bytes)
    }
    return root
}

internal fun readClassFiles(root: Path): List<ClassFile> =
    Files.walk(root).use { paths ->
        paths
            .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".class") }
            .map {
                ClassFile(
                    root.relativize(it).joinToString(".") { part -> part.toString() }.removeSuffix(".class"),
                    Files.readAllBytes(it),
                )
            }.toList()
    }
