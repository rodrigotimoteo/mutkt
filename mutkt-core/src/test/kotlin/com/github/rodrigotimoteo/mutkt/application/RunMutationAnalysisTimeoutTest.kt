package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val KILLED = Outcome.Killed("a.FooTest.adds", KillKind.ASSERTION, "boom", TestId("a.FooTest"))

class RunMutationAnalysisTimeoutTest {
    private val m = mutant()

    // A baseline of 1 s gives the mutant 4 x 1 s + 4 s = 8 s.
    private fun run(
        executor: FakeExecutor,
        limit: Duration = 60.seconds,
        isDefault: Boolean = false,
        onDeadlineCap: (DeadlineCap) -> Unit = {},
    ): MutantResult =
        RunMutationAnalysis(
            FakeClassSource(listOf(classFile(m.className))),
            FakeGenerator(listOf(m)),
            FakeInstrumenter(),
            executor,
            RecordingWriter(),
            AnalysisConfig(ClassFilters(), TimeoutSetting(limit, isDefault), 1),
        ).run(onDeadlineCap).results.single()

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
            "Timed out twice, after 8.0 s (4 x 1.0 s of the whole suite + 4 s) and after 16.0 s on a rerun",
            result.detail,
        )
    }

    @Test
    fun `the baseline gets 5 times an explicit timeoutMs`() {
        val executor = executor(Outcome.Survived, baselineElapsed = 1.seconds)
        run(executor, limit = 2.minutes)
        assertEquals(listOf(10.minutes), executor.baselines.toList())
    }

    @Test
    fun `the baseline of a default timeoutMs gets 30 minutes, not 5 times the default`() {
        val executor = executor(Outcome.Survived, baselineElapsed = 400.seconds)
        run(executor, isDefault = true)
        assertEquals(listOf(30.minutes), executor.baselines.toList())
    }

    @Test
    fun `the rerun deadline stays within timeoutMs`() {
        val executor = executor(Outcome.Timeout, Outcome.Timeout)
        run(executor, limit = 10.seconds)
        assertEquals(listOf(8.seconds, 10.seconds), mutantDeadlines(executor))
    }

    @Test
    fun `a TIMEOUT at timeoutMs reruns at timeoutMs`() {
        val executor = executor(Outcome.Timeout, Outcome.Timeout, baselineElapsed = 2.seconds)
        val result = run(executor, limit = 7.seconds)
        assertEquals(listOf(7.seconds, 7.seconds), mutantDeadlines(executor))
        assertEquals(
            "Timed out twice, after 7.0 s (capped at timeoutMs = 7 s, configured) and after 7.0 s on a rerun",
            result.detail,
        )
    }

    @Test
    fun `a mutant whose tests take longer than timeoutMs on the original classes is an ERROR, never a TIMEOUT`() {
        val executor = executor(Outcome.Timeout, Outcome.Timeout, baselineElapsed = 200.seconds)
        val result = run(executor, limit = 120.seconds)
        assertEquals(
            MutantResult(
                m,
                MutantStatus.ERROR,
                "deadline capped below the tests' baseline time (timeoutMs = 120 s, tests need about 200 s)",
            ),
            result,
        )
        assertEquals(emptyList<Any>(), mutantDeadlines(executor))
    }

    @Test
    fun `the default timeoutMs grows with the tests, so a suite slower than it still runs its mutants`() {
        val executor = executor(Outcome.Survived, baselineElapsed = 84.seconds)
        val capped = mutableListOf<DeadlineCap>()
        val result = run(executor, isDefault = true, onDeadlineCap = capped::add)
        assertEquals(MutantStatus.SURVIVED, result.status)
        assertEquals(listOf(340.seconds), mutantDeadlines(executor))
        assertEquals(emptyList<DeadlineCap>(), capped)
    }

    @Test
    fun `the default timeoutMs still stops at 10 minutes, where the mutant is an ERROR`() {
        // The baseline's own deadline is 30 minutes, so a suite of 10 minutes gets to its mutants.
        val executor = executor(Outcome.Timeout, baselineElapsed = 10.minutes)
        val capped = mutableListOf<DeadlineCap>()
        val result = run(executor, isDefault = true, onDeadlineCap = capped::add)
        assertEquals(
            MutantResult(
                m,
                MutantStatus.ERROR,
                "deadline capped below the tests' baseline time (a default timeoutMs allows at most 600 s, " +
                    "tests need about 600 s)",
            ),
            result,
        )
        assertEquals(emptyList<Any>(), mutantDeadlines(executor))
        assertEquals(listOf(DeadlineCap(10.minutes, 10.minutes, 10.minutes * 4 + 4.seconds, isDefault = true)), capped)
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
        assertEquals(MutantResult(m, MutantStatus.ERROR, untrustedKill("a.FooTest.adds")), run(executor))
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
