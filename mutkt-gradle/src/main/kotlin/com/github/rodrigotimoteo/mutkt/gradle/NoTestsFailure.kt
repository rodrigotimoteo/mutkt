package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.Glob
import com.github.rodrigotimoteo.mutkt.application.NoTestsRanException
import com.github.rodrigotimoteo.mutkt.junit.platformEngines
import org.gradle.api.GradleException
import java.io.File

// Test classes that run no test would score every mutant NO_COVERAGE; the cause is a setting, so name it.
// [leftOut] is what the Test task's class-file patterns leave out.
internal fun MutKtTask.noTestsFailure(
    e: NoTestsRanException,
    shapes: TestClassShapes,
    leftOut: Set<String>,
): GradleException {
    val globs = ClassFilters(includeTests.get().map(::Glob), excludeTests.get().map(::Glob))
    val classes = shapes.runnable
    // Each setting narrows what the previous ones left; the one that leaves nothing is the cause.
    val byGlobs = classes.filter(globs::acceptsClass)
    val byPatterns = byGlobs.filter { it !in leftOut }
    val byFilter = byPatterns.filter(testNameFilter()::mayIncludeClass)
    val cause =
        when {
            byGlobs.isEmpty() -> globsCause(classes.size)
            byPatterns.isEmpty() -> patternsCause(classes.size)
            byFilter.isEmpty() -> filterCause(classes.size)
            else -> enginesCause()
        }
    return GradleException("${e.message}: $cause", e)
}

private fun MutKtTask.globsCause(classes: Int): String {
    val set = setting("includeTests", includeTests.get()) + setting("excludeTests", excludeTests.get())
    return "the test class globs leave out every test class ($classes compiled; ${set.joinToString("; ")})"
}

private fun MutKtTask.patternsCause(classes: Int): String {
    val set = setting("includes", testClassIncludes.get()) + setting("excludes", testClassExcludes.get())
    return "the Test task's include and exclude patterns leave out every test class " +
        "($classes compiled; ${set.joinToString("; ")})"
}

private fun MutKtTask.filterCause(classes: Int): String {
    val set =
        setting("includeTestsMatching", testIncludePatterns.get()) +
            setting("excludeTestsMatching", testExcludePatterns.get())
    return "the Test task's filter leaves out every test class ($classes compiled; ${set.joinToString("; ")})"
}

private fun MutKtTask.enginesCause(): String {
    val found = platformEngines(testRuntimeClasspath.files.map(File::toPath))
    val registered =
        if (found.isEmpty()) {
            "registers no JUnit Platform engine"
        } else {
            "registers the JUnit Platform engines ${found.joinToString()}"
        }
    val tags = setting("includeTags", includeTags.get()) + setting("excludeTags", excludeTags.get())
    val tagNote = if (tags.isEmpty()) "" else "; ${tags.joinToString(" and ")} can also leave out every test"
    return "the engines setting runs ${engines.get().sorted().joinToString()}, which found no test; the test " +
        "runtime classpath $registered: set engines to the ids of the engines your tests use$tagNote"
}

private fun setting(
    name: String,
    values: Collection<String>,
): List<String> = if (values.isEmpty()) emptyList() else listOf("$name = $values")
