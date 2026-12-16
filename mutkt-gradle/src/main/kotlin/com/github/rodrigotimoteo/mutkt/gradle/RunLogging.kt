package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.RunMutationAnalysis
import com.github.rodrigotimoteo.mutkt.application.RunTimings
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.report.deadlineWarning
import org.gradle.api.logging.Logger

// Logged as soon as the baseline ends (the deadline hint) so a long run shows it before its mutants, and each minute
// the baseline lasts so a slow one is not silent; mutant progress follows. The classes skipped at discovery are
// named last, so they are not lost between the progress lines.
internal fun RunMutationAnalysis.runLogged(
    logger: Logger,
    skippedClasses: () -> List<String>,
    onTimings: (RunTimings) -> Unit,
): MutationReport {
    val progress = RunProgress(System::nanoTime, { logger.lifecycle(it) }, { logger.info(it) })
    val report =
        run(
            onDeadlineCap = { logger.warn(deadlineWarning(it)) },
            onWarning = { logger.warn(it) },
            onBaselineWait = { logger.lifecycle("MutKt baseline: tests still running after ${it.inWholeMinutes} min") },
            onMutants = progress::start,
            onMutantWait = progress::waiting,
            onTimings = onTimings,
            progress = progress::finished,
        )
    progress.end()
    skippedClassesLine(skippedClasses())?.let(logger::warn)
    return report
}
