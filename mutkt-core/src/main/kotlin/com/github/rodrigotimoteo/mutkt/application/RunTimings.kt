package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.RunSteps
import com.github.rodrigotimoteo.mutkt.application.port.TimedOutcome
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * The parts of a run. Each follows the one before it, except [TO_FIRST_MUTANT], which is the time from the start of the
 * run to the first mutant result of any status (a mutant without coverage ends early, so it can be close to the end of
 * [BASELINE]) and overlaps the others, and [KILL_CONFIRMATION], which is the time the confirmation reruns ran alone,
 * left out of [MUTATION]. With more than one thread the wait for running mutants to finish before a confirmation
 * starts is counted in [MUTATION], so [KILL_CONFIRMATION] understates what confirmations cost.
 */
public enum class Phase { GENERATE, INSTRUMENT, BASELINE, TO_FIRST_MUTANT, MUTATION, KILL_CONFIRMATION }

/**
 * Test executions of a run: [baseline] runs, [mutants] runs (a timeout rerun included) and [confirmations] (kill
 * confirmations and reruns after a class was unloaded). Of the mutant runs, [runsWithKnownTestTime] are those that
 * survived (the only outcome where every selected test ran) and whose tests' baseline time is known: [mutantRunTime]
 * is the wall time of those runs and [selectedTestTime] the baseline time of the tests each selected, so their
 * difference over [runsWithKnownTestTime] is what a run costs beyond its tests, of which [steps] (summed over the same
 * runs) attributes the part an executor measures.
 */
public data class Executions(
    val baseline: Int,
    val mutants: Int,
    val confirmations: Int,
    val runsWithKnownTestTime: Int = 0,
    val mutantRunTime: Duration = Duration.ZERO,
    val selectedTestTime: Duration = Duration.ZERO,
    val steps: RunSteps = RunSteps.NONE,
)

/** How long each [Phase] took, in [Phase] order, and the test [executions]; writing the report is not a phase. */
public data class RunTimings(
    val phases: Map<Phase, Duration>,
    val executions: Executions,
)

/** Collects one run's [RunTimings]; the run counters are shared by the worker threads, the rest is not. */
internal class RunTally(
    private val clock: TimeSource,
) {
    private val start = clock.markNow()
    private val laps = mutableMapOf<Phase, Duration>()
    private var lapped = Duration.ZERO
    private var mutantRuns = 0
    private var confirmationRuns = 0
    private var knownRuns = 0
    private var runTime = Duration.ZERO
    private var testTime = Duration.ZERO
    private var stepTime = RunSteps.NONE
    private var confirming = Duration.ZERO
    var baselineRuns = 0

    fun end(phase: Phase) {
        val at = start.elapsedNow()
        laps[phase] = at - lapped
        lapped = at
    }

    fun firstResult() {
        if (Phase.TO_FIRST_MUTANT !in laps) laps[Phase.TO_FIRST_MUTANT] = start.elapsedNow()
    }

    // [testTime] is what the run's tests took in the baseline, null when that is unknown. Only a survivor ran every
    // selected test: a kill stops after the class that failed, a timeout waited for its deadline, and an aborted or
    // empty run did not run them all.
    fun mutantRun(
        testTime: Duration?,
        run: () -> TimedOutcome,
    ): Outcome {
        synchronized(this) { mutantRuns++ }
        val at = clock.markNow()
        val (outcome, _, steps) = run()
        val took = at.elapsedNow()
        if (testTime != null && outcome == Outcome.Survived) {
            synchronized(this) {
                knownRuns++
                runTime += took
                this.testTime += testTime
                stepTime += steps
            }
        }
        return outcome
    }

    // Reruns hold the gate alone, so their time is not shared with any other run.
    fun <T> confirmation(run: () -> T): T {
        synchronized(this) { confirmationRuns++ }
        val at = clock.markNow()
        try {
            return run()
        } finally {
            val took = at.elapsedNow()
            synchronized(this) { confirming += took }
        }
    }

    // Read once the workers are done, which orders their writes before it; the lock keeps it right regardless.
    fun timings(): RunTimings =
        synchronized(this) {
            val phases =
                Phase.entries.associateWith {
                    val lap = laps[it] ?: Duration.ZERO
                    when (it) {
                        Phase.MUTATION -> lap - confirming
                        Phase.KILL_CONFIRMATION -> confirming
                        else -> lap
                    }
                }
            RunTimings(
                phases,
                Executions(baselineRuns, mutantRuns, confirmationRuns, knownRuns, runTime, testTime, stepTime),
            )
        }
}
