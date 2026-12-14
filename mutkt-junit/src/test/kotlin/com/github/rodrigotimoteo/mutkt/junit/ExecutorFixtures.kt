package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.time.Duration.Companion.seconds

internal val deadline = 10.seconds

internal const val CALC = "class Calc { fun add(a: Int, b: Int) = a + b }"
internal const val CALC_MUTANT = "class Calc { fun add(a: Int, b: Int) = a - b }"

// A test class that fails on this host, as a screenshot test outside its container does.
internal const val SCREENSHOT_TEST = "class ScreenshotTest { @Test fun renders() { fail<Unit>(\"host only\") } }"

// Jupiter cannot instantiate an abstract display name generator, so discovering CalcTest fails.
internal const val BROKEN_DISCOVERY_TEST =
    "abstract class Broken(x: Int) : org.junit.jupiter.api.DisplayNameGenerator\n" +
        "@DisplayNameGeneration(Broken::class) class CalcTest " +
        "{ @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }"

private val operator = OperatorId("math")

internal fun mutantOf(className: String = "Calc") =
    Mutant(MutantId(operator, className, "add", "(II)I", 0), operator, className, "add", "(II)I", 1, "d")

// The test runtime classpath minus class directories, as the Gradle task will pass it.
internal fun runtimeJars(): List<Path> =
    System
        .getProperty("java.class.path")
        .split(File.pathSeparator)
        .map(Paths::get)
        .filter(Files::isRegularFile)

internal fun mutantBytes(
    source: String = CALC_MUTANT,
    name: String = "Calc",
) = compileKotlin(source)[name] ?: error("No class $name")

/** Compiles [source] with Jupiter visible and splits the output: classes named in [production] versus tests. */
internal fun splitClasses(
    source: String,
    production: Set<String> = setOf("Calc"),
): Pair<List<ClassFile>, List<ClassFile>> =
    compileKotlin(source, inheritClassPath = true)
        .map { ClassFile(it.key, it.value) }
        .partition { it.name in production }

// A JIT compile task holds the class loaders of the types it profiled until it ends, so a reused child may read dirty
// (see EarlierLoaders) for no earlier run's fault; a test that needs a reused child to read clean runs without the JIT.
internal val INTERPRETED = listOf("-Xint")

/** Settings for a child JVM that runs [test] (Kotlin source after [calc]) from class directories under [dir]. */
internal fun forkSettingsFor(
    dir: Path,
    test: String,
    classpath: List<Path> = runtimeJars(),
    parallelism: Int = 1,
    calc: String = CALC,
): ForkSettings {
    val (project, tests) = splitClasses("$IMPORTS$calc\n$test")
    return ForkSettings(
        Path.of(System.getProperty("java.home"), "bin", "java"),
        emptyList(),
        emptyMap(),
        null,
        writeClasses(dir.resolve("main"), project),
        writeClasses(dir.resolve("test"), tests),
        classpath,
        parallelism,
        derivedEngineClasspath(),
    )
}

// MutKt's code with the Launcher API, its engine, commons and opentest4j and the vintage engine, all from this test
// JVM's classpath, as the plugin passes its bundled copies.
internal fun derivedEngineClasspath(): List<Path> =
    (mutktClasspath() + (platformClassNames + VINTAGE_ENGINE_CLASS).map(::codeSourceOf)).distinct()

internal fun executorFor(
    source: String,
    production: Set<String> = setOf("Calc"),
): JUnitTestExecutor {
    val (project, tests) = splitClasses(source, production)
    return JUnitTestExecutor(project, tests, runtimeJars())
}

internal const val IMPORTS =
    "import org.junit.jupiter.api.*\nimport org.junit.jupiter.api.Assertions.*\n"

// Compares only the killing test: the cause is asserted where it is the point of the test.
internal fun assertKilledBy(
    by: String,
    outcome: Outcome,
) = assertEquals(by, (outcome as? Outcome.Killed)?.by, "$outcome")

// Lists compare without the cause, which is asserted where it is the point of the test.
internal fun Outcome.withoutCause(): Outcome = if (this is Outcome.Killed) copy(cause = null) else this
