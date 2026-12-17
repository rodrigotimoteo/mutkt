package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.RunSteps
import com.github.rodrigotimoteo.mutkt.application.port.TestCoverage
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// Each mutant's run moves the fake clock by a known time, and the baseline gives its tests known times.
class RunMutationAnalysisOverheadTest {
    private val clock = FakeClock()
    private val add = mutant(method = "add")
    private val sub = mutant(method = "sub")
    private val other = mutant(className = "a.Bar", method = "other")
    private val probes = mapOf(add.id to Probe("a.Foo", 0), sub.id to Probe("a.Foo", 1))
    private var runTime = mapOf(add to 4.seconds, sub to 2.seconds, other to 5.seconds)

    private val killed = Outcome.Killed("ATest.t", KillKind.ASSERTION, "boom", TestId("ATest"))

    // ATest reaches add, BTest reaches both; a.Bar has no probe, so `other` runs the whole suite.
    private val coverage =
        Coverage(
            listOf(
                TestCoverage(TestId("ATest"), setOf(Probe("a.Foo", 0)), 1.seconds, setOf("a.Foo")),
                TestCoverage(
                    TestId("BTest"),
                    setOf(Probe("a.Foo", 0), Probe("a.Foo", 1)),
                    500.milliseconds,
                    setOf("a.Foo"),
                ),
                TestCoverage(TestId("CTest"), emptySet(), 1.seconds),
            ),
            emptySet(),
        )

    private fun executions(
        executor: (behavior: (Mutant) -> Outcome) -> FakeExecutor,
        outcome: (Mutant) -> Outcome = { Outcome.Survived },
    ): Executions = timings(executor, outcome).executions

    private fun timings(
        executor: (behavior: (Mutant) -> Outcome) -> FakeExecutor,
        outcome: (Mutant) -> Outcome = { Outcome.Survived },
    ): RunTimings {
        var timings: RunTimings? = null
        RunMutationAnalysis(
            FakeClassSource(listOf("a.Foo", "a.Bar").map(::classFile)),
            FakeGenerator(listOf(add, sub, other)),
            FakeInstrumenter(probes, probed = listOf("a.Foo")),
            executor {
                clock.now += runTime.getValue(it)
                outcome(it)
            },
            RecordingWriter(),
            AnalysisConfig(ClassFilters(), TimeoutSetting(20.seconds), 1),
            clock = clock,
        ).run(onWarning = {}, onTimings = { timings = it })
        return checkNotNull(timings)
    }

    @Test
    fun `sums the run time and the baseline time of the selected tests over the mutant runs`() {
        val counts = executions({ FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage, behavior = it) })

        // add runs ATest and BTest (1.5 s), sub BTest (0.5 s), other the whole suite (3 s).
        assertEquals(Executions(1, 3, 0, 3, 11.seconds, 5.seconds), counts)
    }

    @Test
    fun `a kill stops early and a timeout waits for its deadline, so neither is counted`() {
        // The kill ends after 0.5 s although its tests took 1.5 s.
        runTime = runTime + (add to 500.milliseconds)
        val counts =
            executions(
                { FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage, behavior = it) },
                {
                    when (it) {
                        add -> killed
                        sub -> Outcome.Timeout
                        else -> Outcome.Survived
                    }
                },
            )

        // sub runs twice, both end in a timeout, and the kill is confirmed once: 4 runs, only other (3 s) counted.
        assertEquals(Executions(1, 4, 1, 1, 5.seconds, 3.seconds), counts)
    }

    @Test
    fun `an aborted run and one no test exercised are not counted`() {
        val counts =
            executions(
                { FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage, behavior = it) },
                {
                    when (it) {
                        sub -> Outcome.Aborted(emptyMap())
                        other -> Outcome.NoTests
                        else -> Outcome.Survived
                    }
                },
            )

        // Only add survived, running ATest and BTest (1.5 s) in 4 s.
        assertEquals(Executions(1, 3, 0, 1, 4.seconds, 1500.milliseconds), counts)
    }

    @Test
    fun `a mutant run on the suite without the left-out classes has no baseline time and is left out`() {
        val failing = Outcome.Killed("BTest.t", KillKind.ASSERTION, "too slow", TestId("BTest"))
        val counts =
            executions({
                FakeExecutor(
                    baselineElapsed = 3.seconds,
                    coverage = coverage,
                    instrumentedBaseline = { failing },
                    probedFailures = listOf(failing),
                    behavior = it,
                )
            })

        // The baseline ran twice, on probed and on original classes. add runs ATest (1 s); sub is reached only by
        // BTest, left out; other runs ATest and CTest, of unknown time.
        assertEquals(Executions(2, 2, 0, 1, 4.seconds, 1.seconds), counts)
    }

    // Each mutant's steps are its run time in milliseconds times a different factor per step.
    private fun stepsOf(mutant: Mutant): RunSteps {
        val time = runTime.getValue(mutant)
        return RunSteps(time, time * 2, time * 3, time * 4)
    }

    @Test
    fun `sums the steps of the survivors with a known test time and leaves a killed run's out`() {
        runTime = runTime + (add to 500.milliseconds)
        val timings =
            timings(
                { FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage, behavior = it, steps = ::stepsOf) },
                { if (it == add) killed else Outcome.Survived },
            )

        // Only sub (2 s) and other (5 s) count: 7000 ms of steps in the ratio 1:2:3:4.
        assertEquals(RunSteps(7.seconds, 14.seconds, 21.seconds, 28.seconds), timings.executions.steps)
    }

    @Test
    fun `a run without steps adds none`() {
        val counts = executions({ FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage, behavior = it) })

        assertEquals(RunSteps.NONE, counts.steps)
    }

    @Test
    fun `a timeout rerun that survives counts its own steps once and the timed out run's not at all`() {
        var first = true
        val timedOut = RunSteps(9.seconds, 9.seconds, 9.seconds, 9.seconds)
        val rerun = RunSteps(1.seconds, 2.seconds, 3.seconds, 4.seconds)
        val timings =
            timings(
                {
                    FakeExecutor(
                        baselineElapsed = 3.seconds,
                        coverage = coverage,
                        steps = { if (it == sub) timedOut else RunSteps.NONE },
                        isolatedSteps = rerun,
                        behavior = it,
                    )
                },
                { if (it == sub && first.also { _ -> first = false }) Outcome.Timeout else Outcome.Survived },
            )

        assertEquals(rerun, timings.executions.steps)
    }
}
