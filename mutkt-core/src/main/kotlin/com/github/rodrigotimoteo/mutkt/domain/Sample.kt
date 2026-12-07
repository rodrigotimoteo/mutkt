package com.github.rodrigotimoteo.mutkt.domain

import kotlin.time.Duration

/** A sampled run: a [ratio] of the mutants was kept and [leftOut] of them dropped. */
public data class Sample(
    val ratio: Double,
    val leftOut: Int,
)

/** A class sampling left [mutants] of its mutants out of, with the project file [sourceFile] it was compiled from. */
public data class SampledOutClass(
    val className: String,
    val sourceFile: String?,
    val mutants: Int,
)

/** A run with a time [limit]; [notEvaluated] mutants were never started because it was spent. */
public data class TimeBudget(
    val limit: Duration,
    val notEvaluated: Int,
)
