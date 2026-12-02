package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException

private const val PERCENT = 100.0

// What the settings that bound a run allow, before any work is done.
internal fun checkRunLimits(task: MutKtTask) {
    checkThresholdRange(task.failBelowScore.orNull)
    task.samplePercent.orNull?.let {
        if (it !in 1..PERCENT.toInt()) throw GradleException("samplePercent must be between 1 and 100, but is $it")
    }
    task.timeBudgetMinutes.orNull?.let {
        if (it < 1) throw GradleException("timeBudgetMinutes must be at least 1, but is $it")
    }
}

internal fun MutKtTask.sampleRatio(): Double? = samplePercent.orNull?.let { it / PERCENT }
