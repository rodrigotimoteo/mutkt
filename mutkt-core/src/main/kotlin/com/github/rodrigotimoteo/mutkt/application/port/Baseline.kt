package com.github.rodrigotimoteo.mutkt.application.port

import kotlin.time.Duration

/**
 * The baseline's [outcome] and run time, as in [TimedOutcome]; [coverage] when it was asked for and could be read.
 * [failures] holds the first failure of each failing test class, in run order (empty when the executor cannot tell).
 */
public data class Baseline(
    val outcome: Outcome,
    val elapsed: Duration,
    val coverage: Coverage? = null,
    val failures: List<Outcome.Killed> = emptyList(),
)
