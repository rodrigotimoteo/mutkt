package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.domain.Sample
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class NothingReachedTest {
    private fun result(
        status: MutantStatus,
        index: Int,
    ): MutantResult {
        val op = OperatorId("negate-conditionals")
        val id = MutantId(op, "demo.Calc", "f", "()I", index)
        return MutantResult(Mutant(id, op, "demo.Calc", "f", "()I", 3, "negated"), status)
    }

    @Test
    fun `tests that ran but reached no mutant are named, with the cause to check`() {
        val report = MutationReport(List(3) { result(MutantStatus.NO_COVERAGE, it) })

        assertEquals(
            "No test reached any of the 3 mutants, so all are NO_COVERAGE and the score is 0%: the tests that ran " +
                "call none of the analysed classes. Add tests that call them, or check targetClasses and the " +
                "test selection (https://github.com/rodrigotimoteo/mutkt/blob/master/docs/faq.md" +
                "#why-is-code-a-passing-test-calls-no_coverage)",
            report.nothingReachedWarning(),
        )
    }

    @Test
    fun `under sampling the warning says mutants a test reaches may have been left out`() {
        val results = List(3) { result(MutantStatus.NO_COVERAGE, it) }
        val report = MutationReport(results, sample = Sample(0.2, 12))

        assertEquals(
            "No test reached any of the 3 sampled mutants, so the score is 0%: sampling left out 12 mutants, and " +
                "may have left out every one a test reaches. Raise samplePercent, or check targetClasses and the " +
                "test selection (https://github.com/rodrigotimoteo/mutkt/blob/master/docs/dsl.md" +
                "#sampling-and-time-budget)",
            report.nothingReachedWarning(),
        )
    }

    @Test
    fun `a mutant with covering classes or skipped tests was reached, so no warning`() {
        val none = List(2) { result(MutantStatus.NO_COVERAGE, it) }
        val covered = result(MutantStatus.NO_COVERAGE, 2).copy(coveredBy = listOf("demo.CalcTest"))
        val skipped = result(MutantStatus.NO_COVERAGE, 2).copy(aborted = mapOf("demo.CalcTest" to 1))

        assertNull(MutationReport(none + covered).nothingReachedWarning())
        assertNull(MutationReport(none + skipped).nothingReachedWarning())
        assertNull(MutationReport(none + covered, sample = Sample(0.2, 12)).nothingReachedWarning())
    }

    @Test
    fun `an aborted baseline test is a different cause, so no warning`() {
        val report = MutationReport(List(3) { result(MutantStatus.NO_COVERAGE, it) }, baselineAborted = 2)

        assertNull(report.nothingReachedWarning())
    }

    @Test
    fun `a mutant a test reached, or no mutant at all, is not a warning`() {
        val reached = MutationReport(listOf(result(MutantStatus.NO_COVERAGE, 0), result(MutantStatus.SURVIVED, 1)))

        assertNull(reached.nothingReachedWarning())
        assertNull(MutationReport(emptyList()).nothingReachedWarning())
    }
}
