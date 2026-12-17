package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.TestCoverage
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.CAPPED_BELOW_BASELINE
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The tests to run against one mutant, in order, within [deadline]: null runs the whole suite, empty none. [cap] is
 * the timeoutMs that cut the deadline those tests' baseline time asked for, null when it did not; [whole] when [tests]
 * stand for the whole suite, as they do when some test classes are left out of it; [leftOut] names the left-out test
 * classes that reached a mutant no other test does. [elapsed] is the time those tests took on the original classes,
 * with their set-up; the [deadline] derives from it plus [warmUp], the allowance for class loading and shared set-up
 * that no test of them needs to have paid. [cutShort] when the baseline cut tests of a selected class short.
 */
internal data class Selection(
    val tests: List<TestId>?,
    val deadline: Duration,
    val cap: TimeoutSetting?,
    val elapsed: Duration,
    val whole: Boolean = tests == null,
    val leftOut: List<String> = emptyList(),
    val warmUp: Duration = Duration.ZERO,
    val cutShort: Boolean = false,
) {
    // The suite minus left-out classes has no time of its own: [elapsed] then counts the left-out classes too.
    val testTime: Duration? get() = elapsed.takeUnless { whole && tests != null }

    // A TIMEOUT tells a real hang from a tight deadline only when it names the deadlines and where they came from.
    fun timeoutReason(rerun: Duration): String {
        val basis = if (whole) "the whole suite" else "covering tests, set-up and warm-up"
        val constant = MUTANT_DEADLINE_CONSTANT.inWholeSeconds
        val source =
            cap?.let {
                if (it.isDefault) {
                    "capped at ${seconds(it.limit)}, the most a default timeoutMs allows"
                } else {
                    "capped at timeoutMs = ${seconds(it.limit)}, configured"
                }
            }
                ?: "${MUTANT_DEADLINE_FACTOR} x ${tenths(elapsed + warmUp)} s of $basis + $constant s"
        return "Timed out twice, after ${tenths(deadline)} s ($source) and after ${tenths(rerun)} s on a rerun"
    }

    // Tests that take the cap or longer on the original classes time out against any mutant, so the run says nothing.
    // The warm-up of classes that are not run does not count: they would not slow this run.
    fun cappedBelowBaseline(): String? =
        cap?.takeIf { elapsed >= it.limit }?.let {
            val bound = if (it.isDefault) "a default timeoutMs allows at most" else "timeoutMs ="
            "$CAPPED_BELOW_BASELINE ($bound ${seconds(it.limit)}, tests need about ${seconds(elapsed)})"
        }
}

private fun tenths(duration: Duration): String {
    val tenths = (duration.inWholeMilliseconds + MILLIS_PER_TENTH / 2) / MILLIS_PER_TENTH
    return "${tenths / TENTHS}.${tenths % TENTHS}"
}

// A whole number of seconds reads as the user wrote it; anything else to the tenth.
private fun seconds(duration: Duration): String {
    val whole = duration.inWholeMilliseconds % MILLIS_PER_SECOND == 0L
    return if (whole) "${duration.inWholeSeconds} s" else "${tenths(duration)} s"
}

/**
 * Picks each mutant's tests from the probes the baseline reached on the classes [instrumented] probed;
 * without [coverage] every mutant runs the whole suite, whose baseline time is [suiteElapsed], within the deadline that
 * time asks for, at most [timeout]. No mutant runs the [excluded] test classes, so the whole suite is then the list
 * of the others. [aborted] names the test classes the baseline cut tests of short.
 * The probes of its run-once mutants tell only whether the baseline ran their site.
 */
