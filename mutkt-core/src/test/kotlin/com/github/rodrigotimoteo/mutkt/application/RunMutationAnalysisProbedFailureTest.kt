package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.TestCoverage
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

/** A test class that fails on the probed classes but passes on the original ones. */
class RunMutationAnalysisProbedFailureTest {
    private val add = mutant(method = "add")
    private val sub = mutant(method = "sub")
    private val other = mutant(className = "a.Bar", method = "other")
    private val qux = mutant(className = "a.Qux", method = "qux")
    private val mutants = listOf(add, sub, other, qux)
    private val probes = mapOf(add.id to Probe("a.Foo", 0), sub.id to Probe("a.Foo", 1))

    // ATest reaches add; BTest's method b1 reaches add and sub; CTest nothing. a.Bar has no probe, so `other` runs
    // the whole suite. a.Qux is probed but qux has no probe, and only BTest enters a.Qux.
    private val coverage =
        Coverage(
            listOf(
                TestCoverage(TestId("ATest"), setOf(Probe("a.Foo", 0)), 1.seconds, setOf("a.Foo")),
                TestCoverage(TestId("BTest"), emptySet(), 1.seconds, setOf("a.Foo", "a.Qux")),
                TestCoverage(TestId("BTest", "b1"), setOf(Probe("a.Foo", 0), Probe("a.Foo", 1)), 1.seconds),
                TestCoverage(TestId("CTest"), emptySet(), 1.seconds),
            ),
            emptySet(),
        )

    private fun fails(test: String) =
        Outcome.Killed("$test.t", KillKind.ASSERTION, "AssertionError: too slow", TestId(test))

    private fun executor(
        failures: List<Outcome.Killed>,
        original: () -> Outcome = { Outcome.Survived },
        behavior: (Mutant) -> Outcome = { Outcome.Survived },
    ) = FakeExecutor(
        baseline = original,
        baselineElapsed = 3.seconds,
        coverage = coverage,
        instrumentedBaseline = { failures.first() },
        probedFailures = failures,
        probedTraces =
            mapOf(
                "BTest" to "java.lang.AssertionError: too slow\n\tat BTest.t(BTest.kt:3)\n\tat x.Y.z(Y.kt:1)",
            ),
        behavior = behavior,
    )

    private fun run(
        executor: FakeExecutor,
        warnings: MutableList<String> = mutableListOf(),
    ): MutationReport =
        RunMutationAnalysis(
            FakeClassSource(listOf("a.Foo", "a.Bar", "a.Qux").map(::classFile)),
            FakeGenerator(mutants),
            FakeInstrumenter(probes, probed = listOf("a.Foo", "a.Qux")),
            executor,
            RecordingWriter(),
            AnalysisConfig(ClassFilters(), TimeoutSetting(20.seconds), 2),
        ).run(onWarning = { warnings += it })

    private fun FakeExecutor.selectionOf(mutant: Mutant) = selections.single { it.first == mutant }.second

    @Test
    fun `no mutant runs the failing class and coverage still selects the other tests`() {
        val executor = executor(listOf(fails("BTest")))
        val report = run(executor)
        assertEquals(listOf(TestId("ATest")), executor.selectionOf(add))
        assertEquals(listOf(TestId("ATest"), TestId("CTest")), executor.selectionOf(other))
        assertTrue(executor.selections.none { it.first == sub || it.first == qux })
        assertEquals(listOf(listOf("ATest"), emptyList(), null, emptyList()), report.results.map { it.coveredBy })
    }

    @Test
    fun `a mutant only left-out classes reach is ERROR naming them, not NO_COVERAGE`() {
        val report = run(executor(listOf(fails("BTest"), fails("CTest"))))
        val reason = "reached only by test classes left out after failing in the baseline: BTest"
        assertEquals(
            listOf(MutantStatus.ERROR to reason),
            report.results
                .drop(1)
                .take(1)
                .map { it.status to it.detail },
        )
        assertEquals(MutantStatus.ERROR to reason, report.results[3].let { it.status to it.detail })
    }

    @Test
    fun `a run-once mutant only a left-out class ran is ERROR, one nothing ran is NO_COVERAGE`() {
        val ran = mutant(method = "ran")
        val unran = mutant(method = "unran")
        // Both bodies run once per JVM; ATest enters a.Foo, and only BTest, which fails when probed, runs ran's.
        val hits =
            Coverage(
                listOf(
                    TestCoverage(TestId("ATest"), emptySet(), 1.seconds, setOf("a.Foo")),
                    TestCoverage(TestId("BTest"), setOf(Probe("a.Foo", 2)), 1.seconds, setOf("a.Foo")),
                ),
                emptySet(),
            )
        val executor =
            FakeExecutor(
                coverage = hits,
                instrumentedBaseline = { fails("BTest") },
                probedFailures = listOf(fails("BTest")),
            )
        val instrumenter =
            FakeInstrumenter(
                mapOf(ran.id to Probe("a.Foo", 2), unran.id to Probe("a.Foo", 3)),
                probed = listOf("a.Foo"),
                runOnce = setOf(ran.id, unran.id),
            )
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"))),
                FakeGenerator(listOf(ran, unran)),
                instrumenter,
                executor,
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(20.seconds), 2),
            ).run()
        assertEquals(listOf(MutantStatus.ERROR, MutantStatus.NO_COVERAGE), report.results.map { it.status })
        assertTrue(executor.received.isEmpty())
    }

    @Test
    fun `it warns once, naming each failing class with its first failure`() {
        val warnings = mutableListOf<String>()
        run(executor(listOf(fails("BTest"), fails("CTest"))), warnings)
        val warning = warnings.single()
        assertTrue("\n  BTest.t: AssertionError: too slow\n      at BTest.t(BTest.kt:3)\n" in warning, warning)
        assertTrue("\n  CTest.t: AssertionError: too slow" in warning, warning)
        assertTrue("pass on the original classes" in warning, warning)
        assertFalse("whole suite" in warning, warning)
    }

    @Test
    fun `a mutant without telling coverage runs every other class and still reads as the whole suite`() {
        val executor = executor(listOf(fails("BTest"))) { if (it == other) Outcome.Timeout else Outcome.Survived }
        val reason = run(executor).results[2].detail.orEmpty()
        assertTrue("of the whole suite" in reason, reason)
    }

    @Test
    fun `a failure that names no test class drops coverage as before`() {
        val warnings = mutableListOf<String>()
        val executor = executor(listOf(Outcome.Killed("JVM exit 7", KillKind.EXCEPTION)))
        run(executor, warnings)
        assertEquals(listOf(null, null, null, null), mutants.map { executor.selectionOf(it) })
        assertTrue(warnings.single().endsWith("running every mutant against the whole suite"), warnings.single())
    }

    @Test
    fun `when every test class fails on the probed classes coverage is dropped`() {
        val executor = executor(listOf(fails("ATest"), fails("BTest"), fails("CTest")))
        run(executor)
        assertEquals(listOf(null, null, null, null), mutants.map { executor.selectionOf(it) })
    }

    @Test
    fun `a class that fails on the original classes too still stops the run`() {
        val executor = executor(listOf(fails("BTest")), original = { fails("BTest") })
        val error = assertThrows(BaselineFailedException::class.java) { run(executor) }
        assertTrue("no mutant was scored" in error.message.orEmpty(), error.message)
        assertTrue(executor.received.isEmpty())
    }
}
