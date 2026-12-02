package com.github.rodrigotimoteo.mutkt.report

import com.fasterxml.jackson.databind.ObjectMapper
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.domain.Sample
import com.github.rodrigotimoteo.mutkt.domain.TimeBudget
import com.github.rodrigotimoteo.mutkt.testing.FakeSourceLookup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class RunLimitsReportTest {
    private val op = OperatorId("negate-conditionals")
    private val results =
        listOf(MutantStatus.KILLED, MutantStatus.SURVIVED).mapIndexed { i, status ->
            val id = MutantId(op, "a.Foo", "m", "()V", i)
            MutantResult(Mutant(id, op, "a.Foo", "m", "()V", 3, "d", "Foo.kt"), status)
        }

    private fun console(report: MutationReport): String =
        StringBuilder().also { ConsoleReportWriter(it, FakeSourceLookup(emptyMap())).write(report) }.toString()

    private fun config(report: MutationReport): Map<*, *> {
        val json = StringBuilder()
        StrykerReportWriter(json, StringBuilder(), FileSourceLookup(listOf(Path.of(".")))).write(report)
        return ObjectMapper().readValue(json.toString(), Map::class.java)["config"] as Map<*, *>
    }

    @Test
    fun `a sample is named with its share, the mutants it saw and the ones it left out`() {
        val text = console(MutationReport(results, sample = Sample(0.2, 8)))

        assertTrue("Score: 50.0% (8 mutants left out by sampling)\n" in text, text)
        assertTrue("Sample: 20% of 10 mutants\n" in text, text)
        assertTrue("Sample: 12.5% of 10 mutants\n" in console(MutationReport(results, sample = Sample(0.125, 8))))
        assertTrue("1 mutant left out by sampling" in console(MutationReport(results, sample = Sample(0.9, 1))))
    }

    @Test
    fun `a spent budget says how many mutants were evaluated and a score line ignores the rest`() {
        val text = console(MutationReport(results, budget = TimeBudget(20.minutes, 8)))

        assertTrue("Time budget of 20 min spent: 2 of 10 mutants evaluated\n" in text, text)
        assertTrue("Score: 50.0%\n" in text, text)
        assertTrue(
            "Time budget of 90 s spent: 2 of 3 mutants evaluated" in
                console(MutationReport(results, budget = TimeBudget(90.seconds, 1))),
        )
    }

    @Test
    fun `a budget that was not spent and a plain run print neither line`() {
        val text = console(MutationReport(results, budget = TimeBudget(20.minutes, 0)))

        assertFalse("Time budget" in text || "Sample" in text, text)
    }

    @Test
    fun `the JSON config carries the sample and the budget`() {
        val config = config(MutationReport(results, sample = Sample(0.2, 8), budget = TimeBudget(20.minutes, 5)))

        assertEquals(0.2, config["sampleRatio"])
        assertEquals(8, config["sampledOut"])
        assertEquals(1_200_000, config["timeBudgetMs"])
        assertEquals(5, config["notEvaluated"])
        assertFalse(
            config(MutationReport(results)).keys.any {
                it in
                    setOf("sampleRatio", "timeBudgetMs", "notEvaluated")
            },
        )
    }
}
