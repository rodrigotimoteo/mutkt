package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Baseline
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import kotlin.time.Duration

/** The tests fail on the original classes; [traces] holds the first failure of each failing test class in full. */
public class BaselineFailedException(
    message: String,
    /** One section per failing test class: its first failure and that failure's stack trace; null when none failed. */
    public val traces: String?,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

// The cause stands in for a trace the executor did not record.
internal fun failureTraces(baseline: Baseline): String? =
    baseline.failures.takeIf { it.isNotEmpty() }?.joinToString("\n\n", postfix = "\n") { failure ->
        val detail = failure.test?.let { baseline.traces[it.className] } ?: failure.cause
        failure.by + detail?.let { "\n$it" }.orEmpty()
    }

private const val MAX_LISTED_FAILURES = 20

// Why a baseline is not green, or null when it is.
internal fun problem(
    baseline: Baseline,
    deadline: Duration,
): String? {
    val failures = baseline.failures
    val several = failures.size > 1
    return when (val outcome = baseline.outcome) {
        is Outcome.Killed -> if (several) failingClasses(failures) else "the first failure is ${outcome.line()}"
        is Outcome.LoadError -> "they cannot run: ${outcome.message}"
        Outcome.Timeout -> {
            val before = if (failures.isEmpty()) "" else "; before that, ${failingClasses(failures)}"
            "they did not finish within $deadline; raise timeoutMs$before"
        }
        Outcome.Survived, Outcome.NoTests -> null
    }
}

// One line per failing test class, so a suite that is red for one reason (the environment) shows it at once.
private fun failingClasses(failures: List<Outcome.Killed>): String {
    val shown = failures.take(MAX_LISTED_FAILURES).joinToString("") { "\n  ${it.line()}" }
    val more = (failures.size - MAX_LISTED_FAILURES).takeIf { it > 0 }?.let { "\n  ... and $it more" }.orEmpty()
    val count = if (failures.size == 1) "1 test class fails" else "${failures.size} test classes fail"
    return "$count, each with its first failure:$shown$more"
}

private fun Outcome.Killed.line() = by + cause?.let { ": $it" }.orEmpty()
