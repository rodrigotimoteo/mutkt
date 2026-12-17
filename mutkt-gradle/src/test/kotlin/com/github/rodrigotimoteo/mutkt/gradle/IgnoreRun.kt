package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.AnalysisConfig
import com.github.rodrigotimoteo.mutkt.application.ClassFilters
import com.github.rodrigotimoteo.mutkt.application.RunMutationAnalysis
import com.github.rodrigotimoteo.mutkt.application.parseExclusions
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
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds

/** One Kotlin source through the real compiler, generator, report writers and JUnit executor. */
internal class IgnoreRun(
    val report: MutationReport,
    val warnings: List<String>,
    val console: String,
    val json: String,
)

internal fun runIgnorePipeline(
    source: String,
    operators: Set<String> = emptySet(),
    exclusions: String = "",
): IgnoreRun {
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
                AnalysisConfig(
                    ClassFilters(),
                    TimeoutSetting(60.seconds),
                    parallelism = 2,
                    exclusions = parseExclusions(exclusions),
                ),
                sources = lookup,
            ).run(onWarning = { warnings += it })
        }
    dir.toFile().deleteRecursively()
    return IgnoreRun(report, warnings, console.toString(), json.toString())
}
