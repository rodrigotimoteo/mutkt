package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.domain.CAPPED_BELOW_BASELINE
import com.github.rodrigotimoteo.mutkt.domain.DeadlineCap
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.TimeoutSetting
import kotlin.time.Duration.Companion.milliseconds

// An unset timeoutMs is the default, which follows the tests; a value, even 60000, is a hard bound.
internal fun MutKtTask.timeoutSetting() =
    TimeoutSetting((timeoutMs.orNull ?: DEFAULT_TIMEOUT_MS).milliseconds, isDefault = !timeoutMs.isPresent)

// The cap, when every mutant is ERROR for being capped below the tests' time: no mutant ran, so the run says nothing.
internal fun MutationReport.cappedBelowTests(): DeadlineCap? =
    deadlineCap?.takeIf {
        results.isNotEmpty() &&
            results.all { r -> r.status == MutantStatus.ERROR && r.detail?.startsWith(CAPPED_BELOW_BASELINE) == true }
    }
