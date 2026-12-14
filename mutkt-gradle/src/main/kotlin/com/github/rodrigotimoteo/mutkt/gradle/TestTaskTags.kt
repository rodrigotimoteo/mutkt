package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions

// Both sides select by tag expression, so a test must match one of each: every pair becomes "(a) & (b)".
internal fun narrowTags(
    mutkt: Set<String>,
    test: Set<String>,
): Set<String> =
    when {
        mutkt.isEmpty() -> test
        test.isEmpty() -> mutkt
        else -> mutkt.flatMap { a -> test.map { b -> "($a) & ($b)" } }.toSet()
    }

/** The tags the Test task's `useJUnitPlatform { }` sets; none for JUnit 4 (`useJUnit()`). */
internal fun Test.platformTags(tags: (JUnitPlatformOptions) -> Set<String>): Set<String> =
    (options as? JUnitPlatformOptions)?.let(tags).orEmpty()
