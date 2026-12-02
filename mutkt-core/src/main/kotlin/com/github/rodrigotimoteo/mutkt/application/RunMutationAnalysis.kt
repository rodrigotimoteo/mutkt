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
import com.github.rodrigotimoteo.mutkt.domain.UnmutatedClass
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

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
) {
    private val timeouts = TimeoutConfirmation(executor, config.timeout.ceiling().limit)
    private val gate = RunGate()

    /**
     * Runs the analysis; [onDeadlineCap] is called once before any mutant when the timeoutMs bound cuts the
     * derived deadline, [onWarning] when `targetClasses` globs match no class, or when the instrumented classes fail
     * tests the original ones pass (those test classes are left out, or coverage is not used when the failures cannot
     * be pinned on them),
     * [onBaselineWait] with the time since the baseline started, every minute it lasts, on another thread,
     * [progress] on the calling thread once per finished mutant, in completion order.
     */
    public fun run(
        onDeadlineCap: (DeadlineCap) -> Unit = {},
        onWarning: (String) -> Unit = {},
        onBaselineWait: (Duration) -> Unit = {},
        progress: (MutantResult) -> Unit = {},
    ): MutationReport {
        val filters = config.filters
        // Read first so a corrupt history fails before the baseline.
        val stored = history?.history?.read()
        val classes = classSource.classes()
        checkTargets(filters.includes, classes.map { it.name }, onWarning)
        val targets = classes.filter { filters.acceptsClass(it.name) }
        val (mutants, omitted) =
            filters.limit(
                generator.discover(classes, targets).filter { filters.acceptsMethod(it.className, it.methodName) },
            )
        val timeout = config.timeout
        // The report names the bound the run used, not the floor a default timeoutMs starts from.
        val bound = timeout.ceiling()
        val unmutated = unmutated(targets, mutants)
        if (mutants.isEmpty()) {
            if (targets.isNotEmpty()) onWarning(noMutants(targets.size, filters.includes.isNotEmpty()))
            return MutationReport(
                emptyList(),
                omitted,
                timeout = bound,
                unmutated = unmutated,
                logOnlySkipped = generator.logOnlySkipped,
            ).also(writer::write)
        }
        val instrumented = instrumenter.instrument(classes, mutants)
        val baseline = BaselineRun(executor, timeout.baselineDeadline(), onBaselineWait).green(instrumented, onWarning)
        // An endless loop is cut soon after the suite's own time instead of at timeoutMs, which stays the upper bound.
        val needed = neededDeadline(baseline.elapsed)
        val cap =
            DeadlineCap(bound.limit, baseline.elapsed, needed, bound.isDefault)
                .takeIf { needed > bound.limit }
                ?.also(onDeadlineCap)
        val map = CoverageMap(instrumented, baseline.coverage, bound, baseline.elapsed, baseline.excluded)
        val reuse =
            history?.let { ResultReuse(stored, it, classes, baseline.coverage, instrumented.unprobed) }
        val originals = classes.associate { it.name to it.bytes }
        val confirmation = KillConfirmation(executor, originals, gate, map::classDeadline)
        val evaluated = analyse(mutants, map, reuse, confirmation, progress)
        reuse?.let { history?.history?.write(it.next(evaluated)) }
        return MutationReport(
            evaluated.map {
                it.result
            },
            omitted,
            cap,
            bound,
            unmutated,
            generator.logOnlySkipped,
        ).also(writer::write)
    }

    // Not an error: a module of generated or constant-only classes is legitimate, but a silent exit 0 reads as a bug.
    private fun noMutants(
        count: Int,
        targeted: Boolean,
    ) = "${if (targeted) "targetClasses matched" else "The module has"} $count classes, but none produced a mutant: " +
        "they are generated classes (lambda adapters, serializers), excluded, suppressed or have no mutable code; " +
        "the report lists them as unmutated"

    // Listed so a target with nothing to mutate (no site, every method excluded, skipped) reads apart from a class the
    // run never analysed.
    private fun unmutated(
        targets: List<ClassFile>,
        mutants: List<Mutant>,
    ): List<UnmutatedClass> {
        val mutated = mutants.mapTo(HashSet()) { it.className }
        return targets
            .filter { it.name !in mutated }
            .sortedBy { it.name }
            .mapNotNull { target -> generator.sourceFile(target)?.let { UnmutatedClass(target.name, it) } }
    }

    // Results are keyed by discovery index so completion order never leaks into the report.
    private fun analyse(
        mutants: List<Mutant>,
        map: CoverageMap,
        reuse: ResultReuse?,
        confirmation: KillConfirmation,
        progress: (MutantResult) -> Unit,
    ): List<Keyed> {
        val pool = Executors.newFixedThreadPool(config.parallelism)
        try {
            val completion = ExecutorCompletionService<IndexedValue<Keyed>>(pool)
            for ((index, mutant) in mutants.withIndex()) {
                completion.submit(
                    Callable { IndexedValue(index, evaluate(mutant, map.selection(mutant), reuse, confirmation)) },
                )
            }
            val byIndex = mutableMapOf<Int, Keyed>()
            repeat(mutants.size) {
                val (index, keyed) = completion.take().getOrRethrowCause()
                byIndex[index] = keyed
                progress(keyed.result)
            }
            return mutants.indices.map { byIndex.getValue(it) }
        } finally {
            pool.stopAndAwait()
        }
    }

    // A mutant can make the JVM refuse its class (LinkageError), which is that mutant's ERROR. Any other Error, or an
    // executor that cannot continue, means the run itself is broken and must surface.
    @Suppress("TooGenericExceptionCaught")
    private fun evaluate(
        mutant: Mutant,
        selection: Selection,
        reuse: ResultReuse?,
        confirmation: KillConfirmation,
    ): Keyed {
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
private fun cause(text: String): String? =
    text
        .lineSequence()
        .firstOrNull { it.isNotBlank() }
        // The output tail of a crashed child is long and may hold paths; the exit state before it is the cause.
        ?.substringBefore(OUTPUT_MARKER)
        ?.trim()
        ?.take(MAX_CAUSE)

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
        is Outcome.LoadError -> MutantResult(mutant, MutantStatus.ERROR, cause(message), coveredBy = covering)
    }
}
