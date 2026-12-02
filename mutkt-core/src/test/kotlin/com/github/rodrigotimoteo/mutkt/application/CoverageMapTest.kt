package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.TestCoverage
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val TIMEOUT = 30.seconds
private val LIMIT = TimeoutSetting(TIMEOUT, isDefault = false)

// A baseline of 1 s asks for 4 x 1 s + 4 s.
private val SUITE = 1.seconds
private val SUITE_DEADLINE = 8.seconds

// The rerun deadline only ends the reason; TimeoutConfirmation decides it.
private const val RERUN = " and after 50.0 s on a rerun"

private fun Selection.reason() = timeoutReason(rerun = 50.seconds)

class CoverageMapTest {
    private val add = mutant(method = "add")
    private val sub = mutant(method = "sub")
    private val unmapped = mutant(method = "unmapped")
    private val once = mutant(method = "x_delegate\$lambda\$0")
    private val probes =
        mapOf(
            add.id to Probe("a.Foo", 0),
            sub.id to Probe("a.Foo", 1),
            once.id to Probe("a.Foo", 3),
        )

    private fun covered(
        vararg tests: Pair<String, Duration>,
        hits: Set<Int> = setOf(0),
        global: Set<Int> = emptySet(),
    ) = Coverage(
        tests.map { (name, elapsed) -> TestCoverage(TestId(name), hits.map { Probe("a.Foo", it) }.toSet(), elapsed) },
        global.map { Probe("a.Foo", it) }.toSet(),
    )

    private fun map(
        coverage: Coverage?,
        probed: Set<String> = emptySet(),
    ) = CoverageMap(instrumented(probed), coverage, LIMIT, SUITE)

    private fun instrumented(probed: Set<String> = emptySet()) =
        Instrumented(probed.map(::classFile), probes, runOnce = setOf(once.id))

    private fun reaching(
        vararg reached: String,
        globalReach: Set<String> = emptySet(),
    ) = Coverage(listOf(TestCoverage(TestId("ATest"), emptySet(), 1.seconds, reached.toSet())), emptySet(), globalReach)

    @Test
    fun `a mutant no test class reaches selects no test`() =
        assertEquals(emptyList<TestId>(), map(covered("ATest" to 1.seconds)).selection(sub).tests)

    @Test
    fun `the test classes that reach a mutant run in baseline order, whatever their times`() {
        val coverage = covered("ATest" to 3.seconds, "BTest" to 1.seconds, "CTest" to 2.seconds, "DTest" to 1.seconds)
        val tests = map(coverage).selection(add).tests
        assertEquals(listOf("ATest", "BTest", "CTest", "DTest").map(::TestId), tests)
    }

    @Test
    fun `only the test classes that reach the mutant's probe are selected`() {
        val coverage =
            Coverage(
                listOf(
                    TestCoverage(TestId("ATest"), setOf(Probe("a.Foo", 1)), 1.seconds),
                    TestCoverage(TestId("BTest"), setOf(Probe("a.Foo", 0)), 1.seconds),
                    TestCoverage(TestId("CTest"), setOf(Probe("a.Bar", 0)), 1.seconds),
                ),
                emptySet(),
            )
        assertEquals(listOf(TestId("BTest")), map(coverage).selection(add).tests)
    }

    @Test
    fun `the deadline is four times the covering classes' time plus the longest class as warm-up, plus four seconds`() {
        val coverage = covered("ATest" to 1.seconds, "BTest" to 1500.milliseconds, "CTest" to 250.milliseconds)
        assertEquals(21.seconds, map(coverage).selection(add).deadline)
    }

    @Test
    fun `the warm-up is the longest test class's time even when it does not reach the mutant`() {
        val coverage =
            Coverage(
                listOf(
                    TestCoverage(TestId("ATest"), emptySet(), 2.seconds),
                    TestCoverage(TestId("BTest"), setOf(Probe("a.Foo", 0)), 1.seconds),
                    TestCoverage(TestId("CTest"), emptySet(), 3.seconds),
                ),
                emptySet(),
            )
        val expected = Selection(listOf(TestId("BTest")), 20.seconds, null, 1.seconds, warmUp = 3.seconds)
        assertEquals(expected, map(coverage).selection(add))
    }

    @Test
    fun `the timeout caps the deadline of covering classes`() {
        val coverage = covered("ATest" to 6.seconds, "BTest" to 1.seconds)
        assertEquals(TIMEOUT, map(coverage).selection(add).deadline)
    }

    @Test
    fun `a deadline that exactly fits the timeout is kept`() {
        assertEquals(TIMEOUT, map(covered("ATest" to 3250.milliseconds)).selection(add).deadline)
        assertEquals(29.seconds, map(covered("ATest" to 3125.milliseconds)).selection(add).deadline)
    }

