package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.TestCoverage
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisAbortTest {
    private val m = mutant()
    private val history = MemoryHistory()

    private fun run(
        outcome: Outcome,
        baselineAborted: Map<String, Int> = emptyMap(),
        coverage: Coverage? = null,
    ): MutationReport {
        val probe = Probe(m.className, 0)
        val fingerprint =
            RunFingerprint(
                "0.5.0",
                emptySet(),
                emptySet(),
                emptySet(),
                emptySet(),
                20.seconds,
                1,
                emptyList(),
                "21",
                "/p",
                emptyMap(),
                emptyMap(),
                emptySet(),
                emptySet(),
            )
        return RunMutationAnalysis(
            FakeClassSource(listOf(classFile(m.className))),
            FakeGenerator(listOf(m)),
            FakeInstrumenter(mapOf(m.id to probe)),
            FakeExecutor(coverage = coverage, baselineAborted = baselineAborted, behavior = { outcome }),
            RecordingWriter(),
            AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1),
            HistoryReuse(history, fingerprint, FakeClassSource(emptyList()), emptyMap()),
        ).run()
    }

    @Test
    fun `a survivor of the whole suite carries the tests the baseline cut short`() {
        val report = run(Outcome.Survived, mapOf("a.ATest" to 2, "a.BTest" to 1))

        assertEquals(MutantStatus.SURVIVED, report.results.single().status)
        assertEquals(mapOf("a.ATest" to 2, "a.BTest" to 1), report.results.single().aborted)
        assertEquals(3, report.baselineAborted)
    }

    @Test
    fun `a run cut short by a mutant's failed assumption survives and says so`() {
        val result = run(Outcome.Aborted(mapOf("a.ATest" to 1))).results.single()

        assertEquals(MutantStatus.SURVIVED to mapOf("a.ATest" to 1), result.status to result.aborted)
    }

    private val reached =
        Coverage(listOf(TestCoverage(TestId("a.ATest"), setOf(Probe(m.className, 0)), 1.seconds)), emptySet())

    private val cutShort = Outcome.Aborted(mapOf("a.ATest" to 2), ran = false)

    @Test
    fun `a mutant that cuts every selected test short before it starts survives and says so`() =
        listOf(null, reached).forEach { coverage ->
            val result = run(cutShort, coverage = coverage).results.single()

            assertEquals(MutantStatus.SURVIVED to mapOf("a.ATest" to 2), result.status to result.aborted)
            assertEquals("Every test selected for this mutant was skipped or disabled", result.detail)
        }

    @Test
    fun `a mutant whose covering class the baseline already cut short stays uncovered with its classes and counts`() {
        val result = run(cutShort, mapOf("a.ATest" to 1), reached).results.single()

        assertEquals(MutantStatus.NO_COVERAGE to mapOf("a.ATest" to 2), result.status to result.aborted)
        assertEquals(listOf("a.ATest"), result.coveredBy)
        assertEquals(null, result.detail)
    }

    @Test
    fun `a class the baseline cut short that does not cover the mutant does not hide its skip`() {
        val result = run(cutShort, mapOf("a.BTest" to 1), reached).results.single()

        assertEquals(MutantStatus.SURVIVED, result.status)
    }

    @Test
    fun `a mutant that disables every selected test survives and is not kept`() {
        val result = run(Outcome.Aborted(emptyMap(), ran = false)).results.single()

        assertEquals(MutantStatus.SURVIVED, result.status)
        assertEquals(emptyList<MutantStatus>(), kept())
    }

    private fun kept() =
        history.written
            .last()
            .entries
            .map { it.status }

    @Test
    fun `a survivor whose run or baseline skipped tests is not kept, as the history key cannot see what gates them`() {
        run(Outcome.Aborted(mapOf("a.ATest" to 1)))
        assertEquals(emptyList<MutantStatus>(), kept())

        run(Outcome.Survived, mapOf("a.BTest" to 1))
        assertEquals(emptyList<MutantStatus>(), kept())
    }

    @Test
    fun `a stored survivor is reused once more when tests start to be skipped, and then dropped`() {
        run(Outcome.Survived)
        assertEquals(listOf(MutantStatus.SURVIVED), kept())

        val reused = run(Outcome.Survived, mapOf("a.BTest" to 1)).results.single()

        assertEquals(true to mapOf("a.BTest" to 1), reused.reused to reused.aborted)
        assertEquals(emptyList<MutantStatus>(), kept())
    }

    @Test
    fun `a kill is kept whatever was skipped`() {
        run(Outcome.Killed("a.ATest.a", KillKind.ASSERTION), mapOf("a.BTest" to 1))

        assertEquals(listOf(MutantStatus.KILLED), kept())
    }

    private fun green(
        aborted: Map<String, Int>,
        coverage: Coverage? = null,
    ) = GreenBaseline(1.seconds, coverage, aborted = aborted)

    @Test
    fun `only the covering classes count against a survivor, each once`() {
        val survivor =
            MutantResult(m, MutantStatus.SURVIVED, coveredBy = listOf("a.ATest"), aborted = mapOf("a.ATest" to 1))

        val result = survivor.withBaselineAborts(green(mapOf("a.ATest" to 2, "a.BTest" to 5)))

        assertEquals(mapOf("a.ATest" to 2), result.aborted)
    }

    @Test
    fun `an uncovered mutant carries every test the baseline cut short, a killed one none`() {
        val baseline = green(mapOf("a.ATest" to 2))
        val uncovered = MutantResult(m, MutantStatus.NO_COVERAGE, coveredBy = emptyList())
        val killed = MutantResult(m, MutantStatus.KILLED, killedBy = "a.ATest.a")

        assertEquals(mapOf("a.ATest" to 2), uncovered.withBaselineAborts(baseline).aborted)
        assertEquals(emptyMap<String, Int>(), killed.withBaselineAborts(baseline).aborted)
    }

    @Test
    fun `an uncovered mutant counts no skipped test when coverage is known`() {
        val known = green(mapOf("a.ATest" to 2), Coverage(emptyList(), emptySet()))
        val uncovered =
            MutantResult(m, MutantStatus.NO_COVERAGE, coveredBy = emptyList(), aborted = mapOf("a.ATest" to 1))

        assertEquals(emptyMap<String, Int>(), uncovered.withBaselineAborts(known).aborted)
    }
}
