package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.ClassSource
import com.github.rodrigotimoteo.mutkt.application.port.CoverageInstrumenter
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutionStopped
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutor
import com.github.rodrigotimoteo.mutkt.application.port.TimedOutcome
import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.TimeBudget
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * Discovers mutants, runs the tests that reach each one (all of them when coverage cannot tell) and writes the report.
 * With [history] it reuses the last run's KILLED, SURVIVED and TIMEOUT results of mutants whose key did not change, and
 * stores this run's results for the next one. With [sources], target files are read for `// mutkt:ignore` comments, and
 * the mutants on those lines are left out of the run (see [MutationReport.ignored]).
 */
@Suppress("LongParameterList")
public class RunMutationAnalysis(
    private val classSource: ClassSource,
    private val generator: MutantGenerator,
    private val instrumenter: CoverageInstrumenter,
    private val executor: TestExecutor,
    private val writer: ReportWriter,
    private val config: AnalysisConfig,
    private val history: HistoryReuse? = null,
    private val sources: SourceLookup? = null,
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    private val timeouts = TimeoutConfirmation(executor, config.timeout.ceiling().limit)
    private val gate = RunGate()

    /**
     * Runs the analysis; [onDeadlineCap] is called once before any mutant when the timeoutMs bound cuts the
     * derived deadline, [onWarning] when `targetClasses` globs match no class, when a `// mutkt:ignore` comment matches
     * no site, or when the instrumented classes fail
     * tests the original ones pass (those test classes are left out, or coverage is not used when the failures cannot
     * be pinned on them),
     * [onBaselineWait] with the time since the baseline started, every minute it lasts, on another thread,
     * [onMutants] with the mutants about to run, once after the baseline, on the calling thread,
     * [onMutantWait] on the calling thread, every second no mutant finishes,
     * [onTimings] once, on the calling thread, after the report is written (not when the run fails),
     * [progress] on the calling thread once per finished mutant, in completion order.
     */
    public fun run(
        onDeadlineCap: (DeadlineCap) -> Unit = {},
        onWarning: (String) -> Unit = {},
        onBaselineWait: (Duration) -> Unit = {},
        onMutants: (List<Mutant>) -> Unit = {},
        onMutantWait: () -> Unit = {},
        onTimings: (RunTimings) -> Unit = {},
        progress: (MutantResult) -> Unit = {},
    ): MutationReport {
        val tally = RunTally(clock)
        return execute(tally, onDeadlineCap, onWarning, onBaselineWait, onMutants, onMutantWait, progress)
            .also { onTimings(tally.timings()) }
    }

    private fun execute(
        tally: RunTally,
        onDeadlineCap: (DeadlineCap) -> Unit,
        onWarning: (String) -> Unit,
        onBaselineWait: (Duration) -> Unit,
        onMutants: (List<Mutant>) -> Unit,
        onMutantWait: () -> Unit,
        progress: (MutantResult) -> Unit,
    ): MutationReport {
        val filters = config.filters
        // Read first so a corrupt history fails before the baseline.
        val stored = history?.history?.read()
        val classes = classSource.classes()
        checkTargets(filters.includes, classes.map { it.name }, onWarning)
        val scope = Scope.of(classes, config, generator, sources).also { it.warnings.forEach(onWarning) }
        val (targets, mutants, omitted) = scope
        // The report names the bound the run used, not the floor a default timeoutMs starts from.
        val bound = config.timeout.ceiling()
        val unmutated = unmutated(targets, scope.classesWithSites())
        val extra = scope.extras(config, generator, classes)
        tally.end(Phase.GENERATE)
        if (mutants.isEmpty()) {
            if (targets.isNotEmpty() && !scope.emptiedByLines()) {
                onWarning(noMutants(scope, config.since?.ref, filters.includes.isNotEmpty()))
            }
            return extra.report(writer, emptyList(), omitted, null, bound, unmutated)
        }
        val instrumented = instrumenter.instrument(classes, mutants)
        tally.end(Phase.INSTRUMENT)
        val baselineRun = BaselineRun(executor, config.timeout.baselineDeadline(), onBaselineWait)
        val baseline = baselineRun.green(instrumented, onWarning)
        tally.baselineRuns = baselineRun.runs
        val cap = deadlineCap(bound, baseline.elapsed)?.also(onDeadlineCap)
        val map = with(baseline) { CoverageMap(instrumented, coverage, bound, elapsed, excluded, aborted.keys) }
        val reuse = history?.let { ResultReuse(stored, it, classes, baseline.coverage, instrumented.unprobed) }
        val originals = classes.associate { it.name to it.bytes }
        tally.end(Phase.BASELINE)
        onMutants(mutants)
        val analysed =
            analyse(mutants, map, reuse, originals, tally, onMutantWait) {
                tally.firstResult()
                progress(it)
            }
        tally.end(Phase.MUTATION)
        val evaluated = analysed.withBaselineAborts(baseline)
        reuse?.let { history?.history?.write(it.next(evaluated)) }
        val budget = config.timeBudget?.let { TimeBudget(it, mutants.size - evaluated.size) }
        return extra.after(baseline).report(writer, evaluated.map { it.result }, omitted, cap, bound, unmutated, budget)
    }

    // Listed so a target with nothing to mutate (no site, every method excluded, skipped) reads apart from a class the
    // run never analysed. A class whose sites were all sampled out has sites, so it is not listed.
    private fun unmutated(
        targets: List<ClassFile>,
        mutated: Set<String>,
    ): List<UnmutatedClass> =
        targets
            .filter { it.name !in mutated }
            .sortedBy { it.name }
            .mapNotNull { target -> generator.sourceFile(target)?.let { UnmutatedClass(target.name, it) } }

    // Results are keyed by discovery index so completion order never leaks into the report. With a time budget the
    // mutants start class by class in turn, and one the spent budget gives no result is left out.
    private fun analyse(
        mutants: List<Mutant>,
        map: CoverageMap,
        reuse: ResultReuse?,
        originals: Map<String, ByteArray>,
        tally: RunTally,
        onWait: () -> Unit,
        progress: (MutantResult) -> Unit,
    ): List<Keyed> {
        val pool = Executors.newFixedThreadPool(config.parallelism)
        // Counted from the first mutant, not from the baseline.
        val budget = config.timeBudget?.let { BudgetClock(it, clock) }
        val confirmation = KillConfirmation(executor, originals, gate, map::classDeadline, tally, budget)
        try {
            val completion = ExecutorCompletionService<IndexedValue<Keyed?>>(pool)
            for (index in startOrder(mutants, budget)) {
                completion.submit(
                    Callable {
                        val mutant = mutants[index]
                        val keyed =
                            if (budget.isSpent()) null else evaluate(mutant, map, reuse, confirmation, budget)
                        IndexedValue(index, keyed)
                    },
                )
            }
            val byIndex = mutableMapOf<Int, Keyed>()
            repeat(mutants.size) {
                val (index, keyed) = completion.next(onWait)
                if (keyed != null) {
                    byIndex[index] = keyed
                    progress(keyed.result)
                }
            }
            return mutants.indices.mapNotNull { byIndex[it] }
        } finally {
            pool.stopAndAwait()
        }
    }

    // A mutant can make the JVM refuse its class (LinkageError), which is that mutant's ERROR. Any other Error, or an
    // executor that cannot continue, means the run itself is broken and must surface.
    @Suppress("TooGenericExceptionCaught")
    private fun evaluate(
        mutant: Mutant,
        map: CoverageMap,
        reuse: ResultReuse?,
        confirmation: KillConfirmation,
        budget: BudgetClock?,
    ): Keyed? {
        val selection = map.selection(mutant)
        val covering = selection.covering()
        val capped = selection.cappedBelowBaseline()
        var key: String? = null
        val result =
            try {
                if (covering?.isEmpty() == true) {
                    untested(mutant, selection)
                } else if (capped != null) {
                    MutantResult(mutant, MutantStatus.ERROR, capped, coveredBy = covering)
                } else {
                    val bytes = generator.materialize(mutant)
                    key = reuse?.key(mutant, bytes, selection.tests.takeUnless { selection.whole })
                    // A reused kill was confirmed when it was stored.
                    key?.let { reuse?.reusable(mutant.id, it) }?.toResult(mutant, selection, timeouts.reason(selection))
                        ?: runFresh(mutant, bytes, selection, confirmation, budget)
                }
            } catch (_: BudgetSpent) {
                return null
            } catch (e: TestExecutionStopped) {
                throw e
            } catch (e: InterruptedException) {
                // The pool is shutting down: an interrupted run says nothing about the mutant.
                Thread.currentThread().interrupt()
                throw e
            } catch (e: Exception) {
                val detail = cause(e.message?.takeIf(String::isNotBlank) ?: e.toString())
                MutantResult(mutant, MutantStatus.ERROR, detail, coveredBy = covering)
            } catch (e: LinkageError) {
                // The message of a LinkageError is often just a class name.
                MutantResult(mutant, MutantStatus.ERROR, cause(e.toString()), coveredBy = covering)
            }
        return Keyed(result, key)
    }

    private fun runFresh(
        mutant: Mutant,
        bytes: ByteArray,
        selection: Selection,
        confirmation: KillConfirmation,
        budget: BudgetClock?,
    ): MutantResult {
        val covering = selection.covering()
        // Checked once the gate lets the run start: a confirmation may have held it past the budget.
        val inTime = { run: () -> Outcome ->
            gate.concurrent {
                budget.requireUnspent()
                run()
            }
        }
        val counted = { run: () -> TimedOutcome -> inTime { confirmation.tally.mutantRun(selection.testTime, run) } }
        val first = counted { executor.runTimed(mutant, bytes, selection.deadline, selection.tests) }
        // Load or a tight deadline can stop a run that ends; only a TIMEOUT that holds on a rerun counts as detected.
        val rerun = { counted { timeouts.rerun(mutant, bytes, selection) } }
        val timed = if (first == Outcome.Timeout) rerun() else first
        val outcome = confirmation.unloaded(timed, mutant, bytes, selection)
        return confirmation
            .flakyKiller(outcome, mutant, selection)
            ?.let { MutantResult(mutant, MutantStatus.ERROR, "$it$UNTRUSTED_KILL", coveredBy = covering) }
            ?: outcome.toResult(mutant, selection, timeouts.reason(selection))
    }
}

private const val SHUTDOWN_WAIT_SECONDS = 5L

private const val WAIT_NOTICE_SECONDS = 1L

private fun <T> ExecutorCompletionService<T>.next(onWait: () -> Unit): T {
    while (true) {
        poll(WAIT_NOTICE_SECONDS, TimeUnit.SECONDS)?.let { return it.getOrRethrowCause() }
        onWait()
    }
}

private const val UNTRUSTED_KILL =
    " killed the mutant but also fails on the original classes when run alone, so the kill is not trusted"

// Workers must not outlive run(); the interrupt flag is restored so the caller still sees it.
private fun ExecutorService.stopAndAwait() {
    shutdownNow()
    try {
        awaitTermination(SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS)
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
    }
}

internal fun <T> Future<T>.getOrRethrowCause(): T =
    try {
        get()
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }
