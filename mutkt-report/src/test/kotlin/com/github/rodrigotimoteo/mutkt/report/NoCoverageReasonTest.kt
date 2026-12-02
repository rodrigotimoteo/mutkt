package com.github.rodrigotimoteo.mutkt.report

import com.fasterxml.jackson.databind.ObjectMapper
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class NoCoverageReasonTest {
    @TempDir
    lateinit var dir: Path

    private fun result(
        status: MutantStatus,
        line: Int,
        description: String,
        coveredBy: List<String>?,
        file: String = "Calc",
    ): MutantResult {
        val op = OperatorId("negate-conditionals")
        val id = MutantId(op, "demo.$file", "max", "(II)I", description.hashCode().and(0xff))
        return MutantResult(
            Mutant(id, op, "demo.$file", "max", "(II)I", line, description, "$file.kt"),
            status,
            coveredBy = coveredBy,
        )
    }

    private fun reasons(vararg results: MutantResult): Map<String, String> {
        val out = StringBuilder()
        StrykerReportWriter(out, StringBuilder(), FileSourceLookup(listOf(dir))).write(MutationReport(results.toList()))
        return ObjectMapper()
            .readTree(out.toString())
            .get("files")
            .flatMap { it.get("mutants") }
            .associate { it.get("description").asText().substringBefore(" (") to it.get("statusReason").asText() }
    }

    @Test
    fun `a mutant beside a covered one on its line says only part of the line went unreached`() {
        val reasons =
            reasons(
                result(MutantStatus.SURVIVED, 7, "reached", listOf("demo.CalcTest")),
                result(MutantStatus.NO_COVERAGE, 7, "unreached", emptyList()),
            )

        assertEquals(
            "No test ran the branch or call this mutant changes; other code on this line did run",
            reasons["unreached"],
        )
    }

    @Test
    fun `a mutant alone on its line, or beside only uncovered ones, keeps the plain reason`() {
        val reasons =
            reasons(
                result(MutantStatus.NO_COVERAGE, 7, "alone", emptyList()),
                result(MutantStatus.NO_COVERAGE, 8, "first", emptyList()),
                result(MutantStatus.NO_COVERAGE, 8, "second", emptyList()),
                result(MutantStatus.SURVIVED, 9, "other line", listOf("demo.CalcTest")),
            )

        assertEquals("No test ran this code: add a test that calls it", reasons["alone"])
        assertEquals("No test ran this code: add a test that calls it", reasons["first"])
        assertEquals("No test ran this code: add a test that calls it", reasons["second"])
    }

    @Test
    fun `a mutant that ran every test class says nothing about its line being reached`() {
        val reasons =
            reasons(
                result(MutantStatus.SURVIVED, 7, "unknown", null),
                result(MutantStatus.NO_COVERAGE, 7, "unreached", emptyList()),
            )

        assertEquals("No test ran this code: add a test that calls it", reasons["unreached"])
    }

    @Test
    fun `a covered mutant on the same line number of another file does not count`() {
        val reasons =
            reasons(
                result(MutantStatus.SURVIVED, 7, "elsewhere", listOf("demo.CalcTest"), "Other"),
                result(MutantStatus.NO_COVERAGE, 7, "unreached", emptyList()),
            )

        assertEquals("No test ran this code: add a test that calls it", reasons["unreached"])
    }
}
