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
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val WAIT_SECONDS = 10L

private const val SIBLING_RUN_MS = 300L

private val KILLER = TestId("a.FooTest")

private val KILLED = Outcome.Killed("a.FooTest.adds", KillKind.ASSERTION, "boom", KILLER)

class RunMutationAnalysisFlakyTest {
    private val m = mutant()

    private fun analysis(
        executor: FakeExecutor,
        mutants: List<Mutant> = listOf(m),
        parallelism: Int = 1,
        instrumenter: FakeInstrumenter = FakeInstrumenter(),
        limit: Duration = 7.seconds,
    ) = RunMutationAnalysis(
        FakeClassSource(listOf(classFile(m.className))),
        FakeGenerator(mutants),
        instrumenter,
        executor,
        RecordingWriter(),
        AnalysisConfig(ClassFilters(), TimeoutSetting(limit), parallelism),
    )

    private fun run(executor: FakeExecutor): MutantResult = analysis(executor).run().results.single()

    private fun originalRuns(executor: FakeExecutor) = executor.received.count { it.second == m.className }

    @Test
    fun `reports a kill as an error when the killing test also fails on the original classes`() =
        assertEquals(
            MutantResult(m, MutantStatus.ERROR, untrustedKill("a.FooTest.adds")),
            run(FakeExecutor(behavior = { KILLED }, original = { KILLED })),
        )

    // A kill by a class that cannot be found is confirmed like any other: the rerun decides, not the marker.
    @Test
    fun `confirms a kill by a missing class on the original classes`() {
        val missing =
            KILLED.copy(
                by = "a.FooTest.adds",
                cause = "java.lang.ClassNotFoundException: a.B",
                missingClass = true,
            )
        assertEquals(
            MutantResult(m, MutantStatus.KILLED, killedBy = "a.FooTest.adds", killKind = KillKind.ASSERTION),
            run(FakeExecutor(behavior = { missing }, original = { Outcome.Survived })),
        )
        assertEquals(
            MutantResult(m, MutantStatus.ERROR, untrustedKill("a.FooTest.adds")),
            run(FakeExecutor(behavior = { missing }, original = { missing })),
        )
    }

    @Test
    fun `keeps a kill when the killing test passes on the original classes`() =
        assertEquals(
            MutantResult(m, MutantStatus.KILLED, killedBy = "a.FooTest.adds", killKind = KillKind.ASSERTION),
            run(FakeExecutor(behavior = { KILLED }, original = { Outcome.Survived })),
        )

    @Test
    fun `reruns only the killing test class on the original bytes within the mutant deadline`() {
        val executor = FakeExecutor(behavior = { KILLED })
        run(executor)
        assertEquals(
            listOf(Triple(m, m.id.toString(), 7.seconds), Triple(m, m.className, 7.seconds)),
            executor.received.toList(),
        )
        assertEquals(listOf(null, listOf(KILLER)), executor.selections.map { it.second })
    }

    @Test
    fun `reruns in an isolated run, where nothing the mutant left in its JVM can fail the original classes`() {
        val executor = FakeExecutor(behavior = { KILLED })
        run(executor)
        assertEquals(listOf(m to listOf(KILLER)), executor.isolated.toList())
    }

    // Mutants 0 and 2 are reached by FooTest.t1, mutant 1 by FooTest.t2.
    private fun methodSelected(executor: FakeExecutor): List<MutantStatus> {
        val mutants = (0..2).map { mutant(ordinal = it) }
        val probes = mutants.associate { it.id to Probe(m.className, it.id.ordinal % 2) }
        return analysis(executor, mutants, instrumenter = FakeInstrumenter(probes)).run().results.map { it.status }
    }

    private val methods =
        Coverage(listOf(TestCoverage(KILLER, emptySet(), 1.seconds), method("t1", 0), method("t2", 1)), emptySet())

    @Test
    fun `a killing class that passes whole is confirmed once, whatever methods the mutants ran`() {
        val executor = FakeExecutor(coverage = methods, behavior = { KILLED })
        assertEquals(List(3) { MutantStatus.KILLED }, methodSelected(executor))
        assertEquals(listOf(listOf(KILLER)), executor.isolated.map { it.second })
    }

    @Test
    fun `a killing class that fails whole reruns the tests the mutant ran, once per set, and they decide`() {
        // t2 fails on the original classes, so the whole class does too; t1 passes.
        val executor =
            FakeExecutor(
                coverage = methods,
                original = { tests -> if (tests.orEmpty().all { it.method == "t1" }) Outcome.Survived else KILLED },
                behavior = { KILLED },
            )
        assertEquals(listOf(MutantStatus.KILLED, MutantStatus.ERROR, MutantStatus.KILLED), methodSelected(executor))
        val reruns = executor.isolated.map { it.second }.sortedBy { "$it" }
        assertEquals(listOf(listOf(KILLER)) + listOf("t1", "t2").map { listOf(TestId(KILLER.className, it)) }, reruns)
    }

    private fun method(
        name: String,
        probe: Int,
    ) = TestCoverage(TestId(KILLER.className, name), setOf(Probe(m.className, probe)), 1.seconds)

