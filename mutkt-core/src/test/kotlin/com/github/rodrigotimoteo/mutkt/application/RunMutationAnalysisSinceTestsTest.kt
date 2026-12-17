package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.TestCoverage
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.domain.SinceMode
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

class RunMutationAnalysisSinceTestsTest {
    private val op = OperatorId("op")
    private val warnings = mutableListOf<String>()
    private val events = mutableListOf<String>()

    private fun site(
        className: String,
        line: Int,
        ordinal: Int,
    ) = Mutant(
        MutantId(op, className, "m", "()V", ordinal),
        op,
        className,
        "m",
        "()V",
        line,
        "d",
        "${className.substringAfterLast('.')}.kt",
    )

    private val fooTop = site("a.Foo", 3, 0)
    private val fooBottom = site("a.Foo", 9, 1)
    private val bar = site("a.Bar", 1, 2)
    private val baz = site("a.Baz", 1, 3)
    private val mutants = listOf(fooTop, fooBottom, bar, baz)
    private val probes =
        mutants.withIndex().associate { (index, mutant) ->
            mutant.id to Probe(mutant.className, index)
        }

    private fun probe(mutant: Mutant) = probes.getValue(mutant.id)

    // ATest and CTest changed; BTest did not. ATest hits fooTop and enters Foo; BTest hits fooBottom and bar; CTest
    // only enters Bar.
    private fun coverage(global: Set<Probe> = emptySet()) =
        Coverage(
            listOf(
                TestCoverage(TestId("ATest"), setOf(probe(fooTop)), 1.seconds, setOf("a.Foo")),
                TestCoverage(TestId("BTest"), setOf(probe(fooBottom), probe(bar)), 1.seconds, setOf("a.Foo", "a.Bar")),
                TestCoverage(TestId("CTest"), emptySet(), 1.seconds, setOf("a.Bar")),
            ),
            global,
        )

