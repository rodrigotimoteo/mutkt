package com.github.rodrigotimoteo.mutkt.report

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

// INV-25 of docs/invariants.md: whatever the format, a report says the same about the same results.
class ReportAgreementTest {
    @TempDir
    lateinit var dir: Path

    private val schemaNames =
        mapOf(
            MutantStatus.KILLED to "Killed",
            MutantStatus.SURVIVED to "Survived",
            MutantStatus.TIMEOUT to "Timeout",
            MutantStatus.NO_COVERAGE to "NoCoverage",
            MutantStatus.ERROR to "RuntimeError",
        )

    private fun report(): MutationReport = fixtureReport(dir)

    private fun counts(report: MutationReport) =
        MutantStatus.entries.associateWith { status -> report.results.count { it.status == status } }

    private fun console(report: MutationReport) =
        StringBuilder().also { ConsoleReportWriter(it, FakeSourceLookup()).write(report) }.toString()

    private fun markdown(report: MutationReport) =
        StringBuilder().also { MarkdownReportWriter(it, FakeSourceLookup()).write(report) }.toString()

    private fun sarif(report: MutationReport) =
        StringBuilder().also { SarifReportWriter(it, null) { null }.write(report) }.toString()

    private fun stryker(report: MutationReport): Pair<String, String> {
        val json = StringBuilder()
        val html = StringBuilder()
        StrykerReportWriter(json, html, FileSourceLookup(listOf(dir))).write(report)
        return json.toString() to html.toString()
    }

    private fun JsonNode.mutants() = get("files").flatMap { it.get("mutants") }

    @Test
    fun `the console and the markdown page count every status as the results do`() {
        val report = report()
        val expected = counts(report)
        val console = console(report)
        val markdown = markdown(report)

        assertEquals(report.results.size, Regex("""Mutants: (\d+)""").find(console)!!.groupValues[1].toInt())
        expected.forEach { (status, count) ->
            val inConsole = Regex("""(?m)^ {2}${status.name}\s+(\d+)$""").find(console)!!.groupValues[1].toInt()
            val inMarkdown = Regex("""\| ${status.name} \| (\d+) \|""").find(markdown)!!.groupValues[1].toInt()
            assertEquals(count, inConsole, "console $status")
            assertEquals(count, inMarkdown, "markdown $status")
        }
    }

    @Test
    fun `the console and the markdown page print the score of the report`() {
        val report = report()

        assertTrue("Score: ${percent(report.score)}" in console(report), console(report))
        assertTrue("Score: **${percent(report.score)}**" in markdown(report), markdown(report))
    }

    @Test
    fun `the JSON report lists each mutant once, under its id and with the status it has`() {
        val report = report()
        val tree = ObjectMapper().readTree(stryker(report).first)
        val shown = tree.mutants().associate { it.get("id").asText() to it.get("status").asText() }

        assertEquals(report.results.size, tree.mutants().size)
        assertEquals(report.results.associate { "${it.mutant.id}" to schemaNames.getValue(it.status) }, shown)
    }

    @Test
    fun `the JSON config counts each status as the results do`() {
        val report = report()
        val config = ObjectMapper().readTree(stryker(report).first).get("config")
        val keys =
            mapOf(
                MutantStatus.KILLED to "killed",
                MutantStatus.TIMEOUT to "timedOut",
                MutantStatus.SURVIVED to "survived",
                MutantStatus.NO_COVERAGE to "noCoverage",
                MutantStatus.ERROR to "error",
            )

        assertEquals(counts(report), keys.mapValues { config.get(it.value).asInt() })
    }

    @Test
    fun `the HTML page holds the JSON report and so every mutant id`() {
        val report = report()
        val (json, html) = stryker(report)

        // The page escapes '<' so a source cannot end its script.
        assertTrue(json.trim().replace("<", "\\u003c") in html, "the page embeds the JSON document")
        report.results.forEach { assertTrue("${it.mutant.id}" in html, "${it.mutant.id}") }
    }

    @Test
    fun `the SARIF log has one result for each survivor and uncovered mutant and none for the others`() {
        val report = report()
        val results = ObjectMapper().readTree(sarif(report)).get("runs")[0].get("results")
        val shown =
            report.results.filter {
                it.status == MutantStatus.SURVIVED || it.status == MutantStatus.NO_COVERAGE
            }

        assertEquals(shown.size, results.size())
        assertEquals(
            shown.map { it.mutant.operator.value }.sorted(),
            results.map { it.get("ruleId").asText() }.sorted(),
        )
    }
}
