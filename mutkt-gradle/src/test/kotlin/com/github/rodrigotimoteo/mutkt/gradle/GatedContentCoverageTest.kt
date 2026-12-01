package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.AnalysisConfig
import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.RunMutationAnalysis
import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.asm.AsmCoverageInstrumenter
import com.github.rodrigotimoteo.mutkt.asm.AsmMutantGenerator
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.KILLED
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.NO_COVERAGE
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import com.github.rodrigotimoteo.mutkt.junit.JUnitTestExecutor
import com.github.rodrigotimoteo.mutkt.junit.PROBE_REGISTRY
import com.github.rodrigotimoteo.mutkt.testing.FakeClassSource
import com.github.rodrigotimoteo.mutkt.testing.FakeReportWriter
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

/** A test that hands its code to a library that skips it leaves that code without coverage, though the test passes. */
class GatedContentCoverageTest {
    @Test
    fun `code a passing test only passes to a function that never calls it is NO_COVERAGE`() {
        val compiled = compileKotlin(SOURCE, inheritClassPath = true).map { ClassFile(it.key, it.value) }
        val (tests, production) = compiled.partition { it.name.endsWith("Test") }

        val report =
            JUnitTestExecutor(production, tests, runtimeJars()).use { executor ->
                RunMutationAnalysis(
                    FakeClassSource(production),
                    AsmMutantGenerator(setOf("arithmetic"), ::error, ::systemClass),
                    AsmCoverageInstrumenter(PROBE_REGISTRY, ::systemClass),
                    executor,
                    FakeReportWriter(),
                    AnalysisConfig(ClassFilters(), TimeoutSetting(60.seconds), parallelism = 1),
                ).run()
            }

        // GatedTest passes but its content lambda never runs, as with a screenshot capture while its task is off, so
        // only DirectTest reaches the other button; no test reaches the gated one.
        assertEquals(
            mapOf(
                "gated" to listOf(NO_COVERAGE to emptyList<String>()),
                "direct" to listOf(KILLED to listOf("DirectTest")),
            ),
            report.results.groupBy(
                { if (it.mutant.line == GATED_LINE) "gated" else "direct" },
                { it.status to it.coveredBy },
            ),
        )
    }

    private companion object {
        const val GATED_LINE = 5

        val SOURCE =
            """
            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            object Buttons {
                fun gated(n: Int) = n + 1
                fun direct(n: Int) = n + 2
            }
            fun capture(content: () -> Unit) {
                if (System.getProperty("mutkt.capture") == null) return
                content()
            }
            class GatedTest {
                @Test fun renders() = capture { Buttons.gated(1) }
            }
            class DirectTest {
                @Test fun renders() = assertEquals(4, Buttons.direct(2))
            }
            """.trimIndent()
    }
}
