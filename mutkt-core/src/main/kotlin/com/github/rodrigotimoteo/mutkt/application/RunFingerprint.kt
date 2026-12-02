package com.github.rodrigotimoteo.mutkt.application

import kotlin.time.Duration

/**
 * Everything outside the main and test classes that can change a result, so any change drops the whole history.
 * [classpath] (the test runtime entries that are not class directories) and [helperTestClasses] (test classes that
 * are not run as tests) map names to content digests; [classpath] stays in classpath order, which can pick a class.
 * [threads] is the resolved number of parallel runs: their load decides whether a slow mutant ends in TIMEOUT.
 * [java] names the runtime's vendor and full version (java.vendor + java.runtime.version), not just the major.
 * [includeTests] and [excludeTests] are the test class globs, [testNameFilter] the Test task's filter, and
 * [testClassIncludes] and [testClassExcludes] its class-file patterns, [logFunctions] the extra loggers whose sites are
 * skipped (they move the ordinals of the sites that stay).
 */
public data class RunFingerprint(
    val pluginVersion: String,
    val operators: Set<String>,
    val engines: Set<String>,
    val includeTags: Set<String>,
    val excludeTags: Set<String>,
    val timeout: Duration,
    val threads: Int,
    val jvmArgs: List<String>,
    val java: String,
    val workingDir: String,
    val classpath: Map<String, String>,
    val helperTestClasses: Map<String, String>,
    val includeTests: Set<String>,
    val excludeTests: Set<String>,
    val testNameFilter: TestNameFilter = TestNameFilter(),
    val testClassIncludes: Set<String> = emptySet(),
    val testClassExcludes: Set<String> = emptySet(),
    val logFunctions: Set<String> = emptySet(),
) {
    /** The digest stored as the history's fingerprint. */
    public fun digest(): String =
        sha256(
            listOf(pluginVersion) + operators.sorted().counted() + engines.sorted().counted() +
                includeTags.sorted().counted() + excludeTags.sorted().counted() +
                timeout.inWholeMilliseconds.toString() + threads.toString() + jvmArgs.counted() + java + workingDir +
                classpath.parts() + helperTestClasses.toSortedMap().parts() + includeTests.sorted().counted() +
                excludeTests.sorted().counted() + testNameFilter.includes.sorted().counted() +
                testNameFilter.excludes.sorted().counted() + testClassIncludes.sorted().counted() +
                testClassExcludes.sorted().counted() + logFunctions.sorted().counted(),
        )
}
