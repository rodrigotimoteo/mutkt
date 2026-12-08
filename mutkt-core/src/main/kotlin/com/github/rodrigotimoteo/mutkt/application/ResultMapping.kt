package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.HistoryEntry
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus

private const val MAX_CAUSE = 200

private const val OUTPUT_MARKER = ". Last output:"

internal fun List<Keyed>.withBaselineAborts(baseline: GreenBaseline) =
    map { it.copy(result = it.result.withBaselineAborts(baseline)) }

// A test cut short by a failed assumption checked nothing, so a result it could have changed counts it: a survivor
// those of its covering classes, an uncovered mutant all, but only without coverage, which otherwise already tells that
// no test reached it.
internal fun MutantResult.withBaselineAborts(baseline: GreenBaseline): MutantResult {
    val all = baseline.aborted
    return when (status) {
        MutantStatus.SURVIVED -> counting(coveredBy?.let { covering -> all.filterKeys { it in covering } } ?: all)
        MutantStatus.NO_COVERAGE -> if (baseline.coverage == null) counting(all) else copy(aborted = emptyMap())
        else -> this
    }
}

// The baseline's count and the mutant run's overlap, so each class takes the larger.
private fun MutantResult.counting(baseline: Map<String, Int>): MutantResult {
    val classes = aborted.keys + baseline.keys
    return copy(aborted = classes.associateWith { maxOf(aborted[it] ?: 0, baseline[it] ?: 0) })
}

// Stack traces stay out of the report: the first line names the cause.
internal fun cause(text: String): String? =
    text
        .lineSequence()
        .firstOrNull { it.isNotBlank() }
        // The output tail of a crashed child is long and may hold paths; the exit state before it is the cause.
        ?.substringBefore(OUTPUT_MARKER)
        ?.trim()
        ?.take(MAX_CAUSE)

// Tests of the suite reached a mutant only left-out classes reach, so it is not uncovered, just untested in this run.
internal fun untested(
    mutant: Mutant,
    selection: Selection,
): MutantResult =
    if (selection.leftOut.isEmpty()) {
        MutantResult(mutant, MutantStatus.NO_COVERAGE, coveredBy = emptyList())
    } else {
        val reason = "$LEFT_OUT_ONLY: ${selection.leftOut.joinToString()}"
        MutantResult(mutant, MutantStatus.ERROR, reason, coveredBy = emptyList())
    }

private const val LEFT_OUT_ONLY = "reached only by test classes left out after failing in the baseline"

internal fun Selection.covering(): List<String>? = if (whole) null else tests?.map { it.className }?.distinct()

// The history keeps no deadline, so a reused TIMEOUT names the ones its tests get in this run.
internal fun HistoryEntry.toResult(
    mutant: Mutant,
    selection: Selection,
    timeoutReason: String,
): MutantResult =
    MutantResult(
        mutant,
        status,
        // Prefixed so the reason does not claim a run that did not happen.
        (timeoutReason.takeIf { status == MutantStatus.TIMEOUT } ?: reason)?.let {
            REUSED + it.replaceFirstChar(Char::lowercaseChar)
        },
        killedBy,
        selection.covering(),
        killKind,
        reused = true,
    )

internal fun Outcome.toResult(
    mutant: Mutant,
    selection: Selection,
    timeoutReason: String,
): MutantResult {
    val covering = selection.covering()
    return when (this) {
        is Outcome.Killed ->
            MutantResult(mutant, MutantStatus.KILLED, discoveryFailure, by, covering, kind)
        Outcome.Survived -> MutantResult(mutant, MutantStatus.SURVIVED, coveredBy = covering)
        Outcome.Timeout -> MutantResult(mutant, MutantStatus.TIMEOUT, timeoutReason, coveredBy = covering)
        Outcome.NoTests -> MutantResult(mutant, MutantStatus.NO_COVERAGE, coveredBy = emptyList())
        is Outcome.Aborted ->
            if (ran) {
                MutantResult(mutant, MutantStatus.SURVIVED, coveredBy = covering, aborted = tests)
            } else {
                MutantResult(mutant, MutantStatus.NO_COVERAGE, coveredBy = emptyList(), aborted = tests)
            }
        is Outcome.LoadError -> MutantResult(mutant, MutantStatus.ERROR, cause(message), coveredBy = covering)
    }
}
