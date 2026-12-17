package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.domain.Mutant

/**
 * The [mutants] the changed test classes depend on: with changed lines in scope those whose site a changed test hit,
 * otherwise those of the classes it entered. A site whose hits name no test (global, run-once) or that has no probe
 * is judged by its class, and a class that could not be probed by whether any changed test ran.
 * Test classes the baseline left out of the suite count for nothing.
 */
internal fun ChangeScope.selectedByTests(
    mutants: List<Mutant>,
    instrumented: Instrumented,
    baseline: GreenBaseline,
): Set<Mutant> {
    val coverage =
        checkNotNull(baseline.coverage) {
            "sinceMode = '${mode.name.lowercase()}' needs the coverage of the baseline, which could not be read " +
                "(see the warning above); fix the baseline or use sinceMode = 'changes'"
        }
    val ran = coverage.tests.filter { it.test.className in changedTests && it.test.className !in baseline.excluded }
    val hits = ran.flatMapTo(HashSet()) { it.hits }
    val reached = ran.flatMapTo(HashSet()) { it.reached }
    return mutants.filterTo(LinkedHashSet()) { mutant ->
        val probe =
            instrumented.probes[mutant.id]?.takeIf {
                byLines && it !in coverage.global && mutant.id !in instrumented.runOnce
            }
        if (probe != null) {
            probe in hits
        } else {
            mutant.className in reached || (ran.isNotEmpty() && mutant.className in instrumented.unprobed)
        }
    }
}

// Left out of the suite, a changed test covers nothing, so the mutants only it covers are not selected.
internal fun ChangeScope.excludedWarning(baseline: GreenBaseline): String? {
    val left = baseline.excluded.count { it in changedTests }
    return "$left changed test classes fail on the probed classes, so they select no mutant".takeIf { left > 0 }
}
