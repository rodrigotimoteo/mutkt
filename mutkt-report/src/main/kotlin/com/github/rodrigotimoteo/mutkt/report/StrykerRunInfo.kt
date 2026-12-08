package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.MutationReport

// Config entries that tie a report to its build and settings; each appears only when there is something to say.
internal fun runConfig(
    report: MutationReport,
    keys: ReportKeys,
): Map<String, Any> =
    buildMap {
        val info = report.info
        info.mutktVersion?.let { put("mutktVersion", it) }
        info.gitCommit?.let { put("gitCommit", it) }
        if (info.engines.isNotEmpty()) put("engines", info.engines)
        info.variant?.let { put("variant", it) }
        if (info.targetClasses.isNotEmpty()) put("targetClasses", info.targetClasses)
        if (info.unmatchedTargets.isNotEmpty()) put("unmatchedTargetClasses", info.unmatchedTargets)
        putAll(sampleConfig(report, keys))
    }

private fun sampleConfig(
    report: MutationReport,
    keys: ReportKeys,
): Map<String, Any> =
    buildMap {
        (report.sample?.ratio ?: report.info.sampleRatio)?.let { put("sampleRatio", it) }
        report.sample?.let { put("sampledOut", it.leftOut) }
        // Per file, so a file absent from `files` is not read as one without sites.
        if (report.sampledOut.isNotEmpty()) {
            put(
                "sampledOutByFile",
                report.sampledOut
                    .groupBy { keys(it.className, it.sourceFile) }
                    .mapValues { (_, classes) -> classes.sumOf { it.mutants } }
                    .toSortedMap(),
            )
        }
    }
