package com.github.rodrigotimoteo.mutkt.gradle

import com.github.rodrigotimoteo.mutkt.application.Survivor
import java.io.File

/** The files of the reports directory a run writes, besides the timings and baseline failures. */
internal val REPORT_FILES =
    listOf("mutkt.txt", "mutation-report.json", "mutation-report.html", "mutation-report.sarif", "mutation-report.md")

// A run that fails before writing (a red baseline) must not leave the last run's reports looking current.
internal fun MutKtTask.clearReports(): Pair<File, List<File>> {
    val dir = reportsDir.get().asFile.also(File::mkdirs)
    val reports = REPORT_FILES.map { File(dir, it) }
    (reports + File(dir, BASELINE_FAILURES) + File(dir, TIMINGS_FILE)).forEach(File::delete)
    return dir to reports
}

// One log call per line: GitHub reads a workflow command only at the start of a line.
internal fun MutKtTask.warnLines(text: String) = text.lines().forEach { if (it.isNotEmpty()) logger.warn(it) }

internal fun MutKtTask.acceptSurvivors(
    file: File,
    survivors: List<Survivor>,
) {
    writeSurvivorBaseline(file, survivors)
    logger.lifecycle("Accepted ${survivors.size} survivors in ${file.path}")
}
