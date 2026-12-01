package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.TestNameFilter
import java.nio.file.Path
import java.nio.file.Paths

/**
 * How [ForkedTestExecutor] launches its child JVMs.
 * [environment] is added to the parent's; [jvmArgs] carry heap, `-D` properties and the like;
 * [classpath] is the project's test runtime classpath in its order, without the class roots [projectClassDir] and
 * [testClassDir] replace; each of the two is searched where [classpath] has it, or first when it is not on it.
 * [engineClasspath] is the child's own classpath: [mutktClasspath], the JUnit Platform and the vintage engine; its
 * Platform jars are replaced by the project's own when [classpath] has the launcher.
 * [engines] are JUnit Platform engine ids (`junit-jupiter`, `junit-vintage`); `junit-vintage` moves the vintage
 * engine of [engineClasspath] to [classpath] when it has none. [includeTags] and [excludeTags] are
 * JUnit tag expressions, applied to every run (no include tags means all tests); [includeTests] and [excludeTests] are
 * test class globs (Glob), applied the same way, and so is [testNameFilter], the Test task's filter.
 * A child gets [prepareMillis] to load and link classes and discover all test classes (their plans are held
 * until the run ends); silence for longer fails the run
 * (not a timeout, so it earns no detection credit). Once it reports the start, a reply is awaited for the
 * mutant's deadline plus [graceMillis].
 * [codeSources] maps a class's binary name to the directory or jar it was built into, reported as its code source in
 * place of [projectClassDir] or [testClassDir].
 */
public data class ForkSettings(
    val javaExecutable: Path,
    val jvmArgs: List<String>,
    val environment: Map<String, String>,
    val workingDir: Path?,
    val projectClassDir: Path,
    val testClassDir: Path,
    val classpath: List<Path>,
    val parallelism: Int,
    val engineClasspath: List<Path>,
    val graceMillis: Long = DEFAULT_GRACE_MILLIS,
    val prepareMillis: Long = DEFAULT_PREPARE_MILLIS,
    val engines: List<String> = listOf(JUPITER_ENGINE),
    val includeTags: List<String> = emptyList(),
    val excludeTags: List<String> = emptyList(),
    val codeSources: Map<String, Path> = emptyMap(),
    val includeTests: List<String> = emptyList(),
    val excludeTests: List<String> = emptyList(),
    val testNameFilter: TestNameFilter = TestNameFilter(),
) {
    init {
        require(parallelism >= 1) { "parallelism must be at least 1: $parallelism" }
        require(engines.isNotEmpty()) { "The 'engines' setting must not be empty" }
        require(includeTags.none(::hasLineBreak)) { "includeTags must not contain line breaks: $includeTags" }
        require(excludeTags.none(::hasLineBreak)) { "excludeTags must not contain line breaks: $excludeTags" }
        require(includeTests.none(::hasLineBreak)) { "includeTests must not contain line breaks: $includeTests" }
        require(excludeTests.none(::hasLineBreak)) { "excludeTests must not contain line breaks: $excludeTests" }
        // Checked here rather than in the child, where a bad glob would stop every run.
        require(includeTests.none(String::isBlank)) { "includeTests must not contain blank globs: $includeTests" }
        require(excludeTests.none(String::isBlank)) { "excludeTests must not contain blank globs: $excludeTests" }
        require((testNameFilter.includes + testNameFilter.excludes).none(::hasLineBreak)) {
            "The test filter patterns must not contain line breaks: $testNameFilter"
        }
        require(graceMillis >= 0) { "graceMillis must not be negative: $graceMillis" }
        require(prepareMillis > 0) { "prepareMillis must be positive: $prepareMillis" }
        require(jvmArgs.none { it.startsWith("-D$SYSTEM_LOADER=") }) {
            "The test JVM arguments set $SYSTEM_LOADER, but MutKt's test JVMs need their own system class loader; " +
                "remove -D$SYSTEM_LOADER from the test task to run MutKt"
        }
        val startupEntries = listOf(projectClassDir, testClassDir) + classpath + codeSources.keys + codeSources.values
        val broken = startupEntries.map(Any::toString).filter(::hasLineBreak)
        require(broken.isEmpty()) { "Startup file paths must not contain line breaks: $broken" }
    }

    // The generated one would print the environment's values, which may be secrets.
    override fun toString(): String =
        "ForkSettings(javaExecutable=$javaExecutable, workingDir=$workingDir, " +
            "environment=${environment.keys.sorted()} (values hidden), projectClassDir=$projectClassDir, " +
            "testClassDir=$testClassDir, classpath=$classpath, parallelism=$parallelism, engines=$engines)"

    private companion object {
        const val DEFAULT_GRACE_MILLIS: Long = 5000
        const val DEFAULT_PREPARE_MILLIS: Long = 60_000
    }
}

internal const val SYSTEM_LOADER = "java.system.class.loader"

// The startup file holds one entry per line.
private fun hasLineBreak(value: String) = '\n' in value || '\r' in value

// The child needs the fork entry point, the domain types and the Kotlin stdlib.
// Located through code sources so it works from jars (plugin) and from class directories (tests).
private val mutktClassNames =
    listOf(ForkedTestExecutor::class.java.name, "com.github.rodrigotimoteo.mutkt.domain.Mutant", "kotlin.Unit")

/** The jars or class directories of MutKt's own code a forked child needs, taken from where it was loaded. */
public fun mutktClasspath(): List<Path> = mutktClassNames.map(::codeSourceOf).distinct()

// Not initialized: the vintage engine's class must not need JUnit 4, which only the project has.
internal fun codeSourceOf(className: String): Path {
    val type = Class.forName(className, false, ForkSettings::class.java.classLoader)
    val location = checkNotNull(type.protectionDomain.codeSource?.location) { "No code source for $className" }
    return Paths.get(location.toURI())
}
