package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.MutationReport

// What ties the findings to a build and its settings, in the header of a report that is pasted into an issue.
internal fun runLine(report: MutationReport): String? {
    val info = report.info
    val build =
        if (info.mutktVersion == null && info.gitCommit == null) {
            null
        } else {
            "MutKt" + info.mutktVersion?.let { " $it" }.orEmpty() + info.gitCommit?.let { " (commit $it)" }.orEmpty()
        }
    return listOfNotNull(
        build,
        info.engines.takeIf { it.isNotEmpty() }?.let { "engines " + it.joinToString(", ") },
        info.variant?.let { "variant $it" },
    ).takeIf { it.isNotEmpty() }?.joinToString("; ", "Run: ")
}

// A glob that matches nothing is otherwise visible only in the build log.
internal fun unmatchedLine(report: MutationReport): String? =
    report.info.unmatchedTargets
        .takeIf { it.isNotEmpty() }
        ?.let { "targetClasses matched no class: " + it.joinToString(", ") }

// A class whose sites were all sampled out has no mutant in the report and is not a class without sites.
internal fun sampledOutLine(report: MutationReport): String? {
    val mutated = report.results.mapTo(HashSet()) { it.mutant.className }
    val emptied = report.sampledOut.count { it.className !in mutated }
    return if (emptied == 0) null else "Classes with every mutant sampled out: $emptied"
}
