package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.junit.platformEngines
import org.gradle.api.GradleException
import java.io.File

internal const val VINTAGE_ENGINE = "junit-vintage"

private const val JUPITER_ENGINE = "junit-jupiter"

// The suite engine re-runs the classes the other engines found, so it stays opt-in.
private const val SUITE_ENGINE = "junit-platform-suite"

/**
 * The engines the child JVMs run: the `engines` setting, or when it is empty the ones the test runtime classpath
 * registers. An engine of unknown id is listed by class name, which no setting can select, so it is left out.
 */
internal fun MutKtTask.selectedEngines(): List<String> {
    engines.get().takeIf { it.isNotEmpty() }?.let { return it.toList() }
    val registered = platformEngines(testRuntimeClasspath.files.map(File::toPath))
    val known = registered.filter { '.' !in it && it != SUITE_ENGINE }
    return known.sorted().ifEmpty { enginesWithoutKnownId(registered) }
}

// Vintage for an Android classpath with JUnit 4 and no engine; otherwise fails with the setting or artifact to add.
private fun MutKtTask.enginesWithoutKnownId(registered: List<String>): List<String> {
    val jars = testRuntimeClasspath.files.map(File::getName)
    // AGP's unit tests are JUnit 4 with no Platform engine unless the build adds one, so MutKt supplies it unasked.
    if (this is MutKtAndroidTask && registered.isEmpty() && onlyJUnit4(jars)) return listOf(VINTAGE_ENGINE)
    val unnamed = registered.filter { '.' in it }
    throw GradleException(
        when {
            unnamed.isNotEmpty() ->
                "The test runtime classpath registers only JUnit Platform engines MutKt has no id for (" +
                    "${unnamed.joinToString()}): set engines to their ids"
            SUITE_ENGINE in registered ->
                "The test runtime classpath registers only $SUITE_ENGINE, which runs only when engines names it: " +
                    "set engines = setOf(\"$SUITE_ENGINE\"), or add the engine your tests use to testRuntimeOnly"
            else -> noEngineMessage(jars)
        },
    )
}

private fun noEngineMessage(jars: List<String>): String {
    val found = "The test runtime classpath registers no JUnit Platform engine"
    return when {
        hasJupiterApi(jars) ->
            "$found but has junit-jupiter-api: add testRuntimeOnly(\"org.junit.jupiter:junit-jupiter-engine\") at " +
                "the version of junit-jupiter-api"
        hasJUnit4(jars) ->
            "$found but has JUnit 4: set engines = setOf(\"junit-vintage\"), which MutKt supplies"
        else -> "$found: add the engine your tests use to testRuntimeOnly"
    }
}

private val JUNIT4_JAR = Regex("^junit-\\d")

private fun hasJUnit4(jars: List<String>) = jars.any { JUNIT4_JAR.containsMatchIn(it) }

private fun hasJupiterApi(jars: List<String>) = jars.any { it.startsWith("junit-jupiter-api") }

private fun onlyJUnit4(jars: List<String>) = hasJUnit4(jars) && !hasJupiterApi(jars)

/**
 * A warning when [selected] (the detected engines) leaves out Jupiter though [shapes] has Jupiter tests, outside the
 * classes the globs and [leftOut] exclude, and its API is on the test runtime classpath: they would run nowhere. Null
 * when `engines` is set, which is a deliberate choice.
 */
internal fun MutKtTask.jupiterWithoutEngineWarning(
    shapes: TestClassShapes,
    selected: List<String>,
    leftOut: Set<String>,
): String? {
    val missed =
        engines.get().isEmpty() &&
            JUPITER_ENGINE !in selected &&
            selectedTestClasses(shapes.jupiter, leftOut).isNotEmpty() &&
            hasJupiterApi(testRuntimeClasspath.files.map(File::getName))
    return (
        "MutKt runs no Jupiter test: the test runtime classpath has junit-jupiter-api but registers only " +
            "${selected.joinToString()}; add testRuntimeOnly(\"org.junit.jupiter:junit-jupiter-engine\") at the " +
            "version of junit-jupiter-api"
    ).takeIf { missed }
}

// Without this the baseline fork exits with JUnit's "No TestEngine ID matched" and nothing names the setting.
internal fun MutKtTask.checkEnginesRegistered() {
    // Detection fails when there is nothing to select.
    if (engines.get().isEmpty()) selectedEngines() else checkExplicitEngines()
}

private fun MutKtTask.checkExplicitEngines() {
    val registered = platformEngines(testRuntimeClasspath.files.map(File::toPath))
    // An engine of unknown id is listed by class name, so ids cannot be compared; MutKt supplies the vintage engine.
    if (registered.any { '.' in it }) return
    val absent = (engines.get() - VINTAGE_ENGINE).sorted().filterNot { it in registered }
    if (absent.isEmpty()) return
    val found =
        when {
            registered.isEmpty() -> "registers no JUnit Platform engine"
            else -> "registers only ${registered.joinToString()}"
        }
    // Removing the engine would leave `engines` empty, which fails too when JUnit 4 is all the classpath has.
    val vintageUnused = VINTAGE_ENGINE !in engines.get() && VINTAGE_ENGINE !in registered
    val fix =
        when {
            vintageUnused && hasJUnit4(testRuntimeClasspath.files.map(File::getName)) ->
                " and has JUnit 4: add the engine, or replace it with \"$VINTAGE_ENGINE\", which MutKt supplies"
            else -> ": remove it or add the engine"
        }
    throw GradleException("engines contains ${absent.joinToString()}, but the test runtime classpath $found$fix")
}
