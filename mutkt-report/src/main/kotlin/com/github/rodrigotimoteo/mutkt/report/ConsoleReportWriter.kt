package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.domain.KillKind
import com.github.rodrigotimoteo.mutkt.domain.LOG_ONLY_RULE
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport
import java.util.Locale

private const val STATUS_WIDTH = 13
private const val LINE_WIDTH = 4
private const val MAX_ERRORS = 10
private const val MAX_FILES = 10
private const val MAX_SURVIVORS_PER_FILE = 5
private const val NEXT_FILES = 3
private const val MAX_TESTS = 3
private const val PERCENT = 100

/**
 * Writes a plain-text summary, per-class table and the survivors grouped by source file, with hints, to [out];
 * [excludedTestClasses] counts the test classes the test class globs left out.
 */
public class ConsoleReportWriter(
    private val out: Appendable,
    private val sources: SourceLookup,
    private val excludedTestClasses: Int = 0,
) : ReportWriter {
    override fun write(report: MutationReport) {
        out.appendLine("Mutation report")
        runLine(report)?.let { out.appendLine(it) }
        out.appendLine("Mutants: ${report.results.size}${if (report.reused == 0) "" else " (${report.reused} reused)"}")
        MutantStatus.entries.forEach { status ->
            val count = report.results.count { it.status == status }
            out.appendLine("  ${status.name.padEnd(STATUS_WIDTH)}$count")
        }
        killSplit(report)?.let { out.appendLine(it) }
        val notes = listOfNotNull(timeouts(report), omission(report), sampling(report), logOnly(report))
        val suffix = if (notes.isEmpty()) "" else " (${notes.joinToString("; ")})"
        out.appendLine("Score: ${percent(report.score)}$suffix")
        listOfNotNull(noise(report), skippedInBaseline(report)).forEach { out.appendLine(it) }
        report.deadlineCap?.let { out.appendLine(deadlineWarning(it)) }
        report.sample?.let { out.appendLine(sampleLine(report, it)) }
        sampledOutLine(report)?.let { out.appendLine(it) }
        unmatchedLine(report)?.let { out.appendLine(it) }
        report.budget?.takeIf { it.notEvaluated > 0 }?.let { out.appendLine(budgetLine(report, it)) }
        report.since?.let { out.appendLine("Classes not changed since $it: ${report.notChanged}") }
        if (excludedTestClasses > 0) {
            out.appendLine("Test classes excluded by includeTests/excludeTests: $excludedTestClasses")
        }
        classTable(report)
        survivors(report)
        errors(report)
    }

    private fun classTable(report: MutationReport) {
        if (report.results.isEmpty()) return
        val rows = report.byClass.toSortedMap().map { (name, sub) -> Triple(name, detected(sub), percent(sub.score)) }
        val nameWidth = maxOf("Class".length, rows.maxOf { it.first.length })
        val detectedWidth = maxOf("Detected".length, rows.maxOf { it.second.length })
        val scoreWidth = maxOf("Score".length, rows.maxOf { it.third.length })
        out.appendLine()
        out.appendLine(
            "${"Class".padEnd(nameWidth)}  ${"Detected".padStart(detectedWidth)}  ${"Score".padStart(scoreWidth)}",
        )
        rows.forEach { (name, found, score) ->
            out.appendLine("${name.padEnd(nameWidth)}  ${found.padStart(detectedWidth)}  ${score.padStart(scoreWidth)}")
        }
    }

    private fun survivors(report: MutationReport) {
        val groups = survivorsByFile(report.results)
        if (groups.isEmpty()) return
        val shown = groups.take(MAX_FILES)
        val rest = groups.drop(MAX_FILES)
        out.appendLine()
        out.appendLine("Survivors (${groups.sumOf { it.survivors.size }} in ${count(groups.size, "file")})")
        shown.forEach(::file)
        if (rest.isNotEmpty()) {
            val survivors = count(rest.sumOf { it.survivors.size }, "survivor")
            out.appendLine("... and ${count(rest.size, "more file")} ($survivors), see the HTML report")
        }
        hints(shown.flatMap { it.survivors.take(MAX_SURVIVORS_PER_FILE) })
        next(groups.take(NEXT_FILES))
    }

    private fun file(group: FileSurvivors) {
        out.appendLine("${group.file}  ${count(group.survivors.size, "survivor")}")
        group.survivors.take(MAX_SURVIVORS_PER_FILE).forEach { survivor ->
            val mutant = survivor.mutant
            val line = mutant.line?.let { "line $it" } ?: "no line"
            val covered = tests(survivor.coveredBy).orEmpty()
            val skipped = skippedTests(survivor)?.let { "; $it" }.orEmpty()
            out.appendLine("  $line  ${mutant.operator}  ${mutant.description}$covered$skipped")
            mutant.line?.let { snippet(mutant, it) }
        }
        val hidden = group.survivors.size - MAX_SURVIVORS_PER_FILE
        if (hidden > 0) out.appendLine("  ... and $hidden more")
    }

    private fun next(files: List<FileSurvivors>) {
        out.appendLine()
        out.appendLine(
            "Next: add tests for " +
                files.joinToString(
                    ", ",
                ) { "${it.file.substringAfterLast('/')} (${count(it.survivors.size, "survivor")})" },
        )
    }

    private fun hints(survivors: List<MutantResult>) {
        val hints =
            survivors
                .map { it.mutant.operator }
                .distinct()
                .sortedBy { it.value }
                .mapNotNull { operator -> operatorHint(operator)?.let { "  $operator: $it" } }
        if (hints.isEmpty()) return
        out.appendLine()
        out.appendLine("Hints")
        hints.forEach { out.appendLine(it) }
    }

    private fun errors(report: MutationReport) {
        val errors = report.results.filter { it.status == MutantStatus.ERROR }
        if (errors.isEmpty()) return
        out.appendLine()
        out.appendLine("Errors (${errors.size})")
        errors.take(MAX_ERRORS).forEach { out.appendLine(listOfNotNull(it.mutant.id, it.detail).joinToString(": ")) }
        if (errors.size > MAX_ERRORS) out.appendLine("... and ${errors.size - MAX_ERRORS} more")
    }

    private fun snippet(
        mutant: Mutant,
        line: Int,
    ) {
        for (n in line - 1..line + 1) {
            val text = sources.lineText(mutant.className, mutant.sourceFile, n) ?: continue
            val marker = if (n == line) ">" else " "
            out.appendLine("    $marker ${n.toString().padStart(LINE_WIDTH)} | $text")
        }
    }

    private fun Appendable.appendLine(text: String = "") {
        append(text).append('\n')
    }
}

