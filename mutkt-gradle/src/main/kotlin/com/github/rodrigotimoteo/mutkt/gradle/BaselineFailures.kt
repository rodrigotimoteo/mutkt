package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.BaselineFailedException
import com.github.rodrigotimoteo.mutkt.application.NoTestsRanException
import org.gradle.api.GradleException
import java.io.File

/** The stack traces of a red baseline, next to the reports. */
internal const val BASELINE_FAILURES: String = "baseline-failures.txt"

// The message lists the failing classes; their stack traces would bury it, so they go to a file it names. Without
// traces (the tests could not run) there is nothing to add.
internal fun MutKtTask.baselineFailure(e: BaselineFailedException): Exception {
    val traces = e.traces ?: return e
    val file = File(reportsDir.get().asFile, BASELINE_FAILURES).apply { writeText(traces) }
    val hint = (this as? MutKtAndroidTask)?.resourceApkHint(traces)?.let { "\n$it" }.orEmpty()
    return GradleException("${e.message}\nStack traces: ${file.path}$hint", e)
}

// A red or empty baseline gets the details only the task knows; anything else surfaces as it is.
internal fun MutKtTask.analysisFailure(
    e: IllegalStateException,
    tests: TestClassShapes,
    leftOut: Set<String>,
): Exception =
    when (e) {
        is BaselineFailedException -> baselineFailure(e)
        is NoTestsRanException -> noTestsFailure(e, tests, leftOut)
        else -> e
    }
