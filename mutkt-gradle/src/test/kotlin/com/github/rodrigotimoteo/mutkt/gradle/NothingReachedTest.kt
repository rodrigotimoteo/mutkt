package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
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
