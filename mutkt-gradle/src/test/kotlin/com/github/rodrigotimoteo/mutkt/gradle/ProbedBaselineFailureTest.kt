package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.AnalysisConfig
import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.RunMutationAnalysis
import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.AsmCoverageInstrumenter
import com.github.rodrigotimoteo.mutkt.asm.AsmMutantGenerator
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.junit.JUnitTestExecutor
import com.github.rodrigotimoteo.mutkt.junit.PROBE_REGISTRY
import com.github.rodrigotimoteo.mutkt.report.ConsoleReportWriter
import com.github.rodrigotimoteo.mutkt.report.FileSourceLookup
import com.github.rodrigotimoteo.mutkt.testing.FakeClassSource
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

/** A test class that fails only on the probed classes, through the real instrumenter and JUnit executor. */
class ProbedBaselineFailureTest {
    @Test
    fun `a test class red only on probed classes is left out while the others keep their coverage`() {
        val compiled = compileKotlin(SOURCE, inheritClassPath = true).map { ClassFile(it.key, it.value) }
        val (tests, production) = compiled.partition { it.name.endsWith("Test") }
        val warnings = mutableListOf<String>()
        val report =
            JUnitTestExecutor(production, tests, runtimeJars()).use { executor ->
                RunMutationAnalysis(
                    FakeClassSource(production),
                    AsmMutantGenerator(::error, ::systemClass),
                    AsmCoverageInstrumenter(PROBE_REGISTRY, ::systemClass),
                    executor,
                    ConsoleReportWriter(StringBuilder(), FileSourceLookup(emptyList())),
                    AnalysisConfig(ClassFilters(), TimeoutSetting(60.seconds), parallelism = 2),
                ).run(onWarning = { warnings += it })
            }

        val (calc, clock) = report.results.partition { it.mutant.className == "Calc" }
        assertTrue(calc.isNotEmpty() && clock.isNotEmpty(), report.results.toString())
        assertTrue(calc.all { it.coveredBy == listOf("CalcTest") }, calc.toString())
        assertTrue(calc.any { it.status == MutantStatus.KILLED }, calc.toString())
        val leftOut =
            MutantStatus.ERROR to "reached only by test classes left out after failing in the baseline: ClockTest"
        assertEquals(setOf(leftOut), clock.map { it.status to it.detail }.toSet())
        assertTrue(report.results.none { it.killedBy.orEmpty().startsWith("ClockTest") }, report.results.toString())
        assertTrue("ClockTest" in warnings.single(), warnings.toString())
    }

    private companion object {
        // ClockTest stands in for a timing-sensitive test that the probes slow past its limit: it fails only when
        // Clock carries the probes' synthetic field.
        val SOURCE =
            """
            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Assertions.assertTrue
            import org.junit.jupiter.api.Test

            class Calc { fun add(a: Int, b: Int) = a + b }
            class Clock { fun tick(n: Int) = n + 1 }
            class CalcTest { @Test fun adds() { assertEquals(5, Calc().add(2, 3)) } }
            class ClockTest {
                @Test fun ticks() {
                    assertEquals(2, Clock().tick(1))
                    assertTrue(Clock::class.java.declaredFields.none { it.isSynthetic })
                }
            }
            """.trimIndent()
    }
}
