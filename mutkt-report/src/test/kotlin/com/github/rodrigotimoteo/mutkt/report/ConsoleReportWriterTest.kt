package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.KillKind.ASSERTION
import com.github.rodrigotimoteo.mutkt.domain.KillKind.EXCEPTION
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.ERROR
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.KILLED
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.NO_COVERAGE
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.SURVIVED
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.TIMEOUT
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ConsoleReportWriterTest {
    @Suppress("LongParameterList")
    private fun result(
        status: MutantStatus,
        className: String = "com.acme.Foo",
        method: String = "bar",
        line: Int? = 12,
        descriptor: String = "()V",
        operator: String = "negate-conditionals",
        coveredBy: List<String>? = null,
    ): MutantResult {
        val op = OperatorId(operator)
        val id = MutantId(op, className, method, descriptor, 0)
        return MutantResult(
            Mutant(
                id,
                op,
                className,
                method,
                descriptor,
                line,
                "negated if",
                className.substringAfterLast('.') + ".kt",
            ),
            status,
            coveredBy = coveredBy,
        )
    }

    private fun render(
        report: MutationReport,
        lines: Map<Pair<String, Int>, String> = emptyMap(),
    ): String = StringBuilder().also { ConsoleReportWriter(it, FakeSourceLookup(lines)).write(report) }.toString()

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

    @Test
    fun `only errors give score n-a and a class row without score`() {
        assertEquals(
            """
            Mutation report
            Mutants: 1
              KILLED       0
              SURVIVED     0
              TIMEOUT      0
              NO_COVERAGE  0
              ERROR        1
            Score: n/a

            Class         Detected  Score
            com.acme.Foo       0/0    n/a

            Errors (1)
            negate-conditionals:com.acme.Foo#bar()V:0

            """.trimIndent(),
            render(MutationReport(listOf(result(ERROR)))),
        )
    }

    @Test
    fun `mixed report lists classes sorted and survivors without source`() {
        val report =
            MutationReport(
                listOf(
                    result(KILLED, "com.acme.Zed"),
                    result(KILLED),
                    result(TIMEOUT),
                    result(SURVIVED),
                    result(NO_COVERAGE),
                ),
            )
        assertEquals(
            """
            Mutation report
            Mutants: 5
              KILLED       2
              SURVIVED     1
              TIMEOUT      1
              NO_COVERAGE  1
              ERROR        0
            Score: 60.0% (2 killed, 1 timed out)

            Class         Detected   Score
            com.acme.Foo       2/4   50.0%
            com.acme.Zed       1/1  100.0%

            Survivors (1 in 1 file)
            com/acme/Foo.kt  1 survivor
              line 12  negate-conditionals  negated if  covered by the whole suite

            Hints
              negate-conditionals: no test checks what happens on both sides of the condition

            Next: add tests for Foo.kt (1 survivor)

            """.trimIndent(),
            render(report),
        )
    }

    @Test
    fun `survivor shows available neighbouring lines and marks the mutated one`() {
        val lines =
            mapOf(
                ("com.acme.Foo" to 11) to "val a = 1",
                ("com.acme.Foo" to 12) to "if (a == 1) {",
            )
        assertEquals(
            """
            Mutation report
            Mutants: 1
              KILLED       0
              SURVIVED     1
              TIMEOUT      0
              NO_COVERAGE  0
              ERROR        0
            Score: 0.0%

            Class         Detected  Score
            com.acme.Foo       0/1   0.0%

            Survivors (1 in 1 file)
            com/acme/Foo.kt  1 survivor
              line 12  negate-conditionals  negated if  covered by the whole suite
                    11 | val a = 1
                >   12 | if (a == 1) {

            Hints
              negate-conditionals: no test checks what happens on both sides of the condition

            Next: add tests for Foo.kt (1 survivor)

            """.trimIndent(),
            render(MutationReport(listOf(result(SURVIVED))), lines),
        )
    }

    @Test
    fun `class column excludes errors like the score does`() {
        val report =
            MutationReport(
                listOf(result(KILLED), result(ERROR), result(SURVIVED, line = null), result(ERROR, "com.acme.Err")),
            )
        assertEquals(
            """
            Mutation report
            Mutants: 4
              KILLED       1
              SURVIVED     1
              TIMEOUT      0
              NO_COVERAGE  0
              ERROR        2
            Score: 50.0%

            Class         Detected  Score
            com.acme.Err       0/0    n/a
            com.acme.Foo       1/2  50.0%

            Survivors (1 in 1 file)
            com/acme/Foo.kt  1 survivor
              no line  negate-conditionals  negated if  covered by the whole suite

            Hints
              negate-conditionals: no test checks what happens on both sides of the condition

            Next: add tests for Foo.kt (1 survivor)

            Errors (2)
            negate-conditionals:com.acme.Foo#bar()V:0
            negate-conditionals:com.acme.Err#bar()V:0

            """.trimIndent(),
            render(report),
        )
    }

    @Test
    fun `errors list the mutant id with its cause, in discovery order`() {
        val report =
            MutationReport(
                listOf(
                    result(KILLED),
                    result(ERROR, method = "two").copy(detail = "java.lang.VerifyError: bad"),
                    result(ERROR, method = "one"),
                ),
            )
        assertEquals(
            """
            Mutation report
            Mutants: 3
              KILLED       1
              SURVIVED     0
              TIMEOUT      0
              NO_COVERAGE  0
              ERROR        2
            Score: 100.0%

            Class         Detected   Score
            com.acme.Foo       1/1  100.0%

            Errors (2)
            negate-conditionals:com.acme.Foo#two()V:0: java.lang.VerifyError: bad
            negate-conditionals:com.acme.Foo#one()V:0

            """.trimIndent(),
            render(report),
        )
    }

    @Test
    fun `only the first ten errors are listed`() {
        val errors = (0 until 12).map { result(ERROR, method = "m$it").copy(detail = "cause $it") }
        val text = render(MutationReport(errors))
        assertEquals(10, text.lines().count { it.startsWith("negate-conditionals:") })
        assertTrue("Errors (12)\n" in text, text)
        assertTrue(text.endsWith("... and 2 more\n"), text)
    }

    @Test
    fun `survivors are grouped by file, most first, with covering tests, hints and the top files to test`() {
        val report =
            MutationReport(
                listOf(
                    result(SURVIVED, "com.acme.N", line = null),
                    result(SURVIVED, "com.acme.B", line = 31, coveredBy = listOf("ATest", "CTest")),
                    result(SURVIVED, "com.acme.A", line = 5, coveredBy = listOf("CalcTest")),
                    result(SURVIVED, "com.acme.B", line = 30, operator = "conditionals-boundary")
                        .copy(coveredBy = listOf("BTest", "ATest", "CTest", "DTest")),
                    result(SURVIVED, "com.acme.C", line = 1, coveredBy = listOf("CTest")),
                ),
            )
        assertEquals(
            """
            Survivors (5 in 4 files)
            com/acme/B.kt  2 survivors
              line 30  conditionals-boundary  negated if  covered by BTest, ATest, CTest and 1 more
              line 31  negate-conditionals  negated if  covered by ATest, CTest
            com/acme/A.kt  1 survivor
              line 5  negate-conditionals  negated if  covered by CalcTest
            com/acme/C.kt  1 survivor
              line 1  negate-conditionals  negated if  covered by CTest
            com/acme/N.kt  1 survivor
              no line  negate-conditionals  negated if  covered by the whole suite

            Hints
              conditionals-boundary: no test checks the value exactly at the boundary
              negate-conditionals: no test checks what happens on both sides of the condition

            Next: add tests for B.kt (2 survivors), A.kt (1 survivor), C.kt (1 survivor)

            """.trimIndent(),
            "Survivors (" + render(report).substringAfter("Survivors ("),
        )
    }

    @Test
    fun `only the first ten files are listed, with hints for their operators only`() {
        val worst = listOf(result(SURVIVED, "com.acme.Z", line = 1), result(SURVIVED, "com.acme.Z", line = 2))
        val others =
            ('a'..'l').map {
                val operator = if (it < 'j') "negate-conditionals" else "arithmetic"
                result(SURVIVED, "com.acme.$it", operator = operator)
            }
        val text = render(MutationReport(worst + others))
        assertTrue("Survivors (14 in 13 files)\n" in text, text)
        assertEquals(10, text.lines().count { it.startsWith("com/acme/") }, text)
        assertTrue("com/acme/i.kt" in text && "com/acme/j.kt" !in text, text)
        assertTrue("... and 3 more files (3 survivors), see the HTML report\n" in text, text)
        assertTrue("arithmetic" !in text, text)
    }

    @Test
    fun `only the first five survivors of a file are listed`() {
        val text = render(MutationReport((1..7).map { result(SURVIVED, line = it) }))
        assertTrue("com/acme/Foo.kt  7 survivors\n" in text, text)
        assertEquals(5, text.lines().count { it.startsWith("  line ") }, text)
        assertTrue(
            "  line 5  negate-conditionals  negated if  covered by the whole suite\n  ... and 2 more\n" in text,
            text,
        )
    }

    @Test
    fun `a survivor with no covering test class named has no covered-by clause`() {
        val text = render(MutationReport(listOf(result(SURVIVED, coveredBy = emptyList()))))
        assertTrue("  line 12  negate-conditionals  negated if\n" in text, text)
    }

    @Test
    fun `at most three covering test classes are named`() {
        val text = render(MutationReport(listOf(result(SURVIVED, coveredBy = listOf("A", "B", "C", "D", "E")))))
        assertTrue("negated if  covered by A, B, C and 2 more\n" in text, text)
    }
}
