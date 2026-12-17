package com.github.rodrigotimoteo.mutkt.application.port

import kotlin.time.Duration

/**
 * Where a run in a forked test JVM spent time besides its tests: [childStart] until the JVM was ready (zero for a
 * reused one), [loader] building the run's class loader, [discovery] creating the launcher and discovering the tests
 * before the first one started, [execute] from the first test starting to the last finishing.
 */
public data class RunSteps(
    val childStart: Duration = Duration.ZERO,
    val loader: Duration = Duration.ZERO,
    val discovery: Duration = Duration.ZERO,
    val execute: Duration = Duration.ZERO,
) {
    public operator fun plus(other: RunSteps): RunSteps =
        RunSteps(
            childStart + other.childStart,
            loader + other.loader,
            discovery + other.discovery,
            execute + other.execute,
        )

    public companion object {
        public val NONE: RunSteps = RunSteps()
    }
}
