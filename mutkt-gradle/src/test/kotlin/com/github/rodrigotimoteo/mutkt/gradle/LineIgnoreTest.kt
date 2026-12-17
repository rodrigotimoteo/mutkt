package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.AnalysisConfig
import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.RunMutationAnalysis
import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.asm.AsmCoverageInstrumenter
import com.github.rodrigotimoteo.mutkt.asm.AsmMutantGenerator
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.junit.JUnitTestExecutor
import com.github.rodrigotimoteo.mutkt.junit.PROBE_REGISTRY
import com.github.rodrigotimoteo.mutkt.report.ConsoleReportWriter
import com.github.rodrigotimoteo.mutkt.report.FileSourceLookup
import com.github.rodrigotimoteo.mutkt.report.StrykerReportWriter
import com.github.rodrigotimoteo.mutkt.testing.FakeClassSource
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds

/** `// mutkt:ignore` comments through the real compiler, generator, report writers and JUnit executor. */
class LineIgnoreTest {
    private class Run(
        val report: MutationReport,
        val warnings: List<String>,
        val console: String,
        val json: String,
    )

    private fun run(
        source: String,
        operators: Set<String> = emptySet(),
    ): Run {
        val dir = Files.createTempDirectory("mutkt-ignore")
        Files.writeString(dir.resolve("Calc.kt"), source)
        val compiled = compileKotlin(source, inheritClassPath = true, fileName = "Calc.kt")
        val (tests, production) = compiled.map { ClassFile(it.key, it.value) }.partition { it.name.endsWith("Test") }
        val lookup = FileSourceLookup(listOf(dir))
        val console = StringBuilder()
        val json = StringBuilder()
        val writer =
            ConsoleReportWriter(console, lookup).let { first ->
                val second = StrykerReportWriter(json, StringBuilder(), lookup)
                object : ReportWriter {
                    override fun write(report: MutationReport) {
                        first.write(report)
                        second.write(report)
                    }
                }
            }
        val warnings = mutableListOf<String>()
        val report =
            JUnitTestExecutor(production, tests, runtimeJars()).use { executor ->
                RunMutationAnalysis(
                    FakeClassSource(production),
                    AsmMutantGenerator(operators, ::error, ::systemClass),
                    AsmCoverageInstrumenter(PROBE_REGISTRY, ::systemClass),
                    executor,
                    writer,
                    AnalysisConfig(ClassFilters(), TimeoutSetting(60.seconds), parallelism = 2),
                    sources = lookup,
                ).run(onWarning = { warnings += it })
            }
        dir.toFile().deleteRecursively()
        return Run(report, warnings, console.toString(), json.toString())
    }

    private fun Run.lineOf(
        source: String,
        text: String,
    ) = source.lines().indexOfFirst { text in it } + 1

    private fun Run.resultLines(method: String) =
        report.results.filter { it.mutant.methodName == method }.groupBy(
            { "${it.mutant.operator}" },
            { it.mutant.line },
        )

    private fun Run.ignoredLines(method: String) =
        report.ignored.filter { it.mutant.methodName == method }.groupBy(
            { "${it.mutant.operator}" },
            { it.mutant.line },
        )

    @Test
    fun `a line with the comment loses its mutants and the other lines keep theirs`() {
        val line = main.lineOf(SOURCE, "fun add")

        assertTrue(main.resultLines("add").isEmpty(), main.report.results.toString())
        assertEquals(mapOf("arithmetic" to listOf(line), "return-vals" to listOf(line)), main.ignoredLines("add"))
        assertEquals(setOf("arithmetic", "return-vals"), main.resultLines("sub").keys)
        assertEquals(main.report.results.size, main.report.results.count { it.mutant.methodName != "add" })
    }

    @Test
    fun `a comment naming an operator keeps the other operators of its line, and the reason is reported`() {
        val line = main.lineOf(SOURCE, "fun pick")

        assertEquals(mapOf("arithmetic" to listOf(line)), main.ignoredLines("pick"))
        assertEquals(
            "cache key",
            main.report.ignored
                .single { it.mutant.methodName == "pick" }
                .reason,
        )
        assertEquals(
            setOf("negate-conditionals", "conditionals-boundary", "return-vals"),
            main.resultLines("pick").keys,
        )
    }

