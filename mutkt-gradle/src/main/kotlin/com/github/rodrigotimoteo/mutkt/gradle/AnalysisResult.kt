package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.Survivor
import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap

internal data class AnalysisResult(
    val summary: String,
    val score: Double?,
    // The mutants a test reached, which are the ones that ran.
    val ran: Int,
    val errors: Int,
    // Set when every mutant that ran ended ERROR because the tests need the whole timeoutMs bound or more.
    val cappedBelowTests: DeadlineCap?,
    val nothingReached: String?,
    val json: String,
    val html: String,
    val sarif: String,
    val markdown: String,
    val annotations: String,
    // Read only for the survivor baseline, after the reports are written.
    val survivors: () -> List<Survivor>,
)
