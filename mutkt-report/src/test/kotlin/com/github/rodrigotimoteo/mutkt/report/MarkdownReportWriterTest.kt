package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.domain.Sample
import com.github.rodrigotimoteo.mutkt.domain.SampledOutClass
import com.github.rodrigotimoteo.mutkt.domain.TimeBudget
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration.Companion.minutes

class MarkdownReportWriterTest {
    @TempDir
    lateinit var dir: Path

    private fun render(report: MutationReport): String =
        StringBuilder().also { MarkdownReportWriter(it, FakeSourceLookup()).write(report) }.toString()

    private fun survivor(
        file: String,
        line: Int,
        description: String = "Replaced + with -",
        coveredBy: List<String>? = listOf("demo.CalcTest"),
    ): MutantResult {
        val op = OperatorId("arithmetic")
        val id = MutantId(op, "demo.${file.removeSuffix(".kt")}", "m", "()V", line)
        val mutant = Mutant(id, op, id.className, "m", "()V", line, description, file)
        return MutantResult(mutant, MutantStatus.SURVIVED, coveredBy = coveredBy)
    }

    @Test
    fun `the fixture report renders as a score line, a counts table and its survivors by file`() {
        val report = fixtureReport(dir).copy(skipped = mapOf("log-only" to 12, "SAM wrappers" to 16, "forwarders" to 4))

        assertEquals(
            """
            ## MutKt mutation report

            Score: **33.3%** (40.0% of covered code; 1 killed, 1 timed out; 7 evaluated, 2 omitted by the cap; 12 log-only sites skipped, not scored)

            Skipped as noise: 16 SAM wrappers, 4 forwarders

            | Status | Mutants |
            |---|---:|
            | KILLED | 1 |
            | SURVIVED | 3 |
            | TIMEOUT | 1 |
            | NO_COVERAGE | 1 |
            | ERROR | 1 |

            ### Survivors (3 in 2 files)

            #### `demo/Calc.kt` (2 survivors)

            - line 7 · negate-conditionals · `if_icmple -> if_icmpgt` · covered by `demo.MaxTest`, `demo.CalcTest`
            - line 99 · arithmetic · `Line past the end of the source` · covered by the whole suite

            #### `demo/Other` (1 survivor)

            - no line · arithmetic · `No debug info` · covered by the whole suite
            """.trimIndent() + "\n",
            render(report),
        )
    }

    @Test
    fun `a partial score says what it left out, as the console summary does`() {
        val report =
            MutationReport(
                listOf(survivor("A.kt", 1)),
                sample = Sample(0.2, 8),
                budget = TimeBudget(20.minutes, 3),
                sampledOut = listOf(SampledOutClass("demo.B", "B.kt", 1)),
                since = "origin/main",
                notChanged = 41,
            )

        assertTrue(
            "Score: **0.0%** (8 mutants left out by sampling)\n\n" +
                "Sample: 20% of 12 mutants\n\n" +
                "Classes with every mutant sampled out: 1\n\n" +
                "Time budget of 20 min spent: 1 of 4 mutants evaluated\n\n" +
                "Classes not changed since origin/main: 41\n" in render(report),
            render(report),
        )
    }

    @Test
    fun `a run without survivors says so and has no survivor section`() {
        val text = render(MutationReport(emptyList()))

        assertTrue("Score: **n/a**" in text, text)
        assertTrue("No survivors." in text, text)
        assertFalse("### Survivors" in text, text)
    }

    @Test
    fun `the score gives the covered-code score only when some mutants have no coverage and some are covered`() {
        fun status(status: MutantStatus) = survivor("A.kt", 1).copy(status = status)

        val some = render(MutationReport(listOf(status(MutantStatus.KILLED), status(MutantStatus.NO_COVERAGE))))
        assertTrue("Score: **50.0%** (100.0% of covered code)\n" in some, some)
        val none = render(MutationReport(listOf(status(MutantStatus.NO_COVERAGE))))
        assertTrue("Score: **0.0%**\n" in none, none)
        assertFalse("covered code" in none, none)
        assertFalse("covered code" in render(MutationReport(listOf(status(MutantStatus.KILLED)))))
    }

    @Test
    fun `a file lists ten survivors and counts the rest, and a survivor names three tests and counts the rest`() {
        val tests = listOf("A", "B", "C", "D", "E")
        val results = (1..12).map { survivor("Big.kt", it, coveredBy = tests) }
        val text = render(MutationReport(results))

        assertTrue("- line 10 · " in text && "- line 11 · " !in text, text)
        assertTrue("- ... and 2 more" in text, text)
        assertTrue("covered by `A`, `B`, `C` and 2 more" in text, text)
    }

    @Test
    fun `a survivor reached by the whole suite says so`() {
        val text = render(MutationReport(listOf(survivor("A.kt", 1, coveredBy = null))))

        assertTrue("covered by the whole suite" in text, text)
    }

    @Test
    fun `thirty files are listed, worst first, and the rest is counted`() {
        val results = (1..32).flatMap { n -> (1..n).map { survivor("F${n.toString().padStart(2, '0')}.kt", it) } }
        val text = render(MutationReport(results))

        assertTrue(text.indexOf("F32.kt") < text.indexOf("F03.kt"), text)
        assertTrue("F02.kt" !in text, text)
        assertTrue("... and 2 more files (3 survivors), see the HTML report" in text, text)
    }

    @Test
    fun `markdown characters in a description stay in a code span`() {
        val text = render(MutationReport(listOf(survivor("A.kt", 1, description = "a | b `c` <d>"))))

        assertTrue("· `a | b 'c' <d>`" in text, text)
    }

    @Test
    fun `the page stays under 60 KB and says what it left out`() {
        val long = "x".repeat(900)
        val results =
            (1..30).flatMap { n ->
                (1..10).map { survivor("G${n.toString().padStart(2, '0')}.kt", it, long) }
            }
        val text = render(MutationReport(results))

        assertTrue(text.toByteArray().size <= 60_000, "${text.toByteArray().size}")
        assertTrue(
            Regex("\\.\\.\\. and \\d+ more files? \\(\\d+ survivors?\\), see the HTML report").containsMatchIn(text),
            text.takeLast(200),
        )
    }
}