    @Test
    fun `the console, the JSON report and the score treat ignored mutants as not run`() {
        val ignored = Regex(""""status"\s*:\s*"Ignored"""").findAll(main.json).count()
        val reasons = Regex(""""statusReason"\s*:\s*"cache key"""").findAll(main.json).count()

        assertEquals(main.report.ignored.size, ignored)
        assertEquals(1, reasons)
        assertTrue("\nIgnored by comment: ${main.report.ignored.size}\n" in main.console, main.console)
        assertTrue("\nMutants: ${main.report.results.size}\n" in main.console, main.console)
        assertEquals(emptyList<String>(), main.warnings)
    }

    // The mutant's line is where the compiler puts the bytecode: the first operand's line for an operator, the last
    // line for the return. The comment belongs on the line the report shows for the mutant.
    @Test
    fun `a multi-line expression is ignored through the line its mutant reports`() {
        val first =
            main.lineOf(SOURCE, "a +\n").takeIf { it > 0 } ?: SOURCE.lines().indexOfFirst { it.trim() == "a +" } + 1

        assertEquals(mapOf("arithmetic" to listOf(first)), main.resultLines("split"))
        assertEquals(mapOf("return-vals" to listOf(first + 1)), main.ignoredLines("split"))
        assertEquals(mapOf("arithmetic" to listOf(first + 3)), main.ignoredLines("split2"))
    }

    @Test
    fun `a comment with no site of its operators warns, unless the operators it names are off`() {
        val comment = STALE.lines().indexOfFirst { it.trim() == "// mutkt:ignore" } + 1
        val named = STALE.lines().indexOfFirst { "fun add" in it } + 1

        assertEquals(
            listOf(
                "mutkt:ignore at Calc.kt:$named matches no mutation site",
                "mutkt:ignore at Calc.kt:$comment matches no mutation site",
            ),
            run(STALE).warnings,
        )
        assertEquals(
            listOf("mutkt:ignore at Calc.kt:$comment matches no mutation site"),
            run(STALE, setOf("arithmetic")).warnings,
        )
    }

    // The copy's line is the call line (SMAP), so the comment on the call also ignores the inlined function's mutants.
    @Test
    fun `a comment on the call of a project inline function ignores the inlined copy`() {
        val run = run(INLINE)
        val call = INLINE.lines().indexOfFirst { "fun use" in it } + 1

        assertEquals(listOf(call, call), run.report.ignored.map { it.mutant.line })
        assertTrue(run.report.ignored.any { it.mutant.inlined != null })
        assertEquals(
            setOf("other"),
            run.report.results
                .map { it.mutant.methodName }
                .toSet(),
        )
    }

    private val main by lazy { run(SOURCE) }

    private companion object {
        val SOURCE =
            """
            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            class Calc {
                fun add(a: Int, b: Int) = a + b // mutkt:ignore
                fun sub(a: Int, b: Int) = a - b
                fun pick(a: Int, b: Int) = if (a > b) a + 1 else b // mutkt:ignore(arithmetic: cache key)
                fun split(a: Int, b: Int) =
                    a +
                        b // mutkt:ignore
                fun split2(a: Int, b: Int) =
                    a + // mutkt:ignore
                        b
            }

            class CalcTest {
                @Test fun t() {
                    assertEquals(3, Calc().add(1, 2))
                    assertEquals(-1, Calc().sub(1, 2))
                    assertEquals(2, Calc().pick(1, 2))
                    assertEquals(3, Calc().split(1, 2))
                    assertEquals(3, Calc().split2(1, 2))
                }
            }
            """.trimIndent()

        val INLINE =
            """
            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            inline fun twice(x: Int) = x + x

            class Calc {
                fun use(a: Int) = twice(a) // mutkt:ignore
                fun other(a: Int) = twice(a)
            }

            class CalcTest { @Test fun t() { assertEquals(2, Calc().use(1)); assertEquals(4, Calc().other(2)) } }
            """.trimIndent()

        val STALE =
            """
            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            class Calc {
                fun add(a: Int, b: Int) = a + b // mutkt:ignore(negate-conditionals)
                // mutkt:ignore
            }

            class CalcTest { @Test fun t() { assertEquals(3, Calc().add(1, 2)) } }
            """.trimIndent()
    }
}
