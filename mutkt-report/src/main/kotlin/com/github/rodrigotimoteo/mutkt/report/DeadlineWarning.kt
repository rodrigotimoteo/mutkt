package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import java.util.Locale
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val MILLIS_PER_SECOND = 1000L

/** The warning for a run whose per-mutant deadline [cap] cut, naming the `timeoutMs` that would not cut it. */
public fun deadlineWarning(cap: DeadlineCap): String {
    val bound = seconds(cap.timeout)
    val cut = if (cap.isDefault) "$bound, the most a default timeoutMs allows" else "timeoutMs ($bound)"
    return "Per-mutant deadline capped at $cut; the tests took ${seconds(cap.baseline)}, " +
        "so slow mutants may end in TIMEOUT: set timeoutMs to at least ${suggestedTimeoutMs(cap)}"
}

/** Why a run fails when its [cap] leaves every mutant unrun: the tests take longer than the bound. */
public fun cappedFailure(cap: DeadlineCap): String {
    val bound = if (cap.isDefault) "The most a default timeoutMs allows" else "timeoutMs"
    return "$bound (${seconds(cap.timeout)}) is shorter than the tests (about ${seconds(cap.baseline)}), " +
        "so no mutant ran: set timeoutMs to at least ${suggestedTimeoutMs(cap)}, see the report"
}

// Rounded up to whole seconds so the suggestion is readable and still covers the deadline the baseline asked for.
internal fun suggestedTimeoutMs(cap: DeadlineCap): Long = ceil(cap.needed / 1.seconds).toLong() * MILLIS_PER_SECOND

private fun seconds(duration: Duration): String = String.format(Locale.ROOT, "%.1fs", duration / 1.seconds)
