package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.domain.IgnoredMutant
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import com.github.rodrigotimoteo.mutkt.domain.OperatorId

private const val SCHEMA_VERSION = "2"
private const val HIGH_THRESHOLD = 80
private const val LOW_THRESHOLD = 60

/**
 * The report as a mutation-testing-elements document (schema version 2), ready for [renderJson]; [notes] ends the
 * statusReason of the mutants it names.
 */
internal fun strykerReport(
    report: MutationReport,
    sources: SourceLookup,
    notes: Map<MutantId, String> = emptyMap(),
): Map<String, Any?> =
    buildMap {
        val keys = reportKeys(sources)
        put("schemaVersion", SCHEMA_VERSION)
        put("thresholds", mapOf("high" to HIGH_THRESHOLD, "low" to LOW_THRESHOLD))
        // The schema leaves config free-form; this keeps the status counts, the cap omission, sampling, the time
        // budget, timeoutMs, a capped deadline and the results reused from history visible outside the console summary.
        put("config", config(report, keys))
        put("files", files(report, sources, keys, notes))
        testFiles(report).takeIf { it.isNotEmpty() }?.let { put("testFiles", it) }
    }

// The viewer shows a coveredBy id only when a test defines it. A test class is the unit coverage knows, so each one is
// its own file holding one test.
private fun testFiles(report: MutationReport): Map<String, Any> =
    report.results
        .flatMap { it.coveredBy.orEmpty() }
        .toSortedSet()
        .associateWith { mapOf("tests" to listOf(mapOf("id" to it, "name" to it))) }

// Each status is counted apart because the score counts KILLED and TIMEOUT alike.
private val COUNTED =
    linkedMapOf(
        "killed" to MutantStatus.KILLED,
        "timedOut" to MutantStatus.TIMEOUT,
        "survived" to MutantStatus.SURVIVED,
        "noCoverage" to MutantStatus.NO_COVERAGE,
        "error" to MutantStatus.ERROR,
    )

private fun config(
    report: MutationReport,
    keys: ReportKeys,
): Map<String, Any> =
    buildMap {
        val byStatus = report.results.groupingBy { it.status }.eachCount()
        COUNTED.forEach { (key, status) -> put(key, byStatus[status] ?: 0) }
        if (report.omitted > 0) put("omittedByCap", report.omitted)
        putAll(runConfig(report, keys))
        report.budget?.let {
            put("timeBudgetMs", it.limit.inWholeMilliseconds)
            if (it.notEvaluated > 0) put("notEvaluated", it.notEvaluated)
        }
        if (report.logOnlySkipped > 0) put("logOnlySkipped", report.logOnlySkipped)
        if (report.skipped.isNotEmpty()) put("skipped", report.skipped)
        if (report.reused > 0) put("reused", report.reused)
        report.timeout?.let {
            put("timeoutMs", it.limit.inWholeMilliseconds)
            put("timeoutSource", if (it.isDefault) "default" else "configured")
        }
        report.deadlineCap?.let { cap ->
            put("deadlineCappedAtMs", cap.timeout.inWholeMilliseconds)
            put("baselineMs", cap.baseline.inWholeMilliseconds)
            put("suggestedTimeoutMs", suggestedTimeoutMs(cap))
        }
    }

// A file of analysed classes without mutants is listed with none, so it reads apart from a file that was not analysed.
private fun files(
    report: MutationReport,
    sources: SourceLookup,
    keys: ReportKeys,
    notes: Map<MutantId, String>,
): Map<String, Any?> {
    val kept = report.results.groupBy { keys(it.mutant.className, it.mutant.sourceFile) }
    val left = report.ignored.groupBy { keys(it.mutant.className, it.mutant.sourceFile) }
    val mutated =
        (kept.keys + left.keys).associateWith { key ->
            val first = (kept[key]?.first()?.mutant ?: left.getValue(key).first().mutant)
            fileEntry(first.className, first.sourceFile, kept[key].orEmpty(), sources, notes, left[key].orEmpty())
        }
    val unmutated =
        report.unmutated
            .groupBy { keys(it.className, it.sourceFile) }
            .filterKeys { it !in mutated }
            .mapValues { (_, classes) ->
                classes.first().let { fileEntry(it.className, it.sourceFile, emptyList(), sources) }
            }
    return (mutated + unmutated).toSortedMap()
}

