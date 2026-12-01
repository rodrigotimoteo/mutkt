package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import kotlin.time.Duration.Companion.minutes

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

/** A configured timeoutMs is a hard bound; the default only a floor that grows with the tests, up to 10 minutes. */
internal fun TimeoutSetting.ceiling(): TimeoutSetting =
    if (isDefault) copy(limit = maxOf(limit, DEFAULT_CEILING)) else this

private val DEFAULT_CEILING = 10.minutes
