package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus

private const val MAX_NAMED_TESTS = 3

/** The viewer's statusReason for [result], whose mutant made the [change]; null when there is nothing to say. */
internal fun statusReason(
    result: MutantResult,
    change: String,
): String? =
    result.detail
        ?: result.killedBy?.let { "Killed by $it${kind(result.killKind)}" }
        ?: when (result.status) {
            MutantStatus.SURVIVED -> survived(result, change)
            MutantStatus.NO_COVERAGE -> "No test reached this code"
            else -> null
        }

// The change and the tests that passed come first, so the operator's hint reads as a guess, not as a fact about them.
private fun survived(
    result: MutantResult,
    change: String,
): String {
    val hint = operatorHint(result.mutant.operator)?.let { " Hint: $it." }.orEmpty()
    val phrase = change.replaceFirstChar(Char::uppercaseChar)
    return "$phrase; ${passed(result.coveredBy)} still passed.$hint"
}

private fun passed(coveredBy: List<String>?): String =
    when {
        coveredBy.isNullOrEmpty() -> "every test class"
        coveredBy.size == 1 -> coveredBy.single()
        coveredBy.size > MAX_NAMED_TESTS ->
            coveredBy.take(MAX_NAMED_TESTS).joinToString(", ") + " and ${coveredBy.size - MAX_NAMED_TESTS} more"
        else -> coveredBy.dropLast(1).joinToString(", ") + " and " + coveredBy.last()
    }

private fun kind(kind: KillKind?): String =
    when (kind) {
        KillKind.ASSERTION -> " (assertion)"
        KillKind.EXCEPTION -> " (exception)"
        null -> ""
    }
