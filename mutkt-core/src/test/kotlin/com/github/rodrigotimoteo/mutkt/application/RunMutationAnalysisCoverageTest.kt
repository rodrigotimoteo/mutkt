package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.TestCoverage
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val TIMEOUT = 20.seconds

class RunMutationAnalysisCoverageTest {
    private val writer = RecordingWriter()
    private val add = mutant(method = "add")
    private val sub = mutant(method = "sub")
    private val other = mutant(className = "a.Bar", method = "other")
    private val probes = mapOf(add.id to Probe("a.Foo", 0), sub.id to Probe("a.Foo", 1))

    // ATest reaches add, BTest reaches add and sub, CTest nothing; a.Bar has no probe.
    private val coverage =
        Coverage(
            listOf(
                TestCoverage(TestId("ATest"), setOf(Probe("a.Foo", 0)), 1.seconds),
                TestCoverage(TestId("BTest"), setOf(Probe("a.Foo", 0), Probe("a.Foo", 1)), 500.milliseconds),
                TestCoverage(TestId("CTest"), emptySet(), 1.seconds),
            ),
            emptySet(),
        )

    private val mutants = listOf(add, sub, other)
    private val generator = FakeGenerator(mutants)
    private val instrumenter = FakeInstrumenter(probes)

    private fun run(
        executor: FakeExecutor,
        warnings: MutableCollection<String> = mutableListOf(),
    ) = RunMutationAnalysis(
        FakeClassSource(listOf(classFile("a.Foo"), classFile("a.Bar"))),
        generator,
        instrumenter,
        executor,
        writer,
        AnalysisConfig(ClassFilters(), TimeoutSetting(TIMEOUT), 2),
    ).run(onWarning = { warnings += it })

    private fun FakeExecutor.selectionOf(mutant: Mutant) = selections.single { it.first == mutant }.second

    private fun FakeExecutor.deadlineOf(mutant: Mutant) = received.single { it.first == mutant }.third