    // The mutant ran only t1, so its deadline is short; the killing class reruns whole, as long as the baseline ran it.
    @Test
    fun `the whole-class rerun gets the class's own deadline, not that of the narrowed run that killed`() {
        val coverage =
            Coverage(
                listOf(
                    TestCoverage(KILLER, emptySet(), 7.seconds),
                    method("t1", 0).copy(elapsed = 1.seconds),
                    method("t2", 1).copy(elapsed = 5.seconds),
                ),
                emptySet(),
            )
        val executor = FakeExecutor(coverage = coverage, behavior = { KILLED })
        val probes = mapOf(m.id to Probe(m.className, 0))
        val results = analysis(executor, instrumenter = FakeInstrumenter(probes), limit = 100.seconds).run().results
        assertEquals(MutantStatus.KILLED, results.single().status)
        // 4 x (1 s of t1 + 1 s of the class's set-up + 7 s of warm-up) + 4 s, then 4 x (7 s + 7 s) + 4 s.
        val deadlines = executor.received.map { it.third }
        assertEquals(listOf(40.seconds, 60.seconds), deadlines)
    }

    @Test
    fun `does not rerun a kill that names no test class`() {
        val executor =
            FakeExecutor(behavior = { Outcome.Killed("JVM exit 7", KillKind.EXCEPTION) }, original = { KILLED })
        assertEquals(MutantStatus.KILLED, run(executor).status)
        assertEquals(1, executor.received.size)
    }

    @Test
    fun `confirms a trusted killing test class once and keeps its later kills`() {
        val mutants = (0..2).map { mutant(ordinal = it) }
        val executor = FakeExecutor(behavior = { KILLED })
        val results = analysis(executor, mutants).run().results
        assertEquals(List(3) { MutantStatus.KILLED }, results.map { it.status })
        assertEquals(1, originalRuns(executor))
    }

    @Test
    fun `confirms a flaky killing test class once and reports its later kills as errors`() {
        val mutants = (0..2).map { mutant(ordinal = it) }
        val byOrdinal = { mutant: Mutant ->
            Outcome.Killed("a.FooTest.t${mutant.id.ordinal}", KillKind.ASSERTION, null, KILLER)
        }
        val executor = FakeExecutor(behavior = byOrdinal, original = { KILLED })
        val results = analysis(executor, mutants).run().results
        assertEquals(List(3) { MutantStatus.ERROR }, results.map { it.status })
        assertEquals((0..2).map { untrustedKill("a.FooTest.t$it") }, results.map { it.detail })
        assertEquals(1, originalRuns(executor))
    }

    @Test
    fun `confirms again in a new run`() {
        val executor = FakeExecutor(behavior = { KILLED })
        val analysis = analysis(executor)
        analysis.run()
        analysis.run()
        assertEquals(2, originalRuns(executor))
    }

    @Test
    fun `keeps a kill when the rerun times out, cannot load or runs no test`() =
        listOf(Outcome.Timeout, Outcome.LoadError("x"), Outcome.NoTests).forEach { rerun ->
            assertEquals(MutantStatus.KILLED, run(FakeExecutor(behavior = { KILLED }, original = { rerun })).status)
        }

    @Test
    fun `a rerun that exits its JVM is flaky`() =
        assertEquals(
            MutantStatus.ERROR,
            run(
                FakeExecutor(behavior = { KILLED }, original = { Outcome.Killed("JVM exit 7", KillKind.EXCEPTION) }),
            ).status,
        )

    @Test
    fun `keeps a kill when the rerun throws`() =
        assertEquals(
            MutantResult(m, MutantStatus.KILLED, killedBy = "a.FooTest.adds", killKind = KillKind.ASSERTION),
            run(FakeExecutor(behavior = { KILLED }, original = { throw IllegalStateException("child died") })),
        )

    @Test
    fun `confirms a kill while no other mutant run is active, so interference is not flakiness`() {
        val workers = 4
        val together = CountDownLatch(workers)
        val active = AtomicInteger()
        // The mutant 0 kills at once; the others are still running when it asks for its confirmation.
        val behavior = { mutant: Mutant ->
            active.incrementAndGet()
            together.countDown()
            together.await(WAIT_SECONDS, TimeUnit.SECONDS)
            if (mutant.id.ordinal > 0) Thread.sleep(SIBLING_RUN_MS)
            active.decrementAndGet()
            KILLED
        }
        // The original classes fail only while a sibling run is active, as a test sharing a fixed port does.
        val original = { _: List<TestId>? -> if (active.get() > 0) KILLED else Outcome.Survived }
        val executor = FakeExecutor(behavior = behavior, original = original)
        val mutants = (0 until workers).map { mutant(ordinal = it) }
        val results = analysis(executor, mutants, workers).run().results
        assertEquals(List(workers) { MutantStatus.KILLED }, results.map { it.status })
    }

    @Test
    fun `workers that kill with the same class at the same time rerun it once`() {
        val workers = 4
        val together = CountDownLatch(workers)
        val behavior = { _: Mutant ->
            together.countDown()
            together.await(WAIT_SECONDS, TimeUnit.SECONDS)
            KILLED
        }
        val executor = FakeExecutor(behavior = behavior)
        val mutants = (0 until workers).map { mutant(ordinal = it) }
        val results = analysis(executor, mutants, workers).run().results
        assertEquals(List(workers) { MutantStatus.KILLED }, results.map { it.status })
        assertEquals(1, originalRuns(executor))
    }
}
