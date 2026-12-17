package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SinceLinesReportTest : ConsoleReportTestBase() {
    private val kept = result(MutantStatus.KILLED, line = 3)

    private fun markdown(report: MutationReport) =
        StringBuilder().also { MarkdownReportWriter(it, FakeSourceLookup()).write(report) }.toString()

    @Test
    fun `the console and the Markdown report count the mutants off the changed lines, when there are some`() {
        val report = MutationReport(listOf(kept), since = "origin/main", notChanged = 4, outsideChangedLines = 12)
        val none = report.copy(outsideChangedLines = 0)

        assertTrue("\nClasses not changed since origin/main: 4\nLeft out by since (lines): 12\n" in render(report))
        assertTrue("\nLeft out by since (lines): 12\n" in markdown(report), markdown(report))
        assertFalse("since (lines)" in render(none))
        assertFalse("since (lines)" in markdown(none))
    }

    @Test
    fun `a run that selects classes does not mention lines`() {
        val report = MutationReport(listOf(kept), since = "origin/main", notChanged = 4)

        assertFalse("since (lines)" in render(report))
        assertFalse("since (lines)" in markdown(report))
    }
}
