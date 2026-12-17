package com.github.rodrigotimoteo.mutkt.domain

/** The [MutationReport.skipped] key of the sites that only serve logging. */
public const val LOG_ONLY_RULE: String = "log-only"

/**
 * All results of a run; [omitted] counts eligible mutants the per-class cap left unevaluated, [deadlineCap] is set
 * when timeoutMs cut the deadline the baseline asked for, [timeout] is the timeoutMs the run used, [unmutated] lists
 * the analysed classes without mutants, by name, that a project file holds, [skipped] counts the sites the noise
 * filters and skip rules left out, by rule name (log-only sites under [LOG_ONLY_RULE]); [notChanged] counts the target
 * classes a change-scoped run left out because their file did not change since the git ref [since]. [sample] is set
 * when sampling dropped mutants, [budget] when the run had a time budget: mutants it left unstarted are in no result
 * and so not in the [score]. [sampledOut] lists the classes sampling left mutants out of, so a class whose sites were
 * all sampled out reads apart from one without sites ([unmutated]); [info] describes the run; [baselineAborted] counts
 * the tests a failed assumption cut short in the baseline; [ignored] lists the mutants `// mutkt:ignore` comments
 * or the exclusion file left out, which are in no result and no score. [outsideChangedLines] counts the mutants a
 * `since` run left out because their line did not change; null when it did not select by lines. A run with a
 * [sinceMode] other than [SinceMode.CHANGES] counts the mutants it left out in [outsideChangedTests] instead.
 */
public data class MutationReport(
    val results: List<MutantResult>,
    val omitted: Int = 0,
    val deadlineCap: DeadlineCap? = null,
    val timeout: TimeoutSetting? = null,
    val unmutated: List<UnmutatedClass> = emptyList(),
    val skipped: Map<String, Int> = emptyMap(),
    val since: String? = null,
    val notChanged: Int = 0,
    val sample: Sample? = null,
    val budget: TimeBudget? = null,
    val sampledOut: List<SampledOutClass> = emptyList(),
    val info: RunInfo = RunInfo(),
    val baselineAborted: Int = 0,
    val ignored: List<IgnoredMutant> = emptyList(),
    val outsideChangedLines: Int? = null,
    val sinceMode: SinceMode = SinceMode.CHANGES,
    val outsideChangedTests: Int? = null,
) {
    /** (KILLED + TIMEOUT) / (total - ERROR) as a fraction; null when nothing is scorable (empty or only ERROR). */
    val score: Double? =
        results.count { it.status != MutantStatus.ERROR }.let { scorable ->
            val detected = results.count { it.status == MutantStatus.KILLED || it.status == MutantStatus.TIMEOUT }
            if (scorable == 0) null else detected.toDouble() / scorable
        }

    /** (KILLED + TIMEOUT) / (total - ERROR - NO_COVERAGE): the score of the code the tests reach; null when none is. */
    val coveredScore: Double? =
        results.count { it.status != MutantStatus.ERROR && it.status != MutantStatus.NO_COVERAGE }.let { covered ->
            val detected = results.count { it.status == MutantStatus.KILLED || it.status == MutantStatus.TIMEOUT }
            if (covered == 0) null else detected.toDouble() / covered
        }

    /** The sites left out because they only serve logging. */
    val logOnlySkipped: Int get() = skipped[LOG_ONLY_RULE] ?: 0

    /** How many results were taken from the last run's history. */
    val reused: Int = results.count { it.reused }

    // Lazy: eager construction would recurse into sub-reports forever.

    /** Sub-reports keyed by the mutated class name. */
    val byClass: Map<String, MutationReport> by lazy {
        results.groupBy { it.mutant.className }.mapValues { MutationReport(it.value) }
    }
}