@Suppress("LongParameterList")
private fun fileEntry(
    className: String,
    sourceFile: String?,
    results: List<MutantResult>,
    sources: SourceLookup,
    notes: Map<MutantId, String> = emptyMap(),
    ignored: List<IgnoredMutant> = emptyList(),
): Map<String, Any?> {
    val source = sources.sourceText(className, sourceFile).orEmpty()
    val lines = source.split('\n')
    val sorted = results.sortedWith(compareBy(MUTANT_ORDER) { it.mutant })
    // A whole-suite mutant (coveredBy null) says nothing about its line, so only named covering tests count.
    val reached = results.filter { !it.coveredBy.isNullOrEmpty() }.mapNotNull { it.mutant.line }.toSet()
    val shown =
        sorted.zip(occurrences(sorted)) { result, occurrence ->
            result.mutant to mutant(result, lines, occurrence, result.mutant.line in reached, notes[result.mutant.id])
        } + ignored.map { it.mutant to ignoredMutant(it, lines) }
    return mapOf(
        "language" to if (sourceFile?.endsWith(".java") == true) "java" else "kotlin",
        "source" to source,
        "mutants" to shown.sortedWith(compareBy(MUTANT_ORDER) { it.first }).map { it.second },
    )
}

// By line, then id; the ordinal compares as a number, so the tenth site of a method sorts after the second.
private val MUTANT_ORDER =
    compareBy<Mutant>(
        { it.line ?: 0 },
        { it.operator.value },
        { it.className },
        { it.methodName },
        { it.methodDescriptor },
        { it.id.ordinal },
    )

// Bytecode has no columns, so mutants of one operator on one line would read alike: each gets "(n of m on this line)".
// A mutant without a line has no line to count on.
private fun occurrences(sorted: List<MutantResult>): List<String> {
    val key = { result: MutantResult -> result.mutant.operator to result.mutant.line }
    val totals = sorted.groupingBy(key).eachCount()
    val seen = HashMap<Pair<OperatorId, Int?>, Int>()
    return sorted.map { result ->
        val total = totals.getValue(key(result))
        val n = seen.merge(key(result), 1, Int::plus)
        if (total > 1 && result.mutant.line != null) " ($n of $total on this line)" else ""
    }
}

private fun mutant(
    result: MutantResult,
    lines: List<String>,
    occurrence: String,
    lineReached: Boolean,
    note: String?,
): Map<String, Any?> {
    val mutant = result.mutant
    return buildMap {
        put("id", mutant.id.toString())
        put("mutatorName", mutant.operator.value)
        put("description", mutant.description + occurrence)
        put("location", location(mutant.line, lines))
        put("status", status(result.status))
        // The viewer shows statusReason with the mutant, so the change and a survivor's hint land there. No
        // "replacement": the viewer puts it in place of the location, here the whole line.
        val reason = listOfNotNull(statusReason(result, changePhrase(mutant), lineReached), note)
        if (reason.isNotEmpty()) put("statusReason", reason.joinToString(" "))
        result.killedBy?.let { put("killedBy", listOf(it)) }
        result.coveredBy?.let { put("coveredBy", it) }
    }
}

// Not run, so no coverage or killer; the comment's reason is the statusReason.
private fun ignoredMutant(
    ignored: IgnoredMutant,
    lines: List<String>,
): Map<String, Any?> =
    buildMap {
        val mutant = ignored.mutant
        put("id", mutant.id.toString())
        put("mutatorName", mutant.operator.value)
        put("description", mutant.description)
        put("location", location(mutant.line, lines))
        put("status", "Ignored")
        ignored.reason?.let { put("statusReason", it) }
    }

// Bytecode only knows the line, so the mutant spans that line's text, at least one column (end is exclusive). A
// missing line, a missing source (one empty line) or a line past the end is clamped so the viewer can place it.
private fun location(
    line: Int?,
    lines: List<String>,
): Map<String, Any> {
    val clamped = (line ?: 1).coerceIn(1, lines.size)
    val text = lines[clamped - 1]
    val start = text.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0) + 1
    return mapOf(
        "start" to mapOf("line" to clamped, "column" to start),
        "end" to mapOf("line" to clamped, "column" to maxOf(start + 1, text.length + 1)),
    )
}

private fun status(status: MutantStatus): String =
    when (status) {
        MutantStatus.KILLED -> "Killed"
        MutantStatus.SURVIVED -> "Survived"
        MutantStatus.TIMEOUT -> "Timeout"
        MutantStatus.NO_COVERAGE -> "NoCoverage"
        MutantStatus.ERROR -> "RuntimeError"
    }