    @Test
    fun `a mutant reached only inside test methods selects those methods, timed by them and their classes' set-up`() {
        val coverage =
            Coverage(
                listOf(
                    TestCoverage(TestId("ATest"), emptySet(), 3.seconds),
                    TestCoverage(TestId("ATest", "a1"), setOf(Probe("a.Foo", 0)), 1.seconds),
                    TestCoverage(TestId("ATest", "a2"), setOf(Probe("a.Foo", 1)), 1.seconds),
                    TestCoverage(TestId("BTest"), emptySet(), 1.seconds),
                    TestCoverage(TestId("BTest", "b1"), setOf(Probe("a.Foo", 0)), 500.milliseconds),
                ),
                emptySet(),
            )
        val methods = listOf(TestId("ATest", "a1"), TestId("BTest", "b1"))
        // Each class's time outside its methods (1 s and 0.5 s) is paid again around the selected methods.
        assertEquals(Selection(methods, 28.seconds, null, 3.seconds, warmUp = 3.seconds), map(coverage).selection(add))
    }

    @Test
    fun `a probe a test class reached outside its methods selects the whole class`() {
        val coverage =
            Coverage(
                listOf(
                    TestCoverage(TestId("ATest"), setOf(Probe("a.Foo", 0)), 2.seconds),
                    TestCoverage(TestId("ATest", "a1"), setOf(Probe("a.Foo", 0)), 1.seconds),
                    TestCoverage(TestId("BTest"), emptySet(), 1.seconds),
                    TestCoverage(TestId("BTest", "b1"), setOf(Probe("a.Foo", 0)), 1.seconds),
                ),
                emptySet(),
            )
        val tests = listOf(TestId("ATest"), TestId("BTest", "b1"))
        assertEquals(Selection(tests, 24.seconds, null, 3.seconds, warmUp = 2.seconds), map(coverage).selection(add))
    }

    @Test
    fun `a mutant without a probe runs the whole suite`() =
        assertEquals(
            Selection(null, SUITE_DEADLINE, null, SUITE),
            map(covered("ATest" to 1.seconds)).selection(unmapped),
        )

    @Test
    fun `a mutant whose probe was hit outside any test class runs the whole suite`() {
        val coverage = covered("ATest" to 1.seconds, global = setOf(0))
        assertEquals(Selection(null, SUITE_DEADLINE, null, SUITE), map(coverage).selection(add))
        assertEquals(Selection(null, SUITE_DEADLINE, null, SUITE), map(covered(global = setOf(1))).selection(sub))
    }

    @Test
    fun `a run-once mutant runs the whole suite when a test class or the engine hit its probe`() {
        assertEquals(
            Selection(null, SUITE_DEADLINE, null, SUITE),
            map(covered("ATest" to 1.seconds, hits = setOf(3))).selection(once),
        )
        assertEquals(Selection(null, SUITE_DEADLINE, null, SUITE), map(covered(global = setOf(3))).selection(once))
    }

    @Test
    fun `a run-once mutant whose probe the baseline never hit selects no test, even when a test entered its class`() {
        val entered = TestCoverage(TestId("ATest"), setOf(Probe("a.Foo", 0)), 1.seconds, setOf("a.Foo"))
        val coverage = Coverage(listOf(entered), emptySet())
        assertEquals(emptyList<TestId>(), map(coverage, setOf("a.Foo")).selection(once).tests)
    }

    @Test
    fun `a run-once mutant only a left-out test class hit selects no test and names that class`() {
        val coverage =
            Coverage(
                listOf(
                    TestCoverage(TestId("ATest"), emptySet(), 1.seconds, setOf("a.Foo")),
                    TestCoverage(TestId("BTest"), setOf(Probe("a.Foo", 3)), 1.seconds, setOf("a.Foo")),
                ),
                emptySet(),
            )
        val selection =
            CoverageMap(
                instrumented(setOf("a.Foo")),
                coverage,
                LIMIT,
                SUITE,
                setOf("BTest"),
            ).selection(once)
        assertEquals(emptyList<TestId>() to listOf("BTest"), selection.tests to selection.leftOut)
    }

    @Test
    fun `a mutant without a telling probe in a probed class no test entered selects no test`() {
        val coverage = reaching("a.Bar")
        assertEquals(emptyList<TestId>(), map(coverage, setOf("a.Foo")).selection(unmapped).tests)
        assertEquals(emptyList<TestId>(), map(coverage, setOf("a.Foo")).selection(once).tests)
    }

    @Test
    fun `a mutant without a telling probe runs the whole suite when a test or the engine entered its class`() {
        assertEquals(
            Selection(null, SUITE_DEADLINE, null, SUITE),
            map(reaching("a.Foo"), setOf("a.Foo")).selection(unmapped),
        )
        val engine = reaching(globalReach = setOf("a.Foo"))
        assertEquals(Selection(null, SUITE_DEADLINE, null, SUITE), map(engine, setOf("a.Foo")).selection(unmapped))
    }

    @Test
    fun `a mutant in a class without probes runs the whole suite, since no reach can show it`() =
        assertEquals(
            Selection(null, SUITE_DEADLINE, null, SUITE),
            map(reaching("a.Bar"), setOf("a.Bar")).selection(unmapped),
        )

