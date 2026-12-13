package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.application.port.ReportWriter
import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.MutationReport

private const val MAX_FILES = 30
private const val MAX_SURVIVORS_PER_FILE = 10
private const val MAX_TESTS = 3

// A GitHub comment holds 65536 characters; the rest is headroom for the part of the page that is not a file.
private const val MAX_BYTES = 60_000

/**
 * Writes the score, the status counts and the survivors by source file to [out] as Markdown that fits a pull request
 * comment: no source snippets, at most 30 files of 10 survivors each and 60 KB. [sources] names the files.
 */
public class MarkdownReportWriter(
    private val out: Appendable,
    private val sources: SourceLookup,
) : ReportWriter {
    override fun write(report: MutationReport) {
        val groups = survivorsByFile(report.results, reportKeys(sources))
        val blocks = listOf(head(report), counts(report)) + survivors(groups)
        out.append(blocks.joinToString("\n"))
    }

    private fun head(report: MutationReport): String {
        val notes = listOfNotNull(timeouts(report), omission(report), sampling(report), logOnly(report))
        val suffix = if (notes.isEmpty()) "" else " (${notes.joinToString("; ")})"
        val after = (listOfNotNull(noise(report)) + partialLines(report)).joinToString("") { "\n$it\n" }
        val run = listOfNotNull(runLine(report), unmatchedLine(report)).joinToString("") { "$it\n\n" }
        return "## MutKt mutation report\n\n${run}Score: **${percent(report.score)}**$suffix\n$after"
    }

    private fun counts(report: MutationReport): String =
        MutantStatus.entries.joinToString("\n", "| Status | Mutants |\n|---|---:|\n", "\n") { status ->
            "| ${status.name} | ${report.results.count { it.status == status }} |"
        }

    private fun survivors(groups: List<FileSurvivors>): List<String> {
        if (groups.isEmpty()) return listOf("No survivors.\n")
        val title = "### Survivors (${groups.sumOf { it.survivors.size }} in ${count(groups.size, "file")})\n"
        // Whole files only, so the page never ends inside a list.
        var budget = MAX_BYTES
        val shown =
            groups.take(MAX_FILES).map(::file).takeWhile {
                budget -= it.toByteArray().size
                budget >= 0
            }
        val rest = groups.drop(shown.size)
        val more =
            if (rest.isEmpty()) {
                emptyList()
            } else {
                val n = count(rest.sumOf { it.survivors.size }, "survivor")
                listOf("... and ${count(rest.size, "more file")} ($n), see the HTML report\n")
            }
        return listOf(title) + shown + more
    }

    private fun file(group: FileSurvivors): String {
        val head = "#### `${group.file}` (${count(group.survivors.size, "survivor")})\n\n"
        val shown = group.entries.take(MAX_SURVIVORS_PER_FILE)
        val lines = shown.map { "- ${line(it)}\n" }
        val hidden = group.survivors.size - shown.sumOf { it.survivors.size }
        return head + lines.joinToString("") + if (hidden > 0) "- ... and $hidden more\n" else ""
    }
}

private fun line(entry: SurvivorEntry): String {
    val mutant = entry.first.mutant
    val what =
        if (entry.inlined == null) {
            "${mutant.line?.let { "line $it" } ?: "no line"} · ${mutant.operator}"
        } else {
            inlineSummary(entry)
        }
    // A backtick would end the code span.
    val description = mutant.description.replace('`', '\'')
    return "$what · `$description`${tests(entry.coveredBy).orEmpty()}"
}

// A survivor always had a test run, so an empty list is not expected; it gets no clause rather than an empty one.
private fun tests(coveredBy: List<String>?): String? =
    when {
        coveredBy == null -> " · covered by the whole suite"
        coveredBy.isEmpty() -> null
        else -> {
            val names = coveredBy.take(MAX_TESTS).joinToString(", ") { "`$it`" }
            val more = if (coveredBy.size > MAX_TESTS) " and ${coveredBy.size - MAX_TESTS} more" else ""
            " · covered by $names$more"
        }
    }
