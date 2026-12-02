package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.RunMutationAnalysis
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.report.deadlineWarning
import org.gradle.api.logging.Logger

// Logged as soon as the baseline ends (the deadline hint) so a long run shows it before its mutants, and each minute
// the baseline lasts so a slow one is not silent; mutant progress follows.
internal fun RunMutationAnalysis.runLogged(logger: Logger): MutationReport {
    val progress = RunProgress(System::nanoTime, { logger.lifecycle(it) }, { logger.info(it) })
    return run(
        onDeadlineCap = { logger.warn(deadlineWarning(it)) },
        onWarning = { logger.warn(it) },
        onBaselineWait = { logger.lifecycle("MutKt baseline: tests still running after ${it.inWholeMinutes} min") },
        onMutants = progress::start,
        progress = progress::finished,
    )
}
