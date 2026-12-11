package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.report.cappedFailure

// Why the build fails, null when it passes; [newSurvivors] is the survivor baseline's failure, when it fails.
internal fun MutKtTask.failure(
    result: AnalysisResult,
    reportPath: String,
    threshold: Int?,
    newSurvivors: String?,
): String? {
    // Every mutant that ran ended in ERROR, so the tests never ran against one: not a clean build.
    if (result.ran > 0 && result.errors == result.ran) {
        return result.cappedBelowTests?.let(::cappedFailure)
            ?: "All ${result.ran} mutants ended in ERROR: none loaded or ran, see the report"
    }
    // A replay runs hand-picked mutants, so none of them being reached says nothing about the tests.
    if (mutantIds(onlyMutants.orNull).isEmpty()) result.nothingReached?.let(logger::warn)
    if (result.score == null) {
        val note = if (threshold != null) "; failBelowScore is not applied" else ""
        logger.warn("No mutants were generated or scored, so there is no mutation score$note")
    }
    // Both gates are named when both fail, so one fix does not reveal the other.
    val gates = listOfNotNull(thresholdFailure(result.score, threshold, reportPath), newSurvivors)
    return gates.joinToString("\n").ifEmpty { null }
}
