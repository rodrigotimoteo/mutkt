package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.KillKind.ASSERTION
import com.github.rodrigotimoteo.mutkt.domain.KillKind.EXCEPTION
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.KILLED
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.NO_COVERAGE
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.SURVIVED
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.TIMEOUT
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ConsoleReportScoreLineTest : ConsoleReportTestBase() {
    @Test
    fun `empty report has zero counts and no score`() {
        assertEquals(
            """
            Mutation report
            Mutants: 0
              KILLED       0
              SURVIVED     0
              TIMEOUT      0
              NO_COVERAGE  0
              ERROR        0
            Score: n/a

            """.trimIndent(),
            render(MutationReport(emptyList())),
        )
    }

    @Test
    fun `a line before the score splits assertion kills from exception kills`() {
        val kills = listOf(ASSERTION, ASSERTION, EXCEPTION).map { result(KILLED).copy(killedBy = "t", killKind = it) }
        val text = render(MutationReport(kills + result(SURVIVED)))
        assertTrue("  KILLED       3\n" in text, text)
        assertTrue("Killed 3 (assertions 2, exceptions 1)\nScore: 75.0%\n" in text, text)
        assertTrue("assertions" !in render(MutationReport(listOf(result(SURVIVED)))))
    }

    @Test
    fun `score line names the mutants the cap omitted`() {
        val text = render(MutationReport(listOf(result(KILLED)), omitted = 2))
        assertTrue("Score: 100.0% (1 evaluated, 2 omitted by the cap)\n" in text, text)
        assertTrue("omitted" !in render(MutationReport(listOf(result(KILLED)))))
    }

    @Test
    fun `score line counts the sites skipped as log-only`() {
        val text = render(MutationReport(listOf(result(KILLED)), omitted = 2, skipped = mapOf("log-only" to 12)))
        assertTrue(
            "Score: 100.0% (1 evaluated, 2 omitted by the cap; 12 log-only sites skipped, not scored)\n" in text,
            text,
        )
        assertTrue("log-only" !in render(MutationReport(listOf(result(KILLED)))))
    }

    @Test
    fun `a line lists the sites skipped as noise by rule, the largest first, without log-only or zero counts`() {
        val skipped = mapOf("forwarders" to 4, "SAM wrappers" to 16, "enum members" to 4, "log-only" to 12)
        val text = render(MutationReport(listOf(result(KILLED)), skipped = skipped))

        assertTrue(
            "Score: 100.0% (12 log-only sites skipped, not scored)\n" +
                "Skipped as noise: 16 SAM wrappers, 4 enum members, 4 forwarders\n" in text,
            text,
        )
        assertTrue("Skipped as noise" !in render(MutationReport(listOf(result(KILLED)))))
        assertTrue(
            "Skipped as noise" !in render(MutationReport(listOf(result(KILLED)), skipped = mapOf("log-only" to 1))),
        )
    }

    @Test
    fun `score line gives the score of the covered code when some mutants have no coverage`() {
        val results = listOf(result(KILLED), result(SURVIVED, method = "a"), result(NO_COVERAGE, method = "b"))
        assertTrue("Score: 33.3% (50.0% of covered code)\n" in render(MutationReport(results)), "covered")
        val withTimeout = results + result(TIMEOUT, method = "c")
        assertTrue(
            "Score: 50.0% (66.7% of covered code; 1 killed, 1 timed out)\n" in render(MutationReport(withTimeout)),
            "timeout",
        )
    }

    @Test
    fun `score line has no covered-code score without NO_COVERAGE or when nothing is covered`() {
        assertTrue("covered code" !in render(MutationReport(listOf(result(KILLED), result(SURVIVED, method = "a")))))
        val none = render(MutationReport(listOf(result(NO_COVERAGE), result(NO_COVERAGE, method = "a"))))
        assertTrue("Score: 0.0%\n" in none, none)
        assertTrue("covered code" !in none, none)
    }

    @Test
    fun `score line names the kills and the timeouts it counts`() {
        val text = render(MutationReport(listOf(result(KILLED), result(TIMEOUT, method = "baz"), result(SURVIVED))))
        assertTrue("Score: 66.7% (1 killed, 1 timed out)\n" in text, text)
        assertTrue("timed out" !in render(MutationReport(listOf(result(KILLED)))))
    }

    @Test
    fun `score line names timeouts and cap omissions in one parenthesis`() {
        val results = listOf(result(KILLED), result(TIMEOUT, method = "baz"), result(SURVIVED))
        val text = render(MutationReport(results, omitted = 2))
        assertTrue("Score: 66.7% (1 killed, 1 timed out; 3 evaluated, 2 omitted by the cap)\n" in text, text)
    }

    @Test
    fun `the mutant count names the results reused from history`() {
        val text = render(MutationReport(listOf(result(KILLED).copy(reused = true), result(SURVIVED, method = "baz"))))
        assertTrue("Mutants: 2 (1 reused)\n" in text, text)
        assertTrue("reused" !in render(MutationReport(listOf(result(KILLED)))))
    }

    @Test
    fun `names the test classes left out by includeTests and excludeTests`() {
        val text =
            StringBuilder()
                .also { ConsoleReportWriter(it, FakeSourceLookup(emptyMap()), 2).write(MutationReport(emptyList())) }
                .toString()
        assertTrue("Score: n/a\nTest classes excluded by includeTests/excludeTests: 2\n" in text, text)
        assertTrue("excluded" !in render(MutationReport(listOf(result(KILLED)))))
    }

    @Test
    fun `a capped deadline adds a warning naming the timeoutMs to set`() {
        val cap = DeadlineCap(10.seconds, 12_345.milliseconds, 53_380.milliseconds)
        val text = render(MutationReport(listOf(result(KILLED)), deadlineCap = cap))
        val warning =
            "Per-mutant deadline capped at timeoutMs (10.0s); the tests took 12.3s, " +
                "so slow mutants may end in TIMEOUT: set timeoutMs to at least 54000"
        assertTrue("Score: 100.0%\n$warning\n" in text, text)
        assertTrue("deadline" !in render(MutationReport(listOf(result(KILLED)))))
    }
}
