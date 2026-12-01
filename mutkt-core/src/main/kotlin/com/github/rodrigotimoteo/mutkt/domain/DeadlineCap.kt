package com.github.rodrigotimoteo.mutkt.domain

import kotlin.time.Duration

/**
 * The per-mutant deadline was cut to [timeout] although the [baseline] run asked for [needed]; [isDefault] when that
 * bound is the most a default timeoutMs allows.
 */
public data class DeadlineCap(
    val timeout: Duration,
    val baseline: Duration,
    val needed: Duration,
    val isDefault: Boolean = false,
)

/** What a mutant's `statusReason` starts with when its tests need the whole bound or more, so it is not run. */
public const val CAPPED_BELOW_BASELINE: String = "deadline capped below the tests' baseline time"
