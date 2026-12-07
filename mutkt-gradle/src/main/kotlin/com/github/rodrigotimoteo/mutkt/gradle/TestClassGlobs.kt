package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.Glob

/** The task's includeTests and excludeTests. */
internal fun MutKtTask.testClassGlobs(): ClassFilters =
    ClassFilters(includeTests.get().map(::Glob), excludeTests.get().map(::Glob))

/** The [classes] that neither [leftOut] nor the test class globs leave out. */
internal fun MutKtTask.selectedTestClasses(
    classes: Set<String>,
    leftOut: Set<String>,
): List<String> {
    val globs = testClassGlobs()
    return classes.filter { it !in leftOut && globs.acceptsClass(it) }
}

/** How many of the test classes in [shapes] the test class globs leave out. */
internal fun MutKtTask.excludedTestClasses(shapes: TestClassShapes): Int = shapes.excludedBy(testClassGlobs())