internal class CoverageMap(
    instrumented: Instrumented,
    private val coverage: Coverage?,
    private val timeout: TimeoutSetting,
    private val suiteElapsed: Duration,
    excluded: Set<String> = emptySet(),
    private val aborted: Set<String> = emptySet(),
) {
    private val probes = instrumented.probes

    private val runOnce = instrumented.runOnce

    private val probed = instrumented.classes.mapTo(HashSet()) { it.name }

    private val tests = coverage?.tests.orEmpty().filterNot { it.test.className in excluded }

    private val suite = tests.filter { it.test.isClass }.map { it.test }.takeIf { excluded.isNotEmpty() }

    private val leftOut = coverage?.tests.orEmpty().filter { it.test.className in excluded }

    // In baseline order: an order-dependent suite then sees its classes as in a full run, and killedBy is stable.
    private val reaching = HashMap<Probe, MutableList<TestCoverage>>()

    // Each run's fresh loader pays class loading and shared set-up again, in whichever class runs first, and under
    // parallel load like the tests themselves. The baseline paid it once, in the class that first needed it (a Spring
    // context is cached per JVM, so only one class shows it), so the longest class bounds it.
    private val warmUp = tests.maxOfOrNull { it.elapsed } ?: Duration.ZERO

    // A class's time outside its methods (engine and class set-up), which a run of only some of its methods pays too.
    private val setUp: Map<String, Duration> =
        tests.groupBy { it.test.className }.mapValues { (_, tests) ->
            val (classes, methods) = tests.partition { it.test.isClass }
            (classes.time() - methods.time()).coerceAtLeast(Duration.ZERO)
        }

    private val entered: Set<String> =
        coverage?.let { it.globalReach + tests.flatMap(TestCoverage::reached) }.orEmpty()

    init {
        for (test in tests) {
            for (probe in test.hits) reaching.getOrPut(probe) { mutableListOf() } += test
        }
    }

    fun selection(mutant: Mutant): Selection {
        val probe = telling(mutant) ?: return whole(mutant)
        val tests = narrowest(reaching[probe].orEmpty())
        val narrowed = tests.filterNot { it.test.isClass }.mapTo(LinkedHashSet()) { it.test.className }
        val elapsed = narrowed.fold(tests.time()) { sum, name -> sum + setUp.getValue(name) }
        val selection = bounded(tests.map { it.test }, elapsed, warmUp = warmUp)
        return if (tests.isEmpty()) selection.copy(leftOut = leftOutReaching { probe in it.hits }) else selection
    }

    // A class that reached the probe outside its methods (a @BeforeAll) runs whole: any of its methods may depend on
    // what that set up. Otherwise only its methods that reached the probe run.
    private fun narrowest(tests: List<TestCoverage>): List<TestCoverage> {
        val whole = tests.filter { it.test.isClass }.mapTo(HashSet()) { it.test.className }
        return tests.filter { it.test.isClass || it.test.className !in whole }
    }

    // The whole suite, or none when the baseline never ran the mutant's class or site. A test class left out of the
    // suite that ran it makes the mutant untested instead of uncovered.
    private fun whole(mutant: Mutant): Selection {
        val probe = probes[mutant.id]
        return when {
            unreached(mutant) ->
                bounded(emptyList(), suiteElapsed).copy(leftOut = leftOutReaching { mutant.className in it.reached })
            probe != null && unhit(probe) ->
                bounded(emptyList(), suiteElapsed).copy(leftOut = leftOutReaching { probe in it.hits })
            else -> bounded(suite, suiteElapsed, whole = true)
        }
    }

    private fun leftOutReaching(reached: (TestCoverage) -> Boolean) =
        leftOut.filter(reached).map { it.test.className }.distinct()

    private fun bounded(
        tests: List<TestId>?,
        elapsed: Duration,
        whole: Boolean = false,
        warmUp: Duration = Duration.ZERO,
    ): Selection {
        val needed = neededDeadline(elapsed + warmUp)
        val cap = timeout.takeIf { needed > it.limit }
        val cutShort = aborted.any { name -> whole || tests.orEmpty().any { it.className == name } }
        return Selection(tests, minOf(timeout.limit, needed), cap, elapsed, whole, warmUp = warmUp, cutShort = cutShort)
    }

    /** The deadline for [className] run whole on the original classes: its own baseline time and the warm-up. */
    fun classDeadline(className: String): Duration {
        val time = tests.firstOrNull { it.test.isClass && it.test.className == className }?.elapsed
        return minOf(timeout.limit, neededDeadline(time?.plus(warmUp) ?: suiteElapsed))
    }

    // Every method of a probed class marks it entered, so the baseline ran none of the code of a class nothing entered:
    // a mutant there needs no test even when its site has no telling probe.
    private fun unreached(mutant: Mutant): Boolean =
        coverage != null && mutant.className in probed && mutant.className !in entered

    // A probe no test of the suite and no engine start hit means they never ran the site, though a hit would not say
    // which tests depend on it.
    private fun unhit(probe: Probe): Boolean = coverage != null && probe !in coverage.global && probe !in reaching

    // The mutant's probe when its hits name the tests that depend on the site. One hit outside any test class, or a
    // run-once site's, does not.
    private fun telling(mutant: Mutant): Probe? {
        val global = coverage?.global ?: return null
        return probes[mutant.id]?.takeUnless { it in global || mutant.id in runOnce }
    }
}

private fun List<TestCoverage>.time(): Duration = fold(Duration.ZERO) { sum, test -> sum + test.elapsed }

/** The deadline tests that ran for [elapsed] on the original classes need against a mutant. */
internal fun neededDeadline(elapsed: Duration): Duration = elapsed * MUTANT_DEADLINE_FACTOR + MUTANT_DEADLINE_CONSTANT

private const val MILLIS_PER_TENTH = 100

private const val TENTHS = 10

private const val MILLIS_PER_SECOND = 1000L

// The baseline runs alone, mutants run `parallelism` at a time: on the dogfood asm suite (8 threads, 11 cores) a
// mutant run took up to 2.9 times the baseline, so a lower factor turns slow kills into timeouts.
private const val MUTANT_DEADLINE_FACTOR = 4

// Absorbs JIT, GC and scheduling noise, which dominates a suite that runs in milliseconds.
private val MUTANT_DEADLINE_CONSTANT = 4.seconds
