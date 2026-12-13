package com.github.rodrigotimoteo.mutkt.report

import com.fasterxml.jackson.databind.ObjectMapper
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.domain.RunInfo
import com.github.rodrigotimoteo.mutkt.domain.Sample
import com.github.rodrigotimoteo.mutkt.domain.SampledOutClass
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path

class RunInfoReportTest {
    private val op = OperatorId("negate-conditionals")
    private val results =
        listOf(
            MutantResult(
                Mutant(MutantId(op, "a.Foo", "m", "()V", 0), op, "a.Foo", "m", "()V", 3, "d", "Foo.kt"),
                MutantStatus.KILLED,
            ),
        )
    private val info =
        RunInfo(
            mutktVersion = "0.7.0",
            gitCommit = "abc1234",
            engines = listOf("junit-jupiter", "junit-vintage"),
            variant = "debug",
            sampleRatio = 0.5,
            targetClasses = listOf("a.*", "b.**"),
            unmatchedTargets = listOf("b.**"),
        )
    private val sampledOut = listOf(SampledOutClass("a.Bar", "Bar.kt", 3), SampledOutClass("a.Bar\$Inner", "Bar.kt", 2))

    private fun console(report: MutationReport): String =
        StringBuilder().also { ConsoleReportWriter(it, FakeSourceLookup(emptyMap())).write(report) }.toString()

    private fun config(report: MutationReport): Map<*, *> {
        val json = StringBuilder()
        StrykerReportWriter(json, StringBuilder(), FileSourceLookup(listOf(Path.of(".")))).write(report)
        return ObjectMapper().readValue(json.toString(), Map::class.java)["config"] as Map<*, *>
    }

    @Test
    fun `the JSON config names the build, the settings and the globs that matched nothing`() {
        val config = config(MutationReport(results, info = info))

        assertEquals("0.7.0", config["mutktVersion"])
        assertEquals("abc1234", config["gitCommit"])
        assertEquals(listOf("junit-jupiter", "junit-vintage"), config["engines"])
        assertEquals("debug", config["variant"])
        assertEquals(0.5, config["sampleRatio"])
        assertEquals(listOf("a.*", "b.**"), config["targetClasses"])
        assertEquals(listOf("b.**"), config["unmatchedTargetClasses"])
    }

    @Test
    fun `a report without run info adds none of those entries`() {
        val keys = config(MutationReport(results)).keys

        assertFalse(
            keys.any {
                it in setOf("mutktVersion", "gitCommit", "engines", "variant", "targetClasses", "sampledOutByFile")
            },
            keys.toString(),
        )
    }

    @Test
    fun `sampled-out mutants are counted per file`() {
        val config = config(MutationReport(results, sample = Sample(0.5, 5), sampledOut = sampledOut))

        assertEquals(mapOf("a/Bar.kt" to 5), config["sampledOutByFile"])
        assertEquals(5, config["sampledOut"])
    }

    @Test
    fun `the console and Markdown headers name the build and the unmatched globs`() {
        val text = console(MutationReport(results, info = info))
        val markdown =
            StringBuilder()
                .also {
                    MarkdownReportWriter(
                        it,
                        FakeSourceLookup(emptyMap()),
                    ).write(MutationReport(results, info = info))
                }.toString()

        assertTrue(
            text.startsWith(
                "Mutation report\nRun: MutKt 0.7.0 (commit abc1234); " +
                    "engines junit-jupiter, junit-vintage; variant debug\n",
            ),
            text,
        )
        assertTrue("targetClasses matched no class: b.**\n" in text, text)
        assertTrue("Run: MutKt 0.7.0 (commit abc1234); engines" in markdown, markdown)
        assertTrue("targetClasses matched no class: b.**" in markdown, markdown)
    }

    @Test
    fun `a version alone, or no info at all, reads without a commit or a header`() {
        assertTrue("Run: MutKt 0.7.0\n" in console(MutationReport(results, info = RunInfo(mutktVersion = "0.7.0"))))
        assertFalse("Run:" in console(MutationReport(results)))
    }

    @Test
    fun `the console says how many classes had every mutant sampled out`() {
        val sample = Sample(0.5, 5)

        val text =
            console(
                MutationReport(
                    results,
                    sample = sample,
                    sampledOut =
                        sampledOut + SampledOutClass("a.Foo", "Foo.kt", 1),
                ),
            )

        assertTrue("Classes with every mutant sampled out: 2\n" in text, text)
        assertFalse("every mutant sampled out" in console(MutationReport(results, sample = sample)))
    }
}
