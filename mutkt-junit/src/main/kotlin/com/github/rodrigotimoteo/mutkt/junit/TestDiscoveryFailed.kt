package com.github.rodrigotimoteo.mutkt.junit

/** A test class failed discovery; the mutant it ran against is ERROR, with every cause in its detail. */
internal class TestDiscoveryFailed(
    testClass: String,
    cause: Throwable,
) : RuntimeException("Discovering $testClass failed: ${causes(cause)}", cause)

private fun causes(cause: Throwable): String =
    generateSequence(cause) { it.cause }.joinToString(" caused by ") { it.toString() }.lines().joinToString(" ")
