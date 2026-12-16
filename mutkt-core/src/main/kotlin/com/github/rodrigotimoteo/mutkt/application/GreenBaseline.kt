package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Baseline
import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutor
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * A green baseline: its run time, its [coverage] (null when unknown), the test classes [excluded] from the run
 * because they fail on the probed classes only, and the tests a failed assumption cut short ([aborted], by class).
 */
internal data class GreenBaseline(
    val elapsed: Duration,
    val coverage: Coverage?,
    val excluded: Set<String> = emptySet(),
    val aborted: Map<String, Int> = emptyMap(),
)

/**
 * Runs the baseline on the probed classes, and again on the original ones when that is red: only the original classes
 * decide whether the suite is green, since probes must not change behavior. When they do (a timing-sensitive test the
 * probes slow down), the test classes that failed are left out and the others keep their coverage.
 */
internal class BaselineRun(
    private val executor: TestExecutor,
    private val deadline: Duration,
    private val onWait: (Duration) -> Unit = {},
) {
    var runs = 0
        private set

    fun green(
        instrumented: Instrumented,
        onWarning: (String) -> Unit,
    ): GreenBaseline {
        val probed = attempt(instrumented).onSuccess { it.ranTests() }
        val problem = probed.fold({ problem(it, deadline) }, { it.message })
        val red = probed.getOrNull()
        if (problem == null && red != null) return GreenBaseline(red.elapsed, red.coverage, aborted = red.aborted)
        val plain = original()
        val kept = red?.let(::withoutFailedClasses)
        val lost = "The baseline on probed classes failed ($problem); $COVERAGE_LOST"
        onWarning(
            if (kept == null) lost else "$LEFT_OUT:${listed(red.failures) { frames(red.traces[it.test?.className]) }}",
        )
        return kept ?: GreenBaseline(plain.elapsed, null, aborted = plain.aborted)
    }

    // Without a green suite every failing test would count as a kill, so nothing is scored.
    private fun original(): Baseline {
        val plain =
            attempt(null).getOrElse {
                throw BaselineFailedException("$BASELINE_FAILED: ${it.message}", null, it)
            }
        val problem = problem(plain, deadline) ?: return plain.ranTests()
        val traces = failureTraces(plain)
        throw BaselineFailedException("$BASELINE_FAILED: $problem${kaptPointer(problem, traces)}", traces)
    }

    private fun attempt(instrumented: Instrumented?): Result<Baseline> =
        try {
            runs++
            // A suite of many minutes would otherwise leave the build silent until the baseline ends.
            Result.success(withHeartbeat(WAIT_NOTICE_EVERY, onWait) { executor.baseline(deadline, instrumented) })
        } catch (e: IllegalStateException) {
            Result.failure(e)
        }
}

// Zero tests is a setup problem (engines, filters), not a result: every mutant would be NO_COVERAGE.
private fun Baseline.ranTests(): Baseline = also { if (outcome == Outcome.NoTests) throw NoTestsRanException() }

// The baseline without its failing test classes when each failure names its class and some class with coverage
// passed; null otherwise (a timeout, a crash, or probes that broke every test class), when coverage cannot be trusted.
private fun withoutFailedClasses(baseline: Baseline): GreenBaseline? {
    val failures = baseline.failures
    val failed = failures.mapNotNullTo(HashSet()) { it.test?.className }
    val pinned = baseline.outcome is Outcome.Killed && failures.isNotEmpty() && failures.all { it.test != null }
    val tests = baseline.coverage?.tests.orEmpty()
    val othersPass = tests.any { it.test.className !in failed }
    return GreenBaseline(baseline.elapsed, baseline.coverage, failed, baseline.aborted)
        .takeIf { pinned && othersPass }
}

// Why a baseline is not green, or null when it is.
private fun problem(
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
        Outcome.Survived, Outcome.NoTests, is Outcome.Aborted -> null
    }
}

// One line per failing test class, so a suite that is red for one reason (the environment) shows it at once.
private fun failingClasses(failures: List<Outcome.Killed>): String {
    val count = if (failures.size == 1) "1 test class fails" else "${failures.size} test classes fail"
    return "$count, each with its first failure:${listed(failures)}"
}

// Each failure on its line, followed by [detail].
private fun listed(
    failures: List<Outcome.Killed>,
    detail: (Outcome.Killed) -> String = { "" },
): String {
    val shown = failures.take(MAX_LISTED_FAILURES).joinToString("") { "\n  ${it.line()}${detail(it)}" }
    val more = (failures.size - MAX_LISTED_FAILURES).takeIf { it > 0 }?.let { "\n  ... and $it more" }.orEmpty()
    return shown + more
}

// The first frames under a trace's message, so a warning shows where a test failed; the rest is a scroll away.
private fun frames(trace: String?): String =
    trace
        ?.lineSequence()
        ?.drop(1)
        ?.filter { it.isNotBlank() }
        ?.take(WARNED_FRAMES)
        ?.joinToString("") { "\n      ${it.trim()}" }
        .orEmpty()

private fun Outcome.Killed.line() = by + cause?.let { ": $it" }.orEmpty()

// kapt in a test fails the baseline whatever the test does (ADR 0014), and only its own message says so.
private fun kaptPointer(
    problem: String,
    traces: String?,
): String = if (KAPT_MARK in problem || traces?.contains(KAPT_MARK) == true) "\n$KAPT_POINTER" else ""

private val WAIT_NOTICE_EVERY = 1.minutes

private const val BASELINE_FAILED = "The tests fail on the original classes, so no mutant was scored"

private const val KAPT_MARK = "[kapt]"

private const val KAPT_POINTER =
    "kapt in a test cannot run under MutKt: " +
        "https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md" +
        "#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt"

private const val MAX_LISTED_FAILURES = 20

private const val WARNED_FRAMES = 3

private const val COVERAGE_LOST = "running every mutant against the whole suite"

private const val LEFT_OUT =
    "These test classes fail on the probed classes but pass on the original classes (a timing-sensitive test the " +
        "probes slow down fails this way), so no mutant runs them and coverage comes from the other test classes"
