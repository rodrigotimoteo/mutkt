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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.time.Duration.Companion.seconds

/** The whole pipeline on what a class initialiser runs, the `lazy` bodies it creates included. */
class LazyCoverageTest {
    @ParameterizedTest
    // indy: kotlinc 2 compiles a lambda to a method of its class; class: kotlinc 1.x compiles it to a class of its own.
    @ValueSource(strings = ["indy", "class"])
    fun `code run from a class initialiser is NO_COVERAGE when the baseline never ran it`(lambdas: String) {
        val compiled =
            compileKotlin(SOURCE, inheritClassPath = true, kotlincArguments = listOf("-Xlambdas=$lambdas"))
                .map { ClassFile(it.key, it.value) }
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

        // VersionTest enters the companion, so its initialiser creates both lazies, but reads only `read`. Loading
        // Config calls ten, never twenty: code a class initialiser calls keeps a probe that names its tests.
        assertEquals(
            mapOf(6 to listOf(KILLED), 7 to listOf(NO_COVERAGE), 13 to listOf(KILLED), 14 to listOf(NO_COVERAGE)),
            report.results.groupBy({ it.mutant.line }, { it.status }),
        )
    }

    private companion object {
        val SOURCE =
            """
            import org.junit.jupiter.api.Assertions.assertEquals
            import org.junit.jupiter.api.Test

            class Version {
                companion object {
                    val read by lazy { two() + 1 }
                    val unread by lazy { two() * 3 }
                    fun two() = 2
                }
            }
            object Config {
                val value = if (System.getProperty("mutkt.unset") == null) ten() else twenty()
                private fun ten() = Version.two() + 8
                private fun twenty() = Version.two() * 10
            }
            class VersionTest {
                @Test fun reads() = assertEquals(3, Version.read)
                @Test fun twos() = assertEquals(2, Version.two())
                @Test fun configures() = assertEquals(10, Config.value)
            }
            """.trimIndent()
    }
}
