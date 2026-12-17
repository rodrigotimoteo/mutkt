package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.SinceMode
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SinceTestsReportTest : ConsoleReportTestBase() {
    private val report =
        MutationReport(
            listOf(result(MutantStatus.KILLED, line = 3)),
            since = "origin/main",
            notChanged = 4,
            sinceMode = SinceMode.TESTS,
            outsideChangedTests = 12,
        )

    private fun markdown(report: MutationReport) =
        StringBuilder().also { MarkdownReportWriter(it, FakeSourceLookup()).write(report) }.toString()

    @Test
    fun `the console and the Markdown report name the mode and count the mutants it left out`() {
        val both = report.copy(sinceMode = SinceMode.BOTH)

        assertTrue("\nLeft out by since (tests): 12\n" in render(report), render(report))
        assertTrue("\nLeft out by since (tests): 12\n" in markdown(report), markdown(report))
        assertTrue("\nLeft out by since (changes and tests): 12\n" in render(both), render(both))
        assertTrue("\nLeft out by since (changes and tests): 12\n" in markdown(both), markdown(both))
    }

    @Test
    fun `nothing is said when no mutant was left out and classes are not counted by sources`() {
        val none = report.copy(outsideChangedTests = 0)

        assertFalse("Left out by since" in render(none))
        assertFalse("Left out by since" in markdown(none))
        assertFalse("Classes not changed" in render(report))
        assertFalse("Classes not changed" in markdown(report))
    }
}
