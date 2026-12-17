package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.RunInfo
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Settings of one analysis run; [timeout] bounds the per-mutant deadline, [since] limits it to changed classes,
 * [sampleRatio] keeps that fraction of the mutants and [timeBudget] stops starting mutants once it is spent. [info]
 * is what the caller knows about the run (version, commit, engines, variant); the report adds the rest. A non-empty
 * [onlyMutants] runs exactly the mutants with those ids, whatever the per-class cap. The [exclusions] leave the
 * mutants their rows cover out of the run.
 */
public data class AnalysisConfig(
    val filters: ClassFilters,
    val timeout: TimeoutSetting,
    val parallelism: Int,
    val since: ChangeScope? = null,
    val sampleRatio: Double? = null,
    val timeBudget: Duration? = null,
    val info: RunInfo = RunInfo(),
    val onlyMutants: Set<String> = emptySet(),
    val exclusions: List<Exclusion> = emptyList(),
) {
    init {
        require(timeout.limit.isPositive()) { "timeout must be positive: ${timeout.limit}" }
        require(parallelism >= 1) { "parallelism must be at least 1: $parallelism" }
        require(sampleRatio == null || (sampleRatio > 0.0 && sampleRatio <= 1.0)) {
            "sampleRatio must be above 0 and at most 1: $sampleRatio"
        }
        require(timeBudget == null || timeBudget.isPositive()) { "timeBudget must be positive: $timeBudget" }
        require(onlyMutants.isEmpty() || (since == null && sampleRatio == null)) {
            "onlyMutants cannot be combined with since or sampleRatio"
        }
    }
}

/** A configured timeoutMs is a hard bound; the default only a floor that grows with the tests, up to 10 minutes. */
internal fun TimeoutSetting.ceiling(): TimeoutSetting =
    if (isDefault) copy(limit = maxOf(limit, DEFAULT_CEILING)) else this

/**
 * The baseline runs the whole suite on a cold JVM: 5 times an explicit timeoutMs. A default timeoutMs says nothing
 * about the suite's length, so the baseline gets a generous fixed deadline instead of 5 times the default floor.
 */
internal fun TimeoutSetting.baselineDeadline(): Duration =
    if (isDefault) DEFAULT_BASELINE_DEADLINE else limit * BASELINE_TIMEOUT_FACTOR

private val DEFAULT_CEILING = 10.minutes

private val DEFAULT_BASELINE_DEADLINE = 30.minutes

private const val BASELINE_TIMEOUT_FACTOR = 5

// An endless loop is cut soon after the suite's own time instead of at timeoutMs, which stays the upper bound.
internal fun deadlineCap(
    bound: TimeoutSetting,
    elapsed: Duration,
): DeadlineCap? {
    val needed = neededDeadline(elapsed)
    return DeadlineCap(bound.limit, elapsed, needed, bound.isDefault).takeIf { needed > bound.limit }
}
