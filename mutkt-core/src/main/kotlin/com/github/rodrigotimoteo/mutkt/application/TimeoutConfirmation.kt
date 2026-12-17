package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.TestExecutor
import com.github.rodrigotimoteo.mutkt.application.port.TimedOutcome
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import kotlin.time.Duration

/**
 * Reruns a timed-out mutant once, isolated, with the same tests and twice its deadline, at most [limit]. A run cut by
 * machine load or a tight deadline then ends; an endless loop times out again. A rerun that cannot run throws, so the
 * mutant is an ERROR rather than a detection nothing confirmed.
 */
internal class TimeoutConfirmation(
    private val executor: TestExecutor,
    private val limit: Duration,
) {
    fun rerun(
        mutant: Mutant,
        bytes: ByteArray,
        selection: Selection,
    ): TimedOutcome = executor.runTimed(mutant, bytes, deadline(selection), selection.tests, isolated = true)

    fun reason(selection: Selection): String = selection.timeoutReason(deadline(selection))

    private fun deadline(selection: Selection): Duration = minOf(limit, selection.deadline * RERUN_FACTOR)
}

private const val RERUN_FACTOR = 2
