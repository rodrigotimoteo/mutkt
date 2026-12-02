package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.CAPPED_BELOW_BASELINE
import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunTimeoutTest {
    private val cap = DeadlineCap(2.seconds, 5.seconds, 20.seconds)

    private fun result(
        status: MutantStatus,
        detail: String? = null,
        index: Int = 0,
    ): MutantResult {
        val op = OperatorId("negate-conditionals")
        val id = MutantId(op, "demo.Calc", "f", "()I", index)
        return MutantResult(Mutant(id, op, "demo.Calc", "f", "()I", 3, "negated"), status, detail)
    }

    private fun capped(index: Int = 0) = result(MutantStatus.ERROR, "$CAPPED_BELOW_BASELINE (x)", index)

    @Test
    fun `every mutant capped below the tests names the cap`() {
        val report = MutationReport(listOf(capped(0), capped(1)), deadlineCap = cap)

        assertEquals(cap, report.cappedBelowTests())
    }

    @Test
    fun `a mutant no test reached does not hide that every mutant that could run was capped`() {
        val report = MutationReport(listOf(capped(0), result(MutantStatus.NO_COVERAGE, index = 1)), deadlineCap = cap)

        assertEquals(cap, report.cappedBelowTests())
    }

    @Test
    fun `a mutant that ran, or only unreached mutants, is not a cap failure`() {
        val ran = MutationReport(listOf(capped(0), result(MutantStatus.SURVIVED, index = 1)), deadlineCap = cap)
        val unreached = MutationReport(listOf(result(MutantStatus.NO_COVERAGE)), deadlineCap = cap)

        assertNull(ran.cappedBelowTests())
        assertNull(unreached.cappedBelowTests())
    }

    @Test
    fun `an ERROR for another cause is not a cap failure`() {
        val report = MutationReport(listOf(result(MutantStatus.ERROR, "VerifyError")), deadlineCap = cap)

        assertNull(report.cappedBelowTests())
    }

    @Test
    fun `ran leaves out the mutants no test reached`() {
        val report =
            MutationReport(
                listOf(
                    result(MutantStatus.ERROR, index = 0),
                    result(MutantStatus.NO_COVERAGE, index = 1),
                    result(MutantStatus.KILLED, index = 2),
                ),
            )

        assertEquals(listOf(MutantStatus.ERROR, MutantStatus.KILLED), report.ran().map { it.status })
    }
}
