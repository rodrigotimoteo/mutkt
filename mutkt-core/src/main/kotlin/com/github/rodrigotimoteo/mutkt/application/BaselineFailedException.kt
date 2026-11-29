package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Baseline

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