    @Test
    fun `a timeout reason gives the deadline and the covering tests it came from`() =
        assertEquals(
            "Timed out twice, after 12.0 s (4 x 2.0 s of covering tests, set-up and warm-up + 4 s)$RERUN",
            map(covered("ATest" to 1.seconds)).selection(add).reason(),
        )

    @Test
    fun `a timeout reason counts the warm-up of the longest class, which can exceed the covering test`() {
        val coverage =
            Coverage(
                listOf(
                    TestCoverage(TestId("ATest"), setOf(Probe("a.Foo", 0)), 1.seconds),
                    TestCoverage(TestId("BTest"), setOf(Probe("a.Foo", 1)), 5.seconds),
                ),
                emptySet(),
            )
        val selection = map(coverage).selection(add)
        assertEquals(28.seconds, selection.deadline)
        assertEquals(1.seconds, selection.elapsed)
        assertEquals(
            "Timed out twice, after 28.0 s (4 x 6.0 s of covering tests, set-up and warm-up + 4 s)$RERUN",
            selection.reason(),
        )
    }

    @Test
    fun `tests that take timeoutMs or longer on the original classes are capped below their baseline`() {
        val slow = map(covered("ATest" to 30.seconds)).selection(add)
        assertEquals(
            "deadline capped below the tests' baseline time (timeoutMs = 30 s, tests need about 30 s)",
            slow.cappedBelowBaseline(),
        )
        assertEquals(null, map(covered("ATest" to 6.seconds)).selection(add).cappedBelowBaseline())
        assertEquals(null, map(covered("ATest" to 1.seconds)).selection(add).cappedBelowBaseline())
    }

    // The warm-up only widens the deadline: a covering test that fits timeoutMs on its own still runs, capped at it.
    @Test
    fun `a longer test class that does not reach the mutant does not cap it below its baseline`() {
        val coverage =
            Coverage(
                listOf(
                    TestCoverage(TestId("ATest"), setOf(Probe("a.Foo", 0)), 50.milliseconds),
                    TestCoverage(TestId("BTest"), emptySet(), 35.seconds),
                ),
                emptySet(),
            )
        val selection = map(coverage).selection(add)
        assertEquals(null, selection.cappedBelowBaseline())
        assertEquals(TIMEOUT, selection.deadline)
        assertEquals(LIMIT, selection.cap)
        assertEquals(null, map(covered("ATest" to 29.seconds)).selection(add).cappedBelowBaseline())
    }

    @Test
    fun `a whole suite that takes timeoutMs or longer is capped below its baseline`() {
        val slow = CoverageMap(instrumented(), null, LIMIT, 31.seconds).selection(add)
        assertEquals(
            "deadline capped below the tests' baseline time (timeoutMs = 30 s, tests need about 31 s)",
            slow.cappedBelowBaseline(),
        )
    }

    @Test
    fun `a timeout reason names the timeout when it capped the covering tests' deadline`() {
        val selection = map(covered("ATest" to 6.seconds)).selection(add)
        assertEquals("Timed out twice, after 30.0 s (capped at timeoutMs = 30 s, configured)$RERUN", selection.reason())
    }

    @Test
    fun `a whole-suite timeout reason names the suite, or the timeout when it capped the suite's deadline`() {
        assertEquals(
            "Timed out twice, after 8.0 s (4 x 1.0 s of the whole suite + 4 s)$RERUN",
            map(null).selection(add).reason(),
        )
        val capped = CoverageMap(instrumented(), null, LIMIT, 9.seconds).selection(add)
        assertEquals(Selection(null, TIMEOUT, LIMIT, 9.seconds), capped)
        assertEquals("Timed out twice, after 30.0 s (capped at timeoutMs = 30 s, configured)$RERUN", capped.reason())
    }

    @Test
    fun `a capped timeout reason says when timeoutMs is the default, in whole seconds when it is whole`() {
        val default = CoverageMap(instrumented(), null, TimeoutSetting(10.minutes, isDefault = true), 150.seconds)
        assertEquals(
            "Timed out twice, after 600.0 s (capped at 600 s, the most a default timeoutMs allows)$RERUN",
            default.selection(add).reason(),
        )
        assertEquals(
            "deadline capped below the tests' baseline time (a default timeoutMs allows at most 600 s, " +
                "tests need about 700 s)",
            CoverageMap(instrumented(), null, TimeoutSetting(10.minutes, isDefault = true), 700.seconds)
                .selection(add)
                .cappedBelowBaseline(),
        )
        val odd = CoverageMap(instrumented(), null, TimeoutSetting(2500.milliseconds, isDefault = false), 2.seconds)
        assertEquals(
            "Timed out twice, after 2.5 s (capped at timeoutMs = 2.5 s, configured)$RERUN",
            odd.selection(add).reason(),
        )
    }

    @Test
    fun `without coverage every mutant runs the whole suite`() =
        listOf(add, sub, once, unmapped).forEach {
            assertEquals(Selection(null, SUITE_DEADLINE, null, SUITE), map(null, setOf("a.Foo")).selection(it))
        }
}
