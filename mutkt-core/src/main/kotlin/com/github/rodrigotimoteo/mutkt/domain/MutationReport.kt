package com.github.rodrigotimoteo.mutkt.domain

/**
 * All results of a run; [omitted] counts eligible mutants the per-class cap left unevaluated, [deadlineCap] is set
 * when timeoutMs cut the deadline the baseline asked for, [timeout] is the timeoutMs the run used, [unmutated] lists
 * the analysed classes without mutants, by name, that a project file holds, [logOnlySkipped] counts the sites left out
 * because they only serve logging; [notChanged] counts the target classes a change-scoped run left out because their
 * file did not change since the git ref [since]. [sample] is set when sampling dropped mutants, [budget] when the run
 * had a time budget: mutants it left unstarted are in no result and so not in the [score].
 */
public data class MutationReport(
    val results: List<MutantResult>,
    val omitted: Int = 0,
    val deadlineCap: DeadlineCap? = null,
    val timeout: TimeoutSetting? = null,
    val unmutated: List<UnmutatedClass> = emptyList(),
    val logOnlySkipped: Int = 0,
    val since: String? = null,
    val notChanged: Int = 0,
    val sample: Sample? = null,
    val budget: TimeBudget? = null,
) {
    /** (KILLED + TIMEOUT) / (total - ERROR) as a fraction; null when nothing is scorable (empty or only ERROR). */
    val score: Double? =
        results.count { it.status != MutantStatus.ERROR }.let { scorable ->
            val detected = results.count { it.status == MutantStatus.KILLED || it.status == MutantStatus.TIMEOUT }
            if (scorable == 0) null else detected.toDouble() / scorable
        }

    /** How many results were taken from the last run's history. */
    val reused: Int = results.count { it.reused }

    // Lazy: eager construction would recurse into sub-reports forever.

    /** Sub-reports keyed by the mutated class name. */
    val byClass: Map<String, MutationReport> by lazy {
        results.groupBy { it.mutant.className }.mapValues { MutationReport(it.value) }
    }
}
