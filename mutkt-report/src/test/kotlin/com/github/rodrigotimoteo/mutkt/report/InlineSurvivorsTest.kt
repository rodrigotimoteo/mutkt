package com.github.rodrigotimoteo.mutkt.report

import com.fasterxml.jackson.databind.ObjectMapper
import com.github.rodrigotimoteo.mutkt.domain.InlinedSite
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.KILLED
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus.SURVIVED
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InlineSurvivorsTest {
    private val clamp = InlinedSite("util.UtilKt", "clampTo", "Util.kt", 12, 0)

    private fun copy(
        method: String,
        status: MutantStatus,
        inlined: InlinedSite? = clamp,
        coveredBy: List<String> = listOf("a.${method}Test"),
    ): MutantResult {
        val op = OperatorId("negate-conditionals")
        val id = MutantId(op, "a.Shop", method, "()V", 0)
        val mutant = Mutant(id, op, "a.Shop", method, "()V", 7, "if_icmple -> if_icmpgt", "Shop.kt", inlined)
        return MutantResult(mutant, status, coveredBy = coveredBy)
    }

    private val report =
        MutationReport(
            listOf(
                copy("total", SURVIVED),
                copy("sum", SURVIVED),
                copy("max", KILLED),
                copy("min", KILLED),
                copy("avg", KILLED),
            ),
        )
    private val summary =
        "clampTo line 12, negate-conditionals: survived in 2 of 5 calls (Shop.sum, Shop.total)"

    private fun console(report: MutationReport): String =
        StringBuilder()
            .also {
                ConsoleReportWriter(
                    it,
                    FakeSourceLookup(mapOf(("util.UtilKt" to 12) to "if (x > max)")),
                ).write(report)
            }.toString()

    @Test
    fun `the console lists the surviving copies of a site once, under the file of the function`() {
        val text = console(report)

        assertTrue("Survivors (2 in 1 file)\nutil/Util.kt  2 survivors\n" in text, text)
        assertTrue(
            "  $summary  if_icmple -> if_icmpgt  covered by a.sumTest, a.totalTest\n" +
                "    >   12 | if (x > max)\n" in text,
            text,
        )
        assertFalse("Shop.kt" in text, text)
    }

    @Test
    fun `calls of one method are counted apart and at most three callers are named`() {
        val results = (1..2).map { copy("total", SURVIVED).atOrdinal(it) }
        val others = listOf("a", "b", "c").map { copy(it, SURVIVED) }
        val text = console(MutationReport(results + others))

        assertTrue("survived in 5 of 5 calls (Shop.a, Shop.b, Shop.c and 1 more)" in text, text)
        assertTrue("survived in 2 of 2 calls (Shop.total x2)" in console(MutationReport(results)), text)
    }

    private fun MutantResult.atOrdinal(ordinal: Int): MutantResult =
        copy(mutant = mutant.copy(id = mutant.id.copy(ordinal = ordinal)))

    @Test
    fun `a site with one copy and code without a site are listed as they are`() {
        val text = console(MutationReport(listOf(copy("total", SURVIVED), copy("sum", SURVIVED, inlined = null))))

        assertTrue("a/Shop.kt  2 survivors" in text, text)
        assertFalse("calls" in text, text)
    }

    @Test
    fun `sites that differ in function or index are not grouped`() {
        val results =
            listOf(
                copy("total", SURVIVED),
                copy("sum", SURVIVED, clamp.copy(index = 1)),
                copy("max", SURVIVED, clamp.copy(function = "other")),
            )

        assertFalse("calls" in console(MutationReport(results)))
    }

    @Test
    fun `the markdown page lists the surviving copies of a site once`() {
        val text =
            StringBuilder().also { MarkdownReportWriter(it, FakeSourceLookup()).write(report) }.toString()

        assertTrue("#### `util/Util.kt` (2 survivors)" in text, text)
        assertTrue(
            "- $summary · `if_icmple -> if_icmpgt` · covered by `a.sumTest`, `a.totalTest`\n" in text,
            text,
        )
    }

    @Test
    fun `the HTML page says on each copy how the site fared and the JSON keeps the copies as they are`() {
        val json = StringBuilder()
        val html = StringBuilder()
        StrykerReportWriter(json, html, FakeSourceLookup()).write(report)

        val mutants = ObjectMapper().readTree(json.toString()).at("/files/a~1Shop.kt/mutants")
        assertEquals(5, mutants.size())
        assertFalse("survived in" in json, json.toString())
        assertEquals(2, html.split("Inline function $summary").size - 1)
    }
}