// A survivor always had a test run, so an empty list is not expected; it gets no clause rather than an empty one.
private fun tests(coveredBy: List<String>?): String? =
    when {
        coveredBy == null -> "  covered by the whole suite"
        coveredBy.isEmpty() -> null
        coveredBy.size > MAX_TESTS ->
            "  covered by ${coveredBy.take(MAX_TESTS).joinToString(", ")} and ${coveredBy.size - MAX_TESTS} more"
        else -> "  covered by ${coveredBy.joinToString(", ")}"
    }

private fun skippedInBaseline(report: MutationReport): String? =
    report.baselineAborted
        .takeIf { it > 0 }
        ?.let { "Tests skipped in the baseline (assumption failed): $it" }

internal fun count(
    n: Int,
    noun: String,
): String = if (n == 1) "1 $noun" else "$n ${noun}s"

internal fun percent(score: Double?): String =
    score?.let { String.format(Locale.ROOT, "%.1f%%", it * PERCENT) } ?: "n/a"

private fun detected(report: MutationReport): String {
    val found = report.results.count { it.status == MutantStatus.KILLED || it.status == MutantStatus.TIMEOUT }
    return "$found/${report.results.count { it.status != MutantStatus.ERROR }}"
}

// A kill without a recorded kind is left out of the split rather than guessed.
private fun killSplit(report: MutationReport): String? {
    val assertions = report.results.count { it.killKind == KillKind.ASSERTION }
    val exceptions = report.results.count { it.killKind == KillKind.EXCEPTION }
    return if (assertions + exceptions == 0) {
        null
    } else {
        "Killed ${assertions + exceptions} (assertions $assertions, exceptions $exceptions)"
    }
}

// The score counts a TIMEOUT as detected, so the kills behind it are named apart when there are any.
internal fun timeouts(report: MutationReport): String? {
    val timeouts = report.results.count { it.status == MutantStatus.TIMEOUT }
    val killed = report.results.count { it.status == MutantStatus.KILLED }
    return if (timeouts == 0) null else "$killed killed, $timeouts timed out"
}

internal fun omission(report: MutationReport): String? =
    if (report.omitted == 0) null else "${report.results.size} evaluated, ${report.omitted} omitted by the cap"

// The log-only sites have their own note on the score line.
internal fun noise(report: MutationReport): String? =
    report.skipped
        .filterKeys { it != LOG_ONLY_RULE }
        .entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .joinToString(", ") { "${it.value} ${it.key}" }
        .takeIf { it.isNotEmpty() }
        ?.let { "Skipped as noise: $it" }

internal fun logOnly(report: MutationReport): String? =
    if (report.logOnlySkipped == 0) null else "${report.logOnlySkipped} log-only sites skipped, not scored"
