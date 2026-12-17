package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.IgnoreSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The exclusion file through the real compiler, generator, report writers and JUnit executor. */
class ExclusionFileTest {
    private val rows =
        """
        # equivalent: the offset is zero by contract
        Calc | add | arithmetic | * | generated offset
        Calc | sub | * | 99 | no such line
        """.trimIndent()

    private val run by lazy { runIgnorePipeline(SOURCE, exclusions = rows) }

    @Test
    fun `a row drops the mutants of its method and operator, and the others keep running`() {
        val ignored = run.report.ignored

        assertEquals(listOf("add"), ignored.map { it.mutant.methodName })
        assertEquals(listOf("arithmetic"), ignored.map { "${it.mutant.operator}" })
        assertEquals(listOf(IgnoreSource.EXCLUSION_FILE), ignored.map { it.source })
        assertTrue(run.report.results.any { it.mutant.methodName == "add" }, "the return mutant of add still runs")
        assertTrue(run.report.results.any { it.mutant.methodName == "sub" })
    }

    @Test
    fun `the reason is in the JSON, the mechanism in the console, and a stale row warns`() {
        assertEquals(1, Regex(""""statusReason"\s*:\s*"generated offset"""").findAll(run.json).count())
        assertTrue("\nIgnored by exclusion file: 1\n" in run.console, run.console)
        assertEquals(listOf("exclusion at mutkt-exclusions.txt:3 matches no mutation site"), run.warnings)
    }

    @Test
    fun `an ignored mutant is out of the mutant count, as if its operator never had a site there`() {
        val without = runIgnorePipeline(SOURCE)

        assertEquals(without.report.results.size - 1, run.report.results.size)
        assertTrue(without.report.ignored.isEmpty())
        assertTrue("\nMutants: ${run.report.results.size}\n" in run.console, run.console)
    }

    private companion object {
        val SOURCE =
            """
            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            class Calc {
                fun add(a: Int, b: Int) = a + b
                fun sub(a: Int, b: Int) = a - b
            }

            class CalcTest {
                @Test fun t() {
                    assertEquals(3, Calc().add(1, 2))
                    assertEquals(-1, Calc().sub(1, 2))
                }
            }
            """.trimIndent()
    }
}
