package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.Sample
import com.github.rodrigotimoteo.mutkt.domain.TimeBudget
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private class FakeClock : TimeSource {
    var now = Duration.ZERO

    override fun markNow(): TimeMark =
        object : TimeMark {
            private val at = now

            override fun elapsedNow() = now - at
        }
}

// Each mutant takes a minute on the fake clock; one thread, so the order they start in is the order they run in.
class RunMutationAnalysisBudgetTest {
    private val clock = FakeClock()
    private val history = MemoryHistory()
    private val fingerprint =
        RunFingerprint(
            "0.7.0",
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
    private val six = (0 until 6).map { mutant(className = if (it < 4) "a.A" else "a.B", ordinal = it) }

    private fun run(
        mutants: List<Mutant> = six,
        sampleRatio: Double? = null,
        timeBudget: Duration? = null,
        withHistory: Boolean = false,
    ): Pair<MutationReport, List<Mutant>> {
        val ran = mutableListOf<Mutant>()
        val executor =
            FakeExecutor {
                ran += it
                clock.now += 1.minutes
                if (it.id.ordinal == 0) Outcome.Killed("t", KillKind.ASSERTION) else Outcome.Survived
            }
        val reuse = HistoryReuse(history, fingerprint, FakeClassSource(emptyList()), emptyMap())
        val report =
            RunMutationAnalysis(
                FakeClassSource(mutants.map { it.className }.distinct().map(::classFile)),
                FakeGenerator(mutants),
                FakeInstrumenter(),
                executor,
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1, null, sampleRatio, timeBudget),
                reuse.takeIf { withHistory },
                clock,
            ).run()
        return report to ran
    }

    @Test
    fun `a sample runs only the kept mutants and counts the ones left out`() {
        val (report, ran) = run(sampleRatio = 0.5)

        assertEquals(3, report.results.size)
        assertEquals(ran.toSet(), report.results.map { it.mutant }.toSet())
        assertEquals(Sample(0.5, 3), report.sample)
        assertNull(report.budget)
    }

    @Test
    fun `a sample of the whole leaves nothing out and reports none`() {
        val (report, _) = run(sampleRatio = 1.0)

        assertEquals(6, report.results.size)
        assertNull(report.sample)
    }

    @Test
    fun `the same code gives the same sample on every run`() {
        assertEquals(run(sampleRatio = 0.5).second, run(sampleRatio = 0.5).second)
    }

    @Test
    fun `results of a sample stay valid in the history of the next run`() {
        val first = run(sampleRatio = 0.5, withHistory = true)
        val second = run(sampleRatio = 0.5, withHistory = true)

        assertEquals(3, first.second.size)
        assertEquals(emptyList<Mutant>(), second.second)
        assertEquals(3, second.first.reused)
    }

    @Test
    fun `the budget stops starting mutants once it is spent and leaves them out of the score`() {
        val (report, ran) = run(timeBudget = 3.minutes)

        assertEquals(3, ran.size)
        assertEquals(3, report.results.size)
        assertEquals(TimeBudget(3.minutes, 3), report.budget)
        assertEquals(1.0 / 3, report.score)
        assertEquals(0, report.results.count { it.status == MutantStatus.NO_COVERAGE })
    }

    @Test
    fun `a budget runs the classes in turn so a partial run covers them evenly`() {
        val (report, ran) = run(timeBudget = 3.minutes)

        assertEquals(listOf("a.A", "a.B", "a.A"), ran.map { it.className })
        assertEquals(six.filter { it in ran }, report.results.map { it.mutant })
    }

    @Test
    fun `a budget that is not spent evaluates everything`() {
        val (report, ran) = run(timeBudget = 60.minutes)

        assertEquals(6, ran.size)
        assertEquals(TimeBudget(60.minutes, 0), report.budget)
    }

    @Test
    fun `mutants left unstarted keep their stored result for the next run`() {
        val first = run(timeBudget = 2.minutes, withHistory = true)
        val second = run(withHistory = true)

        assertEquals(2, first.second.size)
        assertEquals(2, second.first.reused)
        assertEquals(4, second.second.size)
    }

    @Test
    fun `a sample and a budget combine`() {
        val (report, ran) = run(sampleRatio = 0.5, timeBudget = 2.minutes)

        assertEquals(2, ran.size)
        assertEquals(Sample(0.5, 3), report.sample)
        assertEquals(TimeBudget(2.minutes, 1), report.budget)
    }

    // One mutant whose every run takes the whole budget: what would run next does not, and the mutant is left out.
    private fun runSlow(vararg answers: Outcome): Pair<MutationReport, FakeExecutor> {
        val queue = ArrayDeque(answers.toList())
        val executor =
            FakeExecutor {
                clock.now += 1.minutes
                queue.removeFirst()
            }
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.A"))),
                FakeGenerator(listOf(six.first())),
                FakeInstrumenter(),
                executor,
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1, timeBudget = 1.minutes),
                clock = clock,
            ).run()
        return report to executor
    }

    @Test
    fun `a TIMEOUT is not rerun once the budget is spent and the mutant is not evaluated`() {
        val (report, executor) = runSlow(Outcome.Timeout)

        assertEquals(emptyList<Any>(), report.results)
        assertEquals(TimeBudget(1.minutes, 1), report.budget)
        assertEquals(1, executor.received.size)
    }

    @Test
    fun `a kill is not confirmed once the budget is spent and the mutant is not evaluated, never killed`() {
        val kill = Outcome.Killed("t", KillKind.ASSERTION, "boom", TestId("a.ATest"))
        val (report, executor) = runSlow(kill)

        assertEquals(emptyList<Any>(), report.results)
        assertEquals(TimeBudget(1.minutes, 1), report.budget)
        assertEquals(1, executor.received.size)
    }

    @Test
    fun `a survivor whose run outlasted the budget still counts`() {
        val (report, _) = runSlow(Outcome.Survived)

        assertEquals(listOf(MutantStatus.SURVIVED), report.results.map { it.status })
    }

    @Test
    fun `a ratio outside 0 to 1 and a budget that is not positive are refused`() {
        val filters = ClassFilters()
        val timeout = TimeoutSetting(7.seconds)

        listOf(0.0, -0.5, 1.5).forEach {
            assertEquals(
                "sampleRatio must be above 0 and at most 1: $it",
                assertThrows(IllegalArgumentException::class.java) {
                    AnalysisConfig(filters, timeout, 1, sampleRatio = it)
                }.message,
            )
        }
        assertThrows(
            IllegalArgumentException::class.java,
        ) { AnalysisConfig(filters, timeout, 1, timeBudget = Duration.ZERO) }
    }
}
