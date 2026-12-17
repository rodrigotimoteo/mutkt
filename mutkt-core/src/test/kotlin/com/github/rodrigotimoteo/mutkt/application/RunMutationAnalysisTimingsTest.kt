package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val KILLED = Outcome.Killed("a.FooTest.adds", KillKind.ASSERTION, "boom", TestId("a.FooTest"))

// Every port call moves the fake clock by a known step, so each phase has a known length.
class RunMutationAnalysisTimingsTest {
    private val clock = FakeClock()
    private val timings = mutableListOf<RunTimings>()

    private fun step(by: Duration) = { clock.now += by }

    private val executor =
        FakeExecutor(
            baseline = {
                clock.now += 10.seconds
                Outcome.Survived
            },
            original = {
                clock.now += 4.seconds
                Outcome.Survived
            },
            behavior = {
                clock.now += 3.seconds
                when (it.id.ordinal) {
                    0 -> KILLED
                    1 -> Outcome.Timeout
                    else -> Outcome.Survived
                }
            },
        )

    // The run time on the clock, report included.
    private fun run(mutants: List<Mutant>): Duration {
        val at = clock.markNow()
        RunMutationAnalysis(
            FakeClassSource(listOf(classFile("a.Foo")), step(1.seconds)),
            FakeGenerator(mutants, onDiscover = step(2.seconds)),
            FakeInstrumenter(onInstrument = step(3.seconds)),
            executor,
            RecordingWriter(step(1.seconds)),
            AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1),
            clock = clock,
        ).run(onTimings = { timings += it })
        return at.elapsedNow()
    }

    private val three = (0 until 3).map { mutant(ordinal = it) }

    @Test
    fun `reports every phase once, in order, and none negative`() {
        run(three)
        assertEquals(1, timings.size)
        assertEquals(
            Phase.entries,
            timings
                .single()
                .phases.keys
                .toList(),
        )
        assertTrue(
            timings
                .single()
                .phases.values
                .all { !it.isNegative() },
        )
    }

    @Test
    fun `measures each phase on the clock`() {
        run(three)
        val phases = timings.single().phases
        assertEquals(
            mapOf(
                Phase.GENERATE to 3.seconds,
                Phase.INSTRUMENT to 3.seconds,
                Phase.BASELINE to 10.seconds,
                // The kill, the timeout and its rerun, and the survivor, 3 seconds each.
                Phase.MUTATION to 12.seconds,
                Phase.KILL_CONFIRMATION to 4.seconds,
            ),
            phases - Phase.TO_FIRST_MUTANT,
        )
        // Read when the caller takes the first result, by which time the worker may have started the next mutant on
        // the fake clock: at least the first mutant's run and its confirmation, at most everything before the report.
        assertTrue(phases.getValue(Phase.TO_FIRST_MUTANT) in 23.seconds..32.seconds, "${phases[Phase.TO_FIRST_MUTANT]}")
    }

    @Test
    fun `phases add up to the run time within 5 percent`() {
        val wall = run(three)
        val phases = timings.single().phases
        // The first mutant overlaps the others, and writing the report is not a phase.
        val sum = (phases - Phase.TO_FIRST_MUTANT).values.fold(Duration.ZERO, Duration::plus)
        assertTrue(wall - sum <= wall * 0.05, "phases $sum, run $wall")
        assertTrue(sum <= wall)
    }

    @Test
    fun `counts the test executions`() {
        run(three)
        val counts = timings.single().executions
        // Only the survivor is a counted run of the 1 s suite: the kill, the timeout and its rerun are not.
        assertEquals(Executions(1, 4, 1, 1, 3.seconds, 1.seconds), counts)
        assertEquals(executor.baselines.size, counts.baseline)
        assertEquals(executor.received.size, counts.mutants + counts.confirmations)
    }

    @Test
    fun `reports zero phases and runs that did not happen when there is no mutant`() {
        run(emptyList())
        val reported = timings.single()
        assertEquals(Phase.entries, reported.phases.keys.toList())
        assertEquals(3.seconds, reported.phases.getValue(Phase.GENERATE))
        assertEquals(Duration.ZERO, reported.phases.getValue(Phase.INSTRUMENT))
        assertEquals(Executions(0, 0, 0), reported.executions)
    }
}
