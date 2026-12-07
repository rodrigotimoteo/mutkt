package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.ClassSource
import com.github.rodrigotimoteo.mutkt.application.port.CoverageInstrumenter
import com.github.rodrigotimoteo.mutkt.application.port.HistoryEntry
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutionStopped
import com.github.rodrigotimoteo.mutkt.application.port.TestExecutor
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
 * stores this run's results for the next one.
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
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    private val timeouts = TimeoutConfirmation(executor, config.timeout.ceiling().limit)
    private val gate = RunGate()

    /**
     * Runs the analysis; [onDeadlineCap] is called once before any mutant when the timeoutMs bound cuts the
     * derived deadline, [onWarning] when `targetClasses` globs match no class, or when the instrumented classes fail
     * tests the original ones pass (those test classes are left out, or coverage is not used when the failures cannot
     * be pinned on them),
     * [onBaselineWait] with the time since the baseline started, every minute it lasts, on another thread,
     * [onMutants] with the mutants about to run, once after the baseline, on the calling thread,
     * [progress] on the calling thread once per finished mutant, in completion order.
     */
    public fun run(
        onDeadlineCap: (DeadlineCap) -> Unit = {},
        onWarning: (String) -> Unit = {},
        onBaselineWait: (Duration) -> Unit = {},
        onMutants: (List<Mutant>) -> Unit = {},
        progress: (MutantResult) -> Unit = {},
    ): MutationReport {
        val filters = config.filters
        // Read first so a corrupt history fails before the baseline.
        val stored = history?.history?.read()
        val classes = classSource.classes()
        checkTargets(filters.includes, classes.map { it.name }, onWarning)
        val scope = Scope.of(classes, config, generator)
        val (targets, mutants, omitted) = scope
        val timeout = config.timeout
        // The report names the bound the run used, not the floor a default timeoutMs starts from.
        val bound = timeout.ceiling()
        val unmutated = unmutated(targets, scope.classesWithSites())
        val extra =
            RunExtras(
                config.since?.ref,
                scope.notChanged,
                generator.skipped,
                scope.sample,
                scope.sampledOut,
                config.describe(classes),
            )
        if (mutants.isEmpty()) {
            if (targets.isNotEmpty()) {
                onWarning(noMutants(targets.size, filters.includes.isNotEmpty()))
            }
            return extra.report(writer, emptyList(), omitted, null, bound, unmutated)
        }
        val instrumented = instrumenter.instrument(classes, mutants)
        val baseline = BaselineRun(executor, timeout.baselineDeadline(), onBaselineWait).green(instrumented, onWarning)
        val cap = deadlineCap(bound, baseline.elapsed)?.also(onDeadlineCap)
        val map = CoverageMap(instrumented, baseline.coverage, bound, baseline.elapsed, baseline.excluded)
        val reuse =
            history?.let { ResultReuse(stored, it, classes, baseline.coverage, instrumented.unprobed) }
        val originals = classes.associate { it.name to it.bytes }
        val confirmation = KillConfirmation(executor, originals, gate, map::classDeadline)
        onMutants(mutants)
        val evaluated = analyse(mutants, map, reuse, confirmation, progress)
        reuse?.let { history?.history?.write(it.next(evaluated)) }
        val budget = config.timeBudget?.let { TimeBudget(it, mutants.size - evaluated.size) }
        return extra.report(writer, evaluated.map { it.result }, omitted, cap, bound, unmutated, budget)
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
    // mutants start class by class in turn, and a mutant not started when the budget is spent is left out.
    private fun analyse(
        mutants: List<Mutant>,
        map: CoverageMap,
        reuse: ResultReuse?,
        confirmation: KillConfirmation,
        progress: (MutantResult) -> Unit,
    ): List<Keyed> {
        val pool = Executors.newFixedThreadPool(config.parallelism)
        val budget = config.timeBudget?.let { BudgetClock(it, clock) }
        try {
            val completion = ExecutorCompletionService<IndexedValue<Keyed?>>(pool)
            for (index in startOrder(mutants, budget)) {
                completion.submit(
                    Callable {
                        val keyed = if (budget.isSpent()) null else evaluate(mutants[index], map, reuse, confirmation)
                        IndexedValue(index, keyed)
                    },
                )
            }
            val byIndex = mutableMapOf<Int, Keyed>()
            repeat(mutants.size) {
                val (index, keyed) = completion.take().getOrRethrowCause()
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
    ): Keyed {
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
                        ?: runFresh(mutant, bytes, selection, confirmation)
                }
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
    ): MutantResult {
        val covering = selection.covering()
        val first = gate.concurrent { executor.run(mutant, bytes, selection.deadline, selection.tests) }
        // Load or a tight deadline can stop a run that ends; only a TIMEOUT that holds on a rerun counts as detected.
        val outcome =
            when (first) {
                Outcome.Timeout -> gate.concurrent { timeouts.rerun(mutant, bytes, selection) }
                else -> first
            }
        return confirmation
            .flakyKiller(outcome, mutant, selection)
            ?.let { MutantResult(mutant, MutantStatus.ERROR, "$it$UNTRUSTED_KILL", coveredBy = covering) }
            ?: outcome.toResult(mutant, selection, timeouts.reason(selection))
    }
}

private const val SHUTDOWN_WAIT_SECONDS = 5L
private const val MAX_CAUSE = 200

// A discovery failure's chain arrives as one LoadError line; it needs more room than a single cause.
private const val MAX_LOAD_ERROR = 1000
private const val UNTRUSTED_KILL =
    " killed the mutant but also fails on the original classes when run alone, so the kill is not trusted"

private const val OUTPUT_MARKER = ". Last output:"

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

// Stack traces stay out of the report: the first line names the cause.
private fun cause(
    text: String,
    limit: Int = MAX_CAUSE,
): String? =
    text
        .lineSequence()
        .firstOrNull { it.isNotBlank() }
        // The output tail of a crashed child is long and may hold paths; the exit state before it is the cause.
        ?.substringBefore(OUTPUT_MARKER)
        ?.trim()
        ?.take(limit)

// Tests of the suite reached a mutant only left-out classes reach, so it is not uncovered, just untested in this run.
private fun untested(
    mutant: Mutant,
    selection: Selection,
): MutantResult =
    if (selection.leftOut.isEmpty()) {
        MutantResult(mutant, MutantStatus.NO_COVERAGE, coveredBy = emptyList())
    } else {
        val reason = "$LEFT_OUT_ONLY: ${selection.leftOut.joinToString()}"
        MutantResult(mutant, MutantStatus.ERROR, reason, coveredBy = emptyList())
    }

private const val LEFT_OUT_ONLY = "reached only by test classes left out after failing in the baseline"

private fun Selection.covering(): List<String>? = if (whole) null else tests?.map { it.className }?.distinct()

// The history keeps no deadline, so a reused TIMEOUT names the ones its tests get in this run.
private fun HistoryEntry.toResult(
    mutant: Mutant,
    selection: Selection,
    timeoutReason: String,
): MutantResult =
    MutantResult(
        mutant,
        status,
        // Prefixed so the reason does not claim a run that did not happen.
        timeoutReason.takeIf { status == MutantStatus.TIMEOUT }?.let {
            "Reused: " + it.replaceFirstChar(Char::lowercaseChar)
        },
        killedBy,
        selection.covering(),
        killKind,
        reused = true,
    )

private fun Outcome.toResult(
    mutant: Mutant,
    selection: Selection,
    timeoutReason: String,
): MutantResult {
    val covering = selection.covering()
    return when (this) {
        is Outcome.Killed ->
            MutantResult(mutant, MutantStatus.KILLED, killedBy = by, coveredBy = covering, killKind = kind)
        Outcome.Survived -> MutantResult(mutant, MutantStatus.SURVIVED, coveredBy = covering)
        Outcome.Timeout -> MutantResult(mutant, MutantStatus.TIMEOUT, timeoutReason, coveredBy = covering)
        Outcome.NoTests -> MutantResult(mutant, MutantStatus.NO_COVERAGE, coveredBy = emptyList())
        is Outcome.LoadError ->
            MutantResult(mutant, MutantStatus.ERROR, cause(message, MAX_LOAD_ERROR), coveredBy = covering)
    }
}
