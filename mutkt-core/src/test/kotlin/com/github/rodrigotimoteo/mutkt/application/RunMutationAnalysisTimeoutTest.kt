package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val KILLED = Outcome.Killed("a.FooTest.adds", KillKind.ASSERTION, "boom", TestId("a.FooTest"))

class RunMutationAnalysisTimeoutTest {
    private val m = mutant()

    // A baseline of 1 s gives the mutant 4 x 1 s + 4 s = 8 s.
    private fun run(
        executor: FakeExecutor,
        limit: Duration = 60.seconds,
    ): MutantResult =
        RunMutationAnalysis(
            FakeClassSource(listOf(classFile(m.className))),
            FakeGenerator(listOf(m)),
            FakeInstrumenter(),
            executor,
            RecordingWriter(),
            AnalysisConfig(ClassFilters(), TimeoutSetting(limit), 1),
        ).run().results.single()

    // The mutant's runs answer [outcomes] in order: its run, then its rerun.
    private fun executor(
        vararg outcomes: Outcome,
        baselineElapsed: Duration = 1.seconds,
    ): FakeExecutor {
        val answers = ArrayDeque(outcomes.toList())
        return FakeExecutor(baselineElapsed = baselineElapsed) { answers.removeFirst() }
    }

    private fun mutantDeadlines(executor: FakeExecutor) =
        executor.received.filter { it.second != m.className }.map { it.third }

    @Test
    fun `a TIMEOUT reruns once, isolated, with the same tests and twice the deadline`() {
        val executor = executor(Outcome.Timeout, Outcome.Timeout)
        val result = run(executor)
        assertEquals(listOf(8.seconds, 16.seconds), mutantDeadlines(executor))
        assertEquals(listOf(m to null), executor.isolated.toList())
        assertEquals(MutantStatus.TIMEOUT, result.status)
        assertEquals(
            "Timed out twice, after 8.0 s (4x the whole suite + 4 s) and after 16.0 s on a rerun",
            result.detail,
        )
    }

    @Test
    fun `the rerun deadline stays within timeoutMs`() {
        val executor = executor(Outcome.Timeout, Outcome.Timeout)
        run(executor, limit = 10.seconds)
        assertEquals(listOf(8.seconds, 10.seconds), mutantDeadlines(executor))
    }

    @Test
    fun `a TIMEOUT at timeoutMs reruns at timeoutMs`() {
        val executor = executor(Outcome.Timeout, Outcome.Timeout, baselineElapsed = 1.seconds * 60)
        val result = run(executor, limit = 7.seconds)
        assertEquals(listOf(7.seconds, 7.seconds), mutantDeadlines(executor))
        assertEquals(
            "Timed out twice, after 7.0 s (capped at timeoutMs = 7 s, configured) and after 7.0 s on a rerun",
            result.detail,
        )
    }

    @Test
    fun `a TIMEOUT whose rerun passes survives`() =
        assertEquals(MutantResult(m, MutantStatus.SURVIVED), run(executor(Outcome.Timeout, Outcome.Survived)))

    @Test
    fun `a TIMEOUT whose rerun fails is killed by the rerun's failing test`() =
        assertEquals(
            MutantResult(m, MutantStatus.KILLED, killedBy = "a.FooTest.adds", killKind = KillKind.ASSERTION),
            run(executor(Outcome.Timeout, KILLED)),
        )

    @Test
    fun `a kill found by the rerun is confirmed on the original classes like any kill`() {
        val answers = ArrayDeque(listOf(Outcome.Timeout, KILLED))
        val executor = FakeExecutor(baselineElapsed = 1.seconds, original = { KILLED }) { answers.removeFirst() }
        assertEquals(MutantResult(m, MutantStatus.ERROR, "flaky test a.FooTest.adds"), run(executor))
    }

    @Test
    fun `a rerun that cannot run makes the mutant an ERROR with its cause`() {
        val answers = ArrayDeque(listOf<() -> Outcome>({ Outcome.Timeout }, { error("Cannot start forked test JVM") }))
        val executor = FakeExecutor(baselineElapsed = 1.seconds) { answers.removeFirst()() }
        assertEquals(MutantResult(m, MutantStatus.ERROR, "Cannot start forked test JVM"), run(executor))
    }

    @Test
    fun `only a TIMEOUT reruns`() =
        listOf(Outcome.Survived, Outcome.NoTests, Outcome.LoadError("x")).forEach { outcome ->
            val executor = executor(outcome)
            run(executor)
            assertEquals(listOf(8.seconds), mutantDeadlines(executor), "$outcome")
            assertEquals(emptyList<Any>(), executor.isolated.toList(), "$outcome")
        }
}
