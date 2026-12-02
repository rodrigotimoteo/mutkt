package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus

/** The survivors of one source [file] (package directory and name), by line. */
internal data class FileSurvivors(
    val file: String,
    val survivors: List<MutantResult>,
)

/** The survivors in [results] grouped by source file, the file with the most survivors first. */
internal fun survivorsByFile(results: List<MutantResult>): List<FileSurvivors> =
    results
        .filter { it.status == MutantStatus.SURVIVED }
        .groupBy { it.mutant.file() }
        .map { (file, group) ->
            FileSurvivors(
                file,
                group.sortedWith(compareBy({ it.mutant.line ?: Int.MAX_VALUE }, { it.mutant.id.toString() })),
            )
        }.sortedWith(compareByDescending<FileSurvivors> { it.survivors.size }.thenBy { it.file })

// Without a SourceFile attribute the class name is all there is to name the survivor's location.
private fun Mutant.file(): String =
    sourceFile?.let { name ->
        className.substringBeforeLast('.', "").replace('.', '/').let { if (it.isEmpty()) name else "$it/$name" }
    }
        ?: className