    // Baz.kt changed on its first line.
    private fun run(
        mode: SinceMode,
        byLines: Boolean = true,
        changedTests: Set<String> = setOf("ATest", "CTest"),
        coverage: Coverage? = coverage(),
        runOnce: Set<MutantId> = emptySet(),
    ): MutationReport {
        val lines = { _: String, file: String ->
            events += "narrow"
            if (file == "Baz.kt") listOf(1..1) else emptyList()
        }
        val scope = ChangeScope("main", lines.takeIf { byLines }, mode, changedTests) { _, file -> file == "Baz.kt" }
        return RunMutationAnalysis(
            FakeClassSource(listOf("a.Foo", "a.Bar", "a.Baz").map(::classFile)),
            FakeGenerator(mutants),
            FakeInstrumenter(probes, runOnce = runOnce, onInstrument = { events += "instrument" }),
            FakeExecutor(coverage = coverage),
            RecordingWriter(),
            AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1, scope),
        ).run(onWarning = { warnings += it })
    }

    private fun MutationReport.ran() = results.map { it.mutant }

    @Test
    fun `tests with lines runs the mutants whose site a changed test hit and counts the others`() {
        val report = run(SinceMode.TESTS)

        // CTest only entered a.Bar, and a site's hits say it is not CTest that depends on it.
        assertEquals(listOf(fooTop), report.ran())
        assertEquals(SinceMode.TESTS, report.sinceMode)
        assertEquals(3, report.outsideChangedTests)
        assertNull(report.outsideChangedLines)
    }

    @Test
    fun `tests with classes runs every mutant of the classes a changed test reached`() {
        val report = run(SinceMode.TESTS, byLines = false)

        assertEquals(listOf(fooTop, fooBottom, bar), report.ran())
        assertEquals(1, report.outsideChangedTests)
    }

    @Test
    fun `a site whose hits name no test falls back to the classes the changed tests reached`() {
        val global = run(SinceMode.TESTS, coverage = coverage(global = setOf(probe(bar))))
        val once = run(SinceMode.TESTS, runOnce = setOf(fooBottom.id))

        assertEquals(listOf(fooTop, bar), global.ran())
        assertEquals(listOf(fooTop, fooBottom), once.ran())
    }

    @Test
    fun `both adds the mutants of the changed sources to those of the changed tests`() {
        val report = run(SinceMode.BOTH)

        assertEquals(listOf(fooTop, baz), report.ran())
        assertEquals(2, report.outsideChangedTests)
        assertEquals(SinceMode.BOTH, report.sinceMode)
    }

    @Test
    fun `a run with no changed test reaching a mutant analyses nothing and does not blame the classes`() {
        val report = run(SinceMode.TESTS, changedTests = setOf("ZTest"))

        assertEquals(emptyList<Mutant>(), report.ran())
        assertEquals(4, report.outsideChangedTests)
        assertTrue(warnings.isEmpty(), warnings.toString())
    }

    @Test
    fun `tests and both need the baseline's coverage`() {
        val failure = assertThrows(IllegalStateException::class.java) { run(SinceMode.TESTS, coverage = null) }

        assertTrue(
            "sinceMode = 'tests' needs the coverage of the baseline" in failure.message.orEmpty(),
            failure.message,
        )
        assertThrows(IllegalStateException::class.java) { run(SinceMode.BOTH, coverage = null) }
    }

    @Test
    fun `changes narrows before the instrumentation and tests and both after the baseline`() {
        run(SinceMode.CHANGES)
        val changes = events.toList()
        events.clear()
        run(SinceMode.BOTH)

        assertEquals(listOf("narrow", "instrument"), changes.distinct())
        assertEquals(listOf("instrument", "narrow"), events.distinct())
    }

    @Test
    fun `tests and both probe every accepted mutant while changes probes the scoped ones`() {
        val instrumenter = FakeInstrumenter(probes)

        fun probed(mode: SinceMode): Int {
            val scope = ChangeScope("main", mode = mode, changedTests = setOf("ATest")) { _, file -> file == "Baz.kt" }
            RunMutationAnalysis(
                FakeClassSource(listOf("a.Foo", "a.Bar", "a.Baz").map(::classFile)),
                FakeGenerator(mutants),
                instrumenter,
                FakeExecutor(coverage = coverage()),
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1, scope),
            ).run()
            return instrumenter.calls
                .last()
                .second.size
        }

        assertEquals(1, probed(SinceMode.CHANGES))
        assertEquals(4, probed(SinceMode.TESTS))
        assertEquals(4, probed(SinceMode.BOTH))
    }

    @Test
    fun `tests with no changed test analyses nothing before any probing or baseline`() {
        val report = run(SinceMode.TESTS, changedTests = emptySet())

        assertEquals(emptyList<Mutant>(), report.ran())
        assertEquals(4, report.outsideChangedTests)
        assertTrue("instrument" !in events, events.toString())
        assertTrue(warnings.isEmpty(), warnings.toString())
    }

    @Test
    fun `both with no changed test behaves as changes, in its order`() {
        val report = run(SinceMode.BOTH, changedTests = emptySet())

        assertEquals(listOf(baz), report.ran())
        assertEquals(SinceMode.CHANGES, report.sinceMode)
        assertEquals(listOf("narrow", "instrument"), events.distinct())
    }

    @Test
    fun `a changed test class the probed baseline left out is named in one warning`() {
        val probed = Outcome.Killed("ATest.t", KillKind.ASSERTION, "AssertionError", TestId("ATest"))
        val executor =
            FakeExecutor(coverage = coverage(), instrumentedBaseline = { probed }, probedFailures = listOf(probed))
        val scope =
            ChangeScope("main", mode = SinceMode.TESTS, changedTests = setOf("ATest", "CTest")) { _, _ -> false }
        val report =
            RunMutationAnalysis(
                FakeClassSource(listOf("a.Foo", "a.Bar", "a.Baz").map(::classFile)),
                FakeGenerator(mutants),
                FakeInstrumenter(probes),
                executor,
                RecordingWriter(),
                AnalysisConfig(ClassFilters(), TimeoutSetting(7.seconds), 1, scope),
            ).run(onWarning = { warnings += it })

        assertEquals(listOf(bar), report.ran())
        assertTrue(
            warnings.any { it.startsWith("1 changed test classes fail on the probed classes") },
            warnings.toString(),
        )
    }
}
