package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.HistoryEntry
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus

private const val MAX_CAUSE = 200

private const val OUTPUT_MARKER = ". Last output:"

private const val STDERR_MARKER = ". Last stderr:"

// The executor caps its block at 2048 characters after a space; this bounds a message from any other source.
private const val MAX_STDERR = 2048 + 1

internal fun List<Keyed>.withBaselineAborts(baseline: GreenBaseline) =
    map { it.copy(result = it.result.withBaselineAborts(baseline)) }

// A test cut short by a failed assumption checked nothing, so a result it could have changed counts it: those of the
// covering classes, or all when they are unknown. Coverage saying no test reaches a mutant already tells the story.
internal fun MutantResult.withBaselineAborts(baseline: GreenBaseline): MutantResult {
    val all = baseline.aborted
    val covering = coveredBy?.let { classes -> all.filterKeys { it in classes } } ?: all
    return when (status) {
        MutantStatus.SURVIVED -> counting(covering)
        MutantStatus.NO_COVERAGE ->
            when {
                baseline.coverage == null -> counting(all)
                coveredBy?.isEmpty() == true -> copy(aborted = emptyMap())
                else -> counting(covering)
            }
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
        // The output tail of a crashed child is long and may hold paths; the exit state before it is the cause. The
        // child's last stderr lines, already bounded by the executor, follow it whole: their tail names the failure.
        ?.substringBefore(OUTPUT_MARKER)
        ?.let { line ->
            val head = line.substringBefore(STDERR_MARKER).trim().take(MAX_CAUSE)
            val stderr = line.substringAfter(STDERR_MARKER, "").take(MAX_STDERR)
            if (stderr.isEmpty()) head else "$head$STDERR_MARKER$stderr".trimEnd()
        }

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

internal const val SKIPPED_EVERY_TEST: String = "Every test selected for this mutant was skipped or disabled"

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
        // NoTests is a test class standing in for the mutated class, or a selection without tests: nothing reaches it.
        Outcome.NoTests -> MutantResult(mutant, MutantStatus.NO_COVERAGE, coveredBy = emptyList())
        is Outcome.Aborted -> {
            // Without a started test nothing checked the mutant. The mutant itself skipped them unless the baseline
            // already cut a covering class short, which leaves the code untested.
            val skippedByMutant = !ran && !selection.cutShort
            val status = if (ran || skippedByMutant) MutantStatus.SURVIVED else MutantStatus.NO_COVERAGE
            val detail = SKIPPED_EVERY_TEST.takeIf { skippedByMutant }
            MutantResult(mutant, status, detail, coveredBy = covering, aborted = tests)
        }
        is Outcome.LoadError -> MutantResult(mutant, MutantStatus.ERROR, cause(message), coveredBy = covering)
    }
}
