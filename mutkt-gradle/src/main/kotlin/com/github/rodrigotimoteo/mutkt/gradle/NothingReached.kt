package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.MutationReport

private const val FAQ = "https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md"

// Tests ran in the baseline, but none reached a mutant (an Android template's ExampleUnitTest, tests of other modules):
// a clean-looking 0% that says nothing about the code. Aborted baseline tests are a different cause, so no warning.
internal fun MutationReport.nothingReachedWarning(): String? =
    takeIf { results.isNotEmpty() && ran().isEmpty() && baselineAborted == 0 }?.let {
        "No test reached any of the ${results.size} mutants, so all are NO_COVERAGE and the score is 0%: the tests " +
            "that ran call none of the analysed classes. Add tests that call them, or check targetClasses and the " +
            "test selection ($FAQ#why-is-code-a-passing-test-calls-no_coverage)"
    }
