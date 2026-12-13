package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AbortedTestsReportTest {
    private val operator = OperatorId("custom")
    private val mutant =
        Mutant(MutantId(operator, "a.Foo", "m", "()V", 0), operator, "a.Foo", "m", "()V", 3, "d", "Foo.kt")

    private fun survivor(aborted: Map<String, Int>) =
        MutantResult(mutant, MutantStatus.SURVIVED, coveredBy = listOf("a.FooTest"), aborted = aborted)

    private fun console(report: MutationReport) =
        StringBuilder().also { ConsoleReportWriter(it, FakeSourceLookup(emptyMap())).write(report) }.toString()

    @Test
    fun `a survivor's reason says how many tests a failed assumption skipped`() {
        assertEquals(
            "D; no test in a.FooTest failed; 2 tests skipped (assumption failed).",
            statusReason(survivor(mapOf("a.FooTest" to 2)), "d", false),
        )
        assertEquals("D; no test in a.FooTest failed.", statusReason(survivor(emptyMap()), "d", false))
    }

    @Test
    fun `an uncovered mutant's reason says skipped tests might have reached it`() {
        val uncovered =
            MutantResult(mutant, MutantStatus.NO_COVERAGE, coveredBy = emptyList(), aborted = mapOf("a.FooTest" to 1))

        assertEquals(
            "No test ran this code: add a test that calls it; " +
                "1 test skipped (assumption failed) might have reached it",
            statusReason(uncovered, "d", false),
        )
    }

    @Test
    fun `a class that reaches the mutant but was cut short is named, not called absent`() {
        val cutShort =
            MutantResult(
                mutant,
                MutantStatus.NO_COVERAGE,
                coveredBy = listOf("a.FooTest"),
                aborted = mapOf("a.FooTest" to 2),
            )

        assertEquals(
            "a.FooTest reaches this code, but no test started against the mutant; 2 tests skipped (assumption failed)",
            statusReason(cutShort, "d", true),
        )
    }

    @Test
    fun `the console counts the baseline's skipped tests and marks the survivors they cover`() {
        val text = console(MutationReport(listOf(survivor(mapOf("a.FooTest" to 2))), baselineAborted = 3))

        assertTrue("Tests skipped in the baseline (assumption failed): 3\n" in text, text)
        assertTrue("covered by a.FooTest; 2 tests skipped (assumption failed)\n" in text, text)
    }

    @Test
    fun `the console says nothing about skipped tests when there are none`() {
        val text = console(MutationReport(listOf(survivor(emptyMap()))))

        assertFalse("skipped (" in text || "skipped in" in text, text)
    }
}
