package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.Survivor
import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap

internal data class AnalysisResult(
    val summary: String,
    val score: Double?,
    val mutants: Int,
    val errors: Int,
    // Set when every mutant ended ERROR because the tests need the whole timeoutMs bound or more.
    val cappedBelowTests: DeadlineCap?,
    val json: String,
    val html: String,
    val sarif: String,
    val annotations: String,
    // Read only for the survivor baseline, after the reports are written.
    val survivors: () -> List<Survivor>,
)
