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

// The mutants some test reached: a NO_COVERAGE one never runs, so it says nothing about whether the others did.
internal fun MutationReport.ran() = results.filter { it.status != MutantStatus.NO_COVERAGE }

// The cap, when every mutant that could run is ERROR for being capped below the tests' time: none ran.
internal fun MutationReport.cappedBelowTests(): DeadlineCap? =
    deadlineCap?.takeIf {
        ran().let { ran ->
            ran.isNotEmpty() &&
                ran.all { r -> r.status == MutantStatus.ERROR && r.detail?.startsWith(CAPPED_BELOW_BASELINE) == true }
        }
    }
