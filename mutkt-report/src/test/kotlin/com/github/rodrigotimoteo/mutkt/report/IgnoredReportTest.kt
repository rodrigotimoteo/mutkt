package com.github.rodrigotimoteo.mutkt.report

import com.fasterxml.jackson.databind.ObjectMapper
import com.github.rodrigotimoteo.mutkt.domain.IgnoreSource
import com.github.rodrigotimoteo.mutkt.domain.IgnoredMutant
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IgnoredReportTest : ConsoleReportTestBase() {
    private val kept = result(MutantStatus.KILLED, line = 3)
    private val withReason = IgnoredMutant(result(MutantStatus.SURVIVED, line = 5).mutant, "cache key")
    private val bare = IgnoredMutant(result(MutantStatus.SURVIVED, line = 6, operator = "arithmetic").mutant)
    private val report = MutationReport(listOf(kept), ignored = listOf(withReason, bare))
    private val lines = (1..9).associate { ("com.acme.Foo" to it) to "line $it" }

    private fun json(report: MutationReport) =
        StringBuilder()
            .also { StrykerReportWriter(it, StringBuilder(), FakeSourceLookup(lines)).write(report) }
            .toString()

    @Test
    fun `the console and the Markdown report count the mutants the comments left out, when there are some`() {
        assertTrue("\nIgnored by comment: 2\n" in render(report), render(report))
        val markdown = StringBuilder().also { MarkdownReportWriter(it, FakeSourceLookup()).write(report) }.toString()
        assertTrue("\nIgnored by comment: 2\n" in markdown, markdown)
        assertFalse("Ignored by comment" in render(MutationReport(listOf(kept))))
    }

    @Test
    fun `the count names each mechanism that ignored some, and only those`() {
        val filed =
            IgnoredMutant(result(MutantStatus.SURVIVED, line = 7).mutant, "generated", IgnoreSource.EXCLUSION_FILE)
        val both = MutationReport(listOf(kept), ignored = listOf(withReason, bare, filed))
        val markdown = StringBuilder().also { MarkdownReportWriter(it, FakeSourceLookup()).write(both) }.toString()

        assertTrue("\nIgnored: 2 by comment, 1 by exclusion file\n" in render(both), render(both))
        assertTrue("\nIgnored: 2 by comment, 1 by exclusion file\n" in markdown, markdown)
        assertTrue("\nIgnored by exclusion file: 1\n" in render(MutationReport(listOf(kept), ignored = listOf(filed))))
    }

    @Test
    fun `generated sources are a third mechanism in the count and a reason in the JSON`() {
        val mutant = result(MutantStatus.SURVIVED, line = 7).mutant
        val generated = IgnoredMutant(mutant, "source marked @Generated", IgnoreSource.GENERATED_SOURCE)
        val alone = MutationReport(listOf(kept), ignored = listOf(generated))
        val all = MutationReport(listOf(kept), ignored = listOf(withReason, generated, generated))
        val markdown = StringBuilder().also { MarkdownReportWriter(it, FakeSourceLookup()).write(all) }.toString()

        assertTrue("\nIgnored as @Generated: 1\n" in render(alone), render(alone))
        assertTrue("\nIgnored: 1 by comment, 2 as @Generated\n" in render(all), render(all))
        assertTrue("\nIgnored: 1 by comment, 2 as @Generated\n" in markdown, markdown)
        assertTrue(Regex(""""statusReason"\s*:\s*"source marked @Generated"""").containsMatchIn(json(alone)))
    }

    @Test
    fun `the JSON statusReason of an excluded mutant is the row's reason`() {
        val filed =
            IgnoredMutant(result(MutantStatus.SURVIVED, line = 7).mutant, "generated", IgnoreSource.EXCLUSION_FILE)
        val text = json(MutationReport(listOf(kept), ignored = listOf(filed)))
        val ignored =
            ObjectMapper().readTree(text).get("files").flatMap { it.get("mutants") }.single {
                it.get("status").asText() ==
                    "Ignored"
            }

        assertEquals("generated", ignored.get("statusReason").asText())
    }

    @Test
    fun `ignored mutants are in no count and not in the score`() {
        val text = render(report)

        assertTrue("Mutants: 1\n" in text, text)
        assertTrue("Score: 100.0%" in text, text)
        assertEquals(1.0, report.score)
    }

    @Test
    fun `the JSON report lists ignored mutants with the reason, and validates against the schema`() {
        val text = json(report)
        val mutants = ObjectMapper().readTree(text).get("files").flatMap { it.get("mutants") }
        val ignored = mutants.filter { it.get("status").asText() == "Ignored" }

        val reasons =
            ignored.associate {
                it
                    .get("location")
                    .get("start")
                    .get("line")
                    .asInt() to
                    it.get("statusReason")?.asText()
            }
        assertEquals(mapOf(5 to "cache key", 6 to null), reasons)
        assertEquals(3, mutants.size)
        assertEquals(emptyList<String>(), SchemaValidator(schemaText()).validate(text))
        assertEquals(
            1,
            ObjectMapper()
                .readTree(text)
                .get("config")
                .get("killed")
                .asInt(),
        )
    }

    @Test
    fun `ignored mutants are listed with the others in line order`() {
        val later = result(MutantStatus.SURVIVED, line = 9)
        val text = json(MutationReport(listOf(later, kept), ignored = listOf(withReason)))
        val mutants = ObjectMapper().readTree(text).get("files").flatMap { it.get("mutants") }

        assertEquals(
            listOf(3, 5, 9),
            mutants.map {
                it
                    .get("location")
                    .get("start")
                    .get("line")
                    .asInt()
            },
        )
    }
}
