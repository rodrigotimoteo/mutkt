package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Coverage
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.application.port.TestCoverage
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The tests to run against one mutant, in order, within [deadline]: null runs the whole suite, empty none. [cap] is
 * the timeoutMs that cut the deadline those tests' baseline time asked for, null when it did not.
 */
internal data class Selection(
    val tests: List<TestId>?,
    val deadline: Duration,
    val cap: TimeoutSetting?,
) {
    // A TIMEOUT tells a real hang from a tight deadline only when it names the deadline and where it came from.
    fun timeoutReason(): String {
        val basis = if (tests == null) "the whole suite" else "covering tests"
        val constant = MUTANT_DEADLINE_CONSTANT.inWholeSeconds
        val source =
            cap?.let { "capped at timeoutMs = ${seconds(it.limit)}, ${if (it.isDefault) "default" else "configured"}" }
                ?: "${MUTANT_DEADLINE_FACTOR}x $basis + $constant s"
        return "Timed out after ${tenths(deadline)} s ($source)"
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
 * Picks each mutant's tests from the probes the baseline reached on the instrumented classes, the [probed] ones;
 * without [coverage] every mutant runs the whole suite within [suiteNeeded], the deadline the whole baseline asks for,
 * at most [timeout].
 */
internal class CoverageMap(
    private val probes: Map<MutantId, Probe>,
    private val coverage: Coverage?,
    private val probed: Set<String>,
    private val timeout: TimeoutSetting,
    private val suiteNeeded: Duration,
) {
    // In baseline order: an order-dependent suite then sees its classes as in a full run, and killedBy is stable.
    private val reaching = HashMap<Probe, MutableList<TestCoverage>>()

    // Each run's fresh loader pays class loading and shared set-up again, in whichever class runs first, and under
    // parallel load like the tests themselves. The baseline paid it once, in the class that first needed it (a Spring
    // context is cached per JVM, so only one class shows it), so the longest class bounds it.
    private val warmUp = coverage?.tests?.maxOfOrNull { it.elapsed } ?: Duration.ZERO

    // A class's time outside its methods (engine and class set-up), which a run of only some of its methods pays too.
    private val setUp: Map<String, Duration> =
        coverage?.tests.orEmpty().groupBy { it.test.className }.mapValues { (_, tests) ->
            val (classes, methods) = tests.partition { it.test.isClass }
            (classes.time() - methods.time()).coerceAtLeast(Duration.ZERO)
        }

    private val entered: Set<String> =
        coverage?.let { it.globalReach + it.tests.flatMap(TestCoverage::reached) }.orEmpty()

    init {
        for (test in coverage?.tests.orEmpty()) {
            for (probe in test.hits) reaching.getOrPut(probe) { mutableListOf() } += test
        }
    }

    fun selection(mutant: Mutant): Selection {
        val probe = telling(mutant) ?: return whole(mutant)
        val tests = narrowest(reaching[probe].orEmpty())
        val narrowed = tests.filterNot { it.test.isClass }.mapTo(LinkedHashSet()) { it.test.className }
        val elapsed = narrowed.fold(tests.time()) { sum, name -> sum + setUp.getValue(name) }
        return bounded(tests.map { it.test }, neededDeadline(elapsed + warmUp))
    }

    // A class that reached the probe outside its methods (a @BeforeAll) runs whole: any of its methods may depend on
    // what that set up. Otherwise only its methods that reached the probe run.
    private fun narrowest(tests: List<TestCoverage>): List<TestCoverage> {
        val whole = tests.filter { it.test.isClass }.mapTo(HashSet()) { it.test.className }
        return tests.filter { it.test.isClass || it.test.className !in whole }
    }

    // The whole suite, or none when the mutant's class was never entered.
    private fun whole(mutant: Mutant) = bounded(emptyList<TestId>().takeIf { unreached(mutant) }, suiteNeeded)

    private fun bounded(
        tests: List<TestId>?,
        needed: Duration,
    ) = Selection(tests, minOf(timeout.limit, needed), timeout.takeIf { needed > it.limit })

    // Every method of a probed class marks it entered, so the baseline ran none of the code of a class nothing entered:
    // a mutant there needs no test even when its site has no telling probe.
    private fun unreached(mutant: Mutant): Boolean =
        coverage != null && mutant.className in probed && mutant.className !in entered

    // The mutant's probe when its hits name the tests that depend on the site. One hit outside any test class, or in
    // a class initialiser (which runs once, under whichever test class loads the class first), does not.
    private fun telling(mutant: Mutant): Probe? {
        val global = coverage?.global ?: return null
        return probes[mutant.id]?.takeUnless { it in global || mutant.methodName == CLASS_INIT }
    }
}

private fun List<TestCoverage>.time(): Duration = fold(Duration.ZERO) { sum, test -> sum + test.elapsed }

/** The deadline tests that ran for [elapsed] on the original classes need against a mutant. */
internal fun neededDeadline(elapsed: Duration): Duration = elapsed * MUTANT_DEADLINE_FACTOR + MUTANT_DEADLINE_CONSTANT

private const val CLASS_INIT = "<clinit>"

private const val MILLIS_PER_TENTH = 100

private const val TENTHS = 10

private const val MILLIS_PER_SECOND = 1000L

// The baseline runs alone, mutants run `parallelism` at a time: on the dogfood asm suite (8 threads, 11 cores) a
// mutant run took up to 2.9 times the baseline, so a lower factor turns slow kills into timeouts.
private const val MUTANT_DEADLINE_FACTOR = 4

// Absorbs JIT, GC and scheduling noise, which dominates a suite that runs in milliseconds.
private val MUTANT_DEADLINE_CONSTANT = 4.seconds
