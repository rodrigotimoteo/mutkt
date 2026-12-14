package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.MutationReport

private const val DOCS = "https://github.com/rodrigotimoteo/mutkt/blob/master/docs"

// Tests ran in the baseline, but none reached a mutant (an Android template's ExampleUnitTest, tests of other modules):
// a clean-looking 0% that says nothing about the code. Aborted tests are a different cause, so no warning, and a mutant
// with covering classes was reached.
internal fun MutationReport.nothingReachedWarning(): String? =
    takeIf {
        results.isNotEmpty() &&
            ran().isEmpty() &&
            baselineAborted == 0 &&
            results.all { result -> result.coveredBy.isNullOrEmpty() && result.aborted.isEmpty() }
    }?.let {
        sample?.let { sampled -> sampledNothingReached(sampled.leftOut) }
            ?: "No test reached any of the ${results.size} mutants, so all are NO_COVERAGE and the score is 0%: the " +
            "tests that ran call none of the analysed classes. Add tests that call them, or check targetClasses and " +
            "the test selection ($DOCS/faq.md#why-is-code-a-passing-test-calls-no_coverage)"
    }

// Coverage is only collected for the sampled mutants, so whether a left-out one is reached is unknown.
private fun MutationReport.sampledNothingReached(leftOut: Int) =
    "No test reached any of the ${results.size} sampled mutants, so the score is 0%: sampling left out $leftOut " +
        "mutants, and may have left out every one a test reaches. Raise samplePercent, or check targetClasses and " +
        "the test selection ($DOCS/dsl.md#sampling-and-time-budget)"
