package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting

/** Settings of one analysis run; [timeout] bounds the per-mutant deadline. */
public data class AnalysisConfig(
    val filters: ClassFilters,
    val timeout: TimeoutSetting,
    val parallelism: Int,
) {
    init {
        require(timeout.limit.isPositive()) { "timeout must be positive: ${timeout.limit}" }
        require(parallelism >= 1) { "parallelism must be at least 1: $parallelism" }
    }
}
