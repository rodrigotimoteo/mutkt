package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus

private const val MAX_NAMED_TESTS = 3

// Coverage is per instruction, so an untaken branch, a lazy default or a catch block can sit on a line that ran.
private const val PARTLY_REACHED =
    "No test ran the branch or call this mutant changes; other code on this line did run"

private const val NOT_REACHED = "No test ran this code: add a test that calls it"

private val TEST_SUFFIXES = listOf("Test", "Tests", "Spec")

/**
 * The viewer's statusReason for [result], whose mutant made the [change]; null when there is nothing to say.
 * [lineReached] is true when a test reached another mutant on the same line.
 */
internal fun statusReason(
    result: MutantResult,
    change: String,
    lineReached: Boolean,
): String? =
    result.detail
        ?: result.killedBy?.let { "Killed by $it${kind(result.killKind)}${alsoCovered(result, it)}" }
        ?: when (result.status) {
            MutantStatus.SURVIVED -> survived(result, change)
            MutantStatus.NO_COVERAGE -> if (lineReached) PARTLY_REACHED else NOT_REACHED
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
        coveredBy.isNullOrEmpty() -> "every test class that ran"
        coveredBy.size == 1 -> coveredBy.single()
        coveredBy.size > MAX_NAMED_TESTS ->
            coveredBy.take(MAX_NAMED_TESTS).joinToString(", ") + " and ${coveredBy.size - MAX_NAMED_TESTS} more"
        else -> coveredBy.dropLast(1).joinToString(", ") + " and " + coveredBy.last()
    }

// killedBy is the first failure in run order, often a test of another class that happens to run first; the mutated
// class's own test class (FooTest, FooTests or FooSpec for Foo or its facade FooKt), when it reached the mutant too, is
// where a reader looks for the test that checks this code. A kill that names no covering test class (a JVM exit) is
// not a test, so there is nothing to point away from.
private fun alsoCovered(
    result: MutantResult,
    killedBy: String,
): String {
    val subject = simpleName(result.mutant.className).removeSuffix("Kt")
    val own =
        result.coveredBy
            .orEmpty()
            .map { it.substringBefore('$') }
            .distinct()
            .filter { simpleName(it) in TEST_SUFFIXES.map { suffix -> subject + suffix } }
    val byTest = result.coveredBy.orEmpty().any { names(killedBy, it) }
    return if (own.isEmpty() || !byTest || own.any { names(killedBy, it) }) "" else "; also covered by ${passed(own)}"
}

private fun names(
    killedBy: String,
    testClass: String,
): Boolean = killedBy == testClass || killedBy.startsWith("$testClass.") || killedBy.startsWith("$testClass$")

private fun simpleName(className: String): String = className.substringBefore('$').substringAfterLast('.')

private fun kind(kind: KillKind?): String =
    when (kind) {
        KillKind.ASSERTION -> " (assertion failed)"
        KillKind.EXCEPTION -> " (threw an exception)"
        null -> ""
    }
