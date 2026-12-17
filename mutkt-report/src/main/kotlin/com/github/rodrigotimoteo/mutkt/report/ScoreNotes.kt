package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.MutationReport

internal fun scoreNotes(report: MutationReport): List<String> =
    listOfNotNull(coveredScore(report), timeouts(report), omission(report), sampling(report), logOnly(report))

// Without NO_COVERAGE mutants the two scores are equal, so the second one adds nothing.
private fun coveredScore(report: MutationReport): String? =
    report.coveredScore?.takeIf { it != report.score }?.let { "${percent(it)} of covered code" }
