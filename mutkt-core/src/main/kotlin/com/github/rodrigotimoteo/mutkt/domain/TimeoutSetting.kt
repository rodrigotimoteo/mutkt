package com.github.rodrigotimoteo.mutkt.domain

import kotlin.time.Duration

/** The per-mutant deadline's upper bound (timeoutMs) and whether it is the default value. */
public data class TimeoutSetting(
    val limit: Duration,
    val isDefault: Boolean = false,
)
