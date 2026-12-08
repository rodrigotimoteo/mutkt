package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind

private const val MAX_REASON = 4096

// Stack frames, and the count of the frames a trace shares with the one before.
private val FRAME = Regex("at .*|\\.\\.\\. \\d+ more")

/** A test class failed discovery: [kill] on a mutant run, thrown on the original classes. */
internal class TestDiscoveryFailed(
    private val testClass: String,
    cause: Throwable,
) : RuntimeException(capped("Discovering $testClass failed: ${causes(cause)}"), cause) {
    fun kill(): Outcome.Killed =
        Outcome.Killed(testClass, KillKind.EXCEPTION, test = TestId(testClass), discoveryFailure = message)
}

// A DiscoveryIssueException's message holds stack traces, whose frames would bury the later issues.
private fun causes(cause: Throwable): String =
    generateSequence(cause) { it.cause }
        .take(MAX_DISCOVERY_CAUSES)
        .joinToString(" caused by ") { it.toString() }
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !FRAME.matches(it) }
        .joinToString(" ")

// The ellipsis marks a cut.
private fun capped(reason: String): String =
    if (reason.length <= MAX_REASON) reason else reason.take(MAX_REASON - 1) + "…"