    @Test
    fun `instruments the discovered mutants and runs one baseline on the instrumented classes`() {
        val executor = FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage)
        run(executor)
        assertEquals(listOf(listOf("a.Foo", "a.Bar") to mutants), instrumenter.calls.toList())
        assertSame(instrumenter.made.single(), executor.baselineInputs.single())
        assertEquals(listOf(TIMEOUT * 5), executor.baselines.toList())
    }

    @Test
    fun `each mapped mutant runs only the test classes that reach it, in baseline order`() {
        val executor = FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage)
        run(executor)
        assertEquals(listOf(TestId("ATest"), TestId("BTest")), executor.selectionOf(add))
        assertEquals(listOf(TestId("BTest")), executor.selectionOf(sub))
    }

    @Test
    fun `a covered mutant's deadline comes from its test classes' times`() {
        val executor = FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage)
        run(executor)
        // 4 × (their time + the longest class's 1 s as warm-up) + 4 s.
        assertEquals(14.seconds, executor.deadlineOf(add))
        assertEquals(10.seconds, executor.deadlineOf(sub))
    }

    @Test
    fun `a mutant covered by a short test runs, capped at timeoutMs, although another class takes longer`() {
        val slow =
            Coverage(
                listOf(
                    TestCoverage(TestId("ATest"), setOf(Probe("a.Foo", 0)), 50.milliseconds),
                    TestCoverage(TestId("BTest"), emptySet(), 35.seconds),
                ),
                emptySet(),
            )
        val executor = FakeExecutor(baselineElapsed = 36.seconds, coverage = slow)
        val results = run(executor).results
        assertEquals(MutantStatus.SURVIVED, results.first { it.mutant == add }.status)
        assertEquals(TIMEOUT, executor.deadlineOf(add))
        assertEquals(listOf(TestId("ATest")), executor.selectionOf(add))
    }

    @Test
    fun `an unmapped mutant runs the whole suite with the baseline's deadline`() {
        val executor = FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage)
        run(executor)
        assertEquals(null, executor.selectionOf(other))
        assertEquals(16.seconds, executor.deadlineOf(other))
    }

    @Test
    fun `the report names timeoutMs and whether it is the default`() {
        assertEquals(TimeoutSetting(TIMEOUT, isDefault = false), run(FakeExecutor(coverage = coverage)).timeout)
        val default =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"))),
                FakeGenerator(emptyList()),
                instrumenter,
                FakeExecutor(),
                writer,
                AnalysisConfig(ClassFilters(), TimeoutSetting(TIMEOUT, isDefault = true), 1),
            ).run()
        // A default is a floor that grows to 10 minutes: the report names the bound the run used.
        assertEquals(TimeoutSetting(10.minutes, isDefault = true), default.timeout)
    }

    @Test
    fun `a TIMEOUT names the deadlines it ran under and where the first came from`() {
        val executor = FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage) { Outcome.Timeout }
        val report = run(executor)
        // The reruns get twice the deadline, at most timeoutMs (20 s).
        assertEquals(
            listOf(
                "Timed out twice, after 14.0 s (4 x 2.5 s of covering tests, set-up and warm-up + 4 s) " +
                    "and after 20.0 s on a rerun",
                "Timed out twice, after 10.0 s (4 x 1.5 s of covering tests, set-up and warm-up + 4 s) " +
                    "and after 20.0 s on a rerun",
                "Timed out twice, after 16.0 s (4 x 3.0 s of the whole suite + 4 s) and after 20.0 s on a rerun",
            ),
            report.results.map { it.detail },
        )
    }

    @Test
    fun `a mutant no test reaches is NO_COVERAGE without being materialized or run`() {
        val reachesAdd = coverage.copy(tests = coverage.tests.take(1))
        val events = ConcurrentLinkedQueue<MutantResult>()
        val executor =
            FakeExecutor(baselineElapsed = 3.seconds, coverage = reachesAdd) {
                if (it == add) Outcome.Killed("ATest.adds", KillKind.EXCEPTION) else Outcome.Survived
            }
        val failing = FakeGenerator(mutants, failing = setOf(sub))
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"), classFile("a.Bar"))),
                failing,
                instrumenter,
                executor,
                writer,
                AnalysisConfig(ClassFilters(), TimeoutSetting(TIMEOUT), 2),
            ).run(progress = { events += it })
        assertEquals(MutantResult(sub, MutantStatus.NO_COVERAGE, coveredBy = emptyList()), report.results[1])
        assertTrue(executor.selections.none { it.first == sub })
        assertEquals(3, events.size)
        assertEquals(1.0 / 3, report.score)
    }

    @Test
    fun `an unmapped mutant in a probed class no test entered is NO_COVERAGE without a run`() {
        val executor = FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage)
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf(classFile("a.Foo"), classFile("a.Bar"))),
                generator,
                FakeInstrumenter(probes, probed = listOf("a.Foo", "a.Bar")),
                executor,
                writer,
                AnalysisConfig(ClassFilters(), TimeoutSetting(TIMEOUT), 2),
            ).run()
        assertEquals(MutantResult(other, MutantStatus.NO_COVERAGE, coveredBy = emptyList()), report.results[2])
        assertTrue(executor.selections.none { it.first == other })
    }

    @Test
    fun `each result names the test classes that reached it, and none when it ran the whole suite`() {
        val executor =
            FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage) {
                if (it == add) Outcome.Killed("ATest.adds", KillKind.EXCEPTION) else Outcome.Survived
            }
        val report = run(executor)
        assertEquals(
            listOf(listOf("ATest", "BTest"), listOf("BTest"), null),
            report.results.map { it.coveredBy },
        )
    }

    @Test
    fun `a mutant several methods of one test class reach names that class once`() {
        val methods =
            Coverage(
                listOf(
                    TestCoverage(TestId("ATest"), emptySet(), 1.seconds),
                    TestCoverage(TestId("ATest", "a1"), setOf(Probe("a.Foo", 0)), 1.seconds),
                    TestCoverage(TestId("ATest", "a2"), setOf(Probe("a.Foo", 0)), 1.seconds),
                ),
                emptySet(),
            )
        val executor = FakeExecutor(baselineElapsed = 3.seconds, coverage = methods) { Outcome.Survived }
        assertEquals(listOf("ATest"), run(executor).results.first().coveredBy)
        assertEquals(listOf(TestId("ATest", "a1"), TestId("ATest", "a2")), executor.selectionOf(add))
    }

    @Test
    fun `a whole-suite run that finds no tests is NO_COVERAGE covered by none`() {
        val report = run(FakeExecutor(baselineElapsed = 3.seconds) { Outcome.NoTests })
        assertEquals(listOf(emptyList<String>()), report.results.map { it.coveredBy }.distinct())
    }

    @Test
    fun `without coverage every mutant runs the whole suite`() {
        val executor = FakeExecutor(baselineElapsed = 3.seconds)
        run(executor)
        assertEquals(listOf(null, null, null), mutants.map { executor.selectionOf(it) })
        assertEquals(listOf(16.seconds, 16.seconds, 16.seconds), mutants.map { executor.deadlineOf(it) })
    }

    @Test
    fun `a red instrumented baseline falls back to the original classes, warns and runs the whole suite`() {
        val warnings = mutableListOf<String>()
        val executor =
            FakeExecutor(
                baselineElapsed = 3.seconds,
                coverage = coverage,
                instrumentedBaseline = { Outcome.LoadError("VerifyError: probes") },
            )
        val report = run(executor, warnings)
        assertEquals(listOf(true, false), executor.baselineInputs.map { it != null })
        assertEquals(listOf(null, null, null), mutants.map { executor.selectionOf(it) })
        assertEquals(3, report.results.size)
        assertEquals(
            listOf(
                "The baseline on probed classes failed (they cannot run: VerifyError: probes); " +
                    "running every mutant against the whole suite",
            ),
            warnings,
        )
    }

    @Test
    fun `an instrumented baseline that throws falls back to the original classes`() {
        val warnings = mutableListOf<String>()
        val executor =
            FakeExecutor(
                baselineElapsed = 3.seconds,
                coverage = coverage,
                instrumentedBaseline = { throw IllegalStateException("child died") },
            )
        run(executor, warnings)
        assertEquals(2, executor.baselines.size)
        assertTrue("child died" in warnings.single(), warnings.single())
    }

    @Test
    fun `a green instrumented baseline warns nothing`() {
        val warnings = mutableListOf<String>()
        run(FakeExecutor(baselineElapsed = 3.seconds, coverage = coverage), warnings)
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun `a red baseline on both the instrumented and the original classes stops the run with the original's failure`() {
        val executor =
            FakeExecutor(
                baseline = { Outcome.Killed("a.FooTest.plain", KillKind.EXCEPTION) },
                instrumentedBaseline = { Outcome.Killed("a.FooTest.probed", KillKind.EXCEPTION) },
            )
        val error = assertThrows(IllegalStateException::class.java) { run(executor) }
        assertTrue(
            "no mutant was scored: the first failure is a.FooTest.plain" in error.message.orEmpty(),
            error.message,
        )
        assertTrue(executor.received.isEmpty())
        assertTrue(writer.written.isEmpty())
    }
}
