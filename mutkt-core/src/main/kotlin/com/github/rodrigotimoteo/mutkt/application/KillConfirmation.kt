package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutionStopped
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutor
import com.github.rodrigotimoteo.mutkt.application.port.TestId
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import kotlin.time.Duration

// How JUnit, coroutines, Awaitility and Kotest word a test that ran past its time limit.
private val TIME_LIMIT =
    Regex("timeout|timed ?out|did not complete within|is not completing", RegexOption.IGNORE_CASE)

/**
 * Confirms one run's kills on the original classes ([originals] by class name): a test that fails there too is flaky
 * and its failure says nothing about the mutant. The killing class reruns whole, once; only when that fails do the
 * tests of it the mutant ran rerun, once per such set, and decide. A discovery kill reruns what the mutant ran only:
 * the class can discover whole where those selectors cannot. This catches a test that fails alone or every time, not
 * every intermittent one. Each rerun waits until no other mutant run is active ([gate]). The whole class gets
 * the deadline its baseline time asks for ([classDeadline]), whichever mutant asks first, since a verdict is shared.
 * Its executions are counted in [tally]. Once [budget] is spent no rerun starts: [BudgetSpent] is thrown instead.
 */
internal class KillConfirmation(
    private val executor: TestExecutor,
    private val originals: Map<String, ByteArray>,
    private val gate: RunGate,
    private val classDeadline: (String) -> Duration,
    val tally: RunTally,
    private val budget: BudgetClock? = null,
) {
    // The lock covers only the lookup; the lazy reruns a set once even when several workers ask at the same time.
    private val verdicts = mutableMapOf<List<TestId>, Lazy<Boolean>>()

    /**
     * [outcome], unless a test failed by its time limit: the sibling mutant runs can cause that, which the rerun of its
     * class on the originals (alone) does not show. The mutant then runs alone, and that decides.
     */
    fun unloaded(
        outcome: Outcome,
        mutant: Mutant,
        bytes: ByteArray,
        selection: Selection,
    ): Outcome {
        val cause = (outcome as? Outcome.Killed)?.cause
        if (cause == null || !TIME_LIMIT.containsMatchIn(cause)) return outcome
        val alone =
            gate.alone {
                budget.requireUnspent()
                tally.confirmation { executor.runIsolated(mutant, bytes, selection.deadline, selection.tests) }
            }
        // Cut by the deadline this time: both failures were about time, and the first one names its test.
        return if (alone == Outcome.Timeout) outcome else alone
    }

    /** The killing test when [outcome] is a kill by a flaky test, else null. */
    fun flakyKiller(
        outcome: Outcome,
        mutant: Mutant,
        selection: Selection,
    ): String? {
        val killed = outcome as? Outcome.Killed
        val killer = killed?.test ?: return null
        val whole = listOf(TestId(killer.className))
        // A test the mutant never ran must not decide its kill, so a class that fails whole reruns what the mutant ran.
        val ran = selection.tests?.filter { it.className == killer.className }?.takeIf { it.isNotEmpty() } ?: whole
        val fails = { tests: List<TestId> ->
            val deadline = if (tests == whole) classDeadline(killer.className) else selection.deadline
            failsOnOriginal(mutant, deadline, tests)
        }
        val flaky =
            if (killed.discoveryFailure != null) fails(ran) else fails(whole) && (ran == whole || fails(ran))
        return killed.by.takeIf { flaky }
    }

    private fun failsOnOriginal(
        mutant: Mutant,
        deadline: Duration,
        tests: List<TestId>,
    ): Boolean {
        val rerun = lazy { rerunFails(mutant, deadline, tests) }
        return synchronized(verdicts) { verdicts.getOrPut(tests) { rerun } }.value
    }

    // Isolated: the mutant's run may have left state in its JVM (a server on a fixed port, a thread) that fails the
    // original classes too. A rerun that cannot run says nothing about the test, so the kill stands; an executor that
    // cannot continue, or an interrupt (the pool is shutting down), still stops the analysis and caches no verdict.
    @Suppress("TooGenericExceptionCaught")
    private fun rerunFails(
        mutant: Mutant,
        deadline: Duration,
        tests: List<TestId>,
    ): Boolean =
        try {
            gate.alone {
                budget.requireUnspent()
                tally.confirmation {
                    executor.runIsolated(mutant, originals.getValue(mutant.className), deadline, tests)
                }
            } is Outcome.Killed
        } catch (e: TestExecutionStopped) {
            throw e
        } catch (e: BudgetSpent) {
            throw e
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw e
        } catch (_: Exception) {
            false
        }
}
