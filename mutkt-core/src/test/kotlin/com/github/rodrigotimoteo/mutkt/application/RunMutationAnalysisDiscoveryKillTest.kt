package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.TestCoverage
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

private val REASON = "Discovering a.FooTest failed: " + "x".repeat(5000)

private val DISCOVERY_KILL =
    Outcome.Killed("a.FooTest", KillKind.EXCEPTION, test = TestId("a.FooTest"), discoveryFailure = REASON)

class RunMutationAnalysisDiscoveryKillTest {
    private val m = mutant()

    private fun run(
        executor: FakeExecutor,
        instrumenter: FakeInstrumenter = FakeInstrumenter(),
    ): MutantResult =
        RunMutationAnalysis(
            FakeClassSource(listOf(classFile(m.className))),
            FakeGenerator(listOf(m)),
            instrumenter,
            executor,
            RecordingWriter(),
            AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1),
        ).run().results.single()

    @Test
    fun `a discovery kill is confirmed on the original classes and keeps its whole reason`() {
        val executor = FakeExecutor(behavior = { DISCOVERY_KILL }, original = { Outcome.Survived })

        assertEquals(
            MutantResult(m, MutantStatus.KILLED, REASON, "a.FooTest", killKind = KillKind.EXCEPTION),
            run(executor),
        )
        assertEquals(1, executor.received.count { it.second == m.className })
    }

    @Test
    fun `a discovery failure that the original classes repeat is not trusted`() {
        val result = run(FakeExecutor(behavior = { DISCOVERY_KILL }, original = { DISCOVERY_KILL }))

        assertEquals(MutantStatus.ERROR, result.status)
    }

    @Test
    fun `a discovery kill is confirmed with the selectors that failed, not with the whole class`() {
        val probe = Probe(m.className, 0)
        val adds = TestId("a.FooTest", "adds")
        val coverage =
            Coverage(
                listOf(
                    TestCoverage(TestId("a.FooTest"), emptySet(), 1.seconds),
                    TestCoverage(adds, setOf(probe), 1.seconds),
                ),
                emptySet(),
            )
        val executor =
            FakeExecutor(
                coverage = coverage,
                behavior = { DISCOVERY_KILL },
                original = { if (it == listOf(adds)) DISCOVERY_KILL else Outcome.Survived },
            )
        val instrumenter = FakeInstrumenter(mapOf(m.id to probe), probed = listOf(m.className))

        assertEquals(MutantStatus.ERROR, run(executor, instrumenter).status)
        assertEquals(listOf(listOf(adds)), executor.isolated.map { it.second })
    }
}
