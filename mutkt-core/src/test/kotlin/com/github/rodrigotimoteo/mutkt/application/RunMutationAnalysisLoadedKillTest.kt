package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

private val TIMED_OUT =
    Outcome.Killed(
        "a.FooTest.adds",
        KillKind.EXCEPTION,
        "java.util.concurrent.TimeoutException: adds() timed out after 1 second",
        TestId("a.FooTest"),
    )

// The test passes on the originals run alone, as confirmations are; only its time limit fails under load.
class RunMutationAnalysisLoadedKillTest {
    private val m = mutant()

    private fun run(vararg answers: Outcome): Pair<MutantResult, FakeExecutor> {
        val queue = ArrayDeque(answers.toList())
        val executor = FakeExecutor { queue.removeFirst() }
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile(m.className))),
                FakeGenerator(listOf(m)),
                FakeInstrumenter(),
                executor,
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(60.seconds), 1),
            ).run()
        return report.results.single() to executor
    }

    private fun FakeExecutor.mutantRuns() = received.count { it.second != m.className }

    @Test
    fun `a kill by a time limit that the mutant passes run alone survives`() {
        val (result, executor) = run(TIMED_OUT, Outcome.Survived)

        assertEquals(MutantStatus.SURVIVED, result.status)
        assertEquals(2, executor.mutantRuns())
    }

    @Test
    fun `a kill by a time limit that holds run alone stays a kill, confirmed as usual`() {
        val (result, executor) = run(TIMED_OUT, TIMED_OUT)

        assertEquals(MutantStatus.KILLED, result.status)
        assertEquals(2, executor.mutantRuns())
        assertEquals(1, executor.received.count { it.second == m.className })
    }

    @Test
    fun `a run alone that passes the deadline keeps the kill`() =
        assertEquals(MutantStatus.KILLED, run(TIMED_OUT, Outcome.Timeout).first.status)

    @Test
    fun `every kill by a time limit is run alone, not only the first of its class`() {
        val others = listOf(mutant(), mutant(ordinal = 1))
        val answers = mutableMapOf<Int, Int>()
        val executor =
            FakeExecutor {
                if (answers.merge(it.id.ordinal, 1, Int::plus) ==
                    1
                ) {
                    TIMED_OUT
                } else {
                    Outcome.Survived
                }
            }
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile(m.className))),
                FakeGenerator(others),
                FakeInstrumenter(),
                executor,
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(60.seconds), 1),
            ).run()

        assertEquals(listOf(MutantStatus.SURVIVED, MutantStatus.SURVIVED), report.results.map { it.status })
    }

    @Test
    fun `a kill by anything else is not run again`() {
        val assertion = TIMED_OUT.copy(cause = "org.opentest4j.AssertionFailedError: expected: <5> but was: <1>")
        val (result, executor) = run(assertion)

        assertEquals(MutantStatus.KILLED, result.status)
        assertEquals(1, executor.mutantRuns())
    }
}
