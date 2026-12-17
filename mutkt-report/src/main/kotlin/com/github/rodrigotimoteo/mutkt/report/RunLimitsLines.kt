package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.Sample
import com.github.rodrigotimoteo.mutkt.domain.TimeBudget
import java.util.Locale

private const val PERCENT = 100
private const val SECONDS_PER_MINUTE = 60L

internal fun sampling(report: MutationReport): String? =
    report.sample?.let { "${it.leftOut} mutant${if (it.leftOut == 1) "" else "s"} left out by sampling" }

// A fraction without a trailing zero: 20%, 12.5%.
internal fun sampleLine(
    report: MutationReport,
    sample: Sample,
): String {
    val percent = String.format(Locale.ROOT, "%.1f", sample.ratio * PERCENT).removeSuffix(".0")
    val total = report.results.size + (report.budget?.notEvaluated ?: 0) + sample.leftOut
    return "Sample: $percent% of $total mutants"
}

internal fun budgetLine(
    report: MutationReport,
    budget: TimeBudget,
): String {
    val seconds = budget.limit.inWholeSeconds
    val limit = if (seconds % SECONDS_PER_MINUTE == 0L) "${seconds / SECONDS_PER_MINUTE} min" else "$seconds s"
    return "Time budget of $limit spent: ${report.results.size} of ${report.results.size + budget.notEvaluated} " +
        "mutants evaluated"
}

internal fun ignoredByComment(report: MutationReport): String? =
    report.ignored.size
        .takeIf { it > 0 }
        ?.let { "Ignored by comment: $it" }

// What makes the score one of a part of the mutants.
internal fun partialLines(report: MutationReport): List<String> =
    listOfNotNull(
        report.sample?.let { sampleLine(report, it) },
        sampledOutLine(report),
        report.budget?.takeIf { it.notEvaluated > 0 }?.let { budgetLine(report, it) },
        report.since?.let { "Classes not changed since $it: ${report.notChanged}" },
    )
