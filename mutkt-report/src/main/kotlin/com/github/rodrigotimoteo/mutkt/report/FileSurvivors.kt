package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus

/** The survivors of one source [file] (the path the JSON report keys it by), as [entries] by line. */
internal data class FileSurvivors(
    val file: String,
    val entries: List<SurvivorEntry>,
) {
    val survivors: List<MutantResult> get() = entries.flatMap { it.survivors }
}

/**
 * The survivors in [results] grouped by source file, the file with the most survivors first; [keys] names the files.
 * The copies of a project inline function's site are under the function's file.
 */
internal fun survivorsByFile(
    results: List<MutantResult>,
    keys: ReportKeys,
): List<FileSurvivors> =
    survivorEntries(results.filter { it.status == MutantStatus.SURVIVED }, results)
        .groupBy { keys(it.className, it.sourceFile) }
        .map { (file, entries) ->
            FileSurvivors(
                file,
                entries.sortedWith(compareBy({ it.line ?: Int.MAX_VALUE }, { "${it.first.mutant.id}" })),
            )
        }.sortedWith(compareByDescending<FileSurvivors> { it.survivors.size }.thenBy { it.file })
