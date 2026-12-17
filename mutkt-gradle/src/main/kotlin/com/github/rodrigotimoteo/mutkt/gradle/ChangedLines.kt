package com.github.rodrigotimoteo.mutkt.gradle

import org.gradle.api.GradleException
import java.nio.file.Path

/** The `sinceScope` values; `lines` is the default. */
internal const val SCOPE_LINES = "lines"
internal const val SCOPE_CLASSES = "classes"

internal fun MutKtTask.sinceByLines(): Boolean =
    when (sinceScope.getOrElse(SCOPE_LINES)) {
        SCOPE_LINES -> true
        SCOPE_CLASSES -> false
        else -> throw GradleException(
            "sinceScope must be '$SCOPE_LINES' or '$SCOPE_CLASSES', not '${sinceScope.get()}'",
        )
    }

private val HUNK = Regex("""@@ -\d+(?:,(\d+))? \+(\d+)(?:,(\d+))? @@.*""")

// An untracked file has no diff: all of it is new. Bounded by its length, so a line number past the end of the file
// (kotlinc numbers inlined code there) is not taken for one of its lines.
private fun wholeFile(file: Path): List<IntRange> =
    listOf(1..runCatching { file.toFile().useLines { it.count() } }.getOrDefault(0))

/**
 * The line ranges of the new version of each file that changed since the merge base of [ref] and HEAD, committed,
 * staged, modified or untracked, keyed like [changedFiles]. A file without hunks (a pure rename, a binary file) has
 * none, and a deletion selects no line.
 */
internal fun changedLines(
    git: Git,
    ref: String,
): Map<Path, List<IntRange>> {
    val top = git.output("since = '$ref' needs the project to be in a git repository", "rev-parse", "--show-toplevel")
    val root = Path.of(top.trim())
    val base = git.output("since = '$ref' has no merge base with HEAD", "merge-base", ref, "HEAD").trim()
    // Fixed prefixes and no quoting of non-ASCII names, whatever the user's diff settings.
    val diff =
        git.output(
            "since = '$ref' could not be diffed",
            "-c",
            "core.quotepath=false",
            "diff",
            "--no-relative",
            "-U0",
            "--no-color",
            "--no-ext-diff",
            "--find-renames",
            "--src-prefix=a/",
            "--dst-prefix=b/",
            base,
            "--",
        )
    val lines = parseChangedLines(diff).mapKeys { root.resolve(it.key).real() }
    val untracked = git.untracked().split(Char(0)).filter(String::isNotEmpty)
    return lines + untracked.associate { root.resolve(it).real().let { file -> file to wholeFile(file) } }
}

private const val NEW_FILE = "+++ "

/** The new-file line ranges of each `+++` path of a `git diff -U0` text; a hunk that adds no line gives none. */
internal fun parseChangedLines(diff: String): Map<String, List<IntRange>> {
    val files = LinkedHashMap<String, MutableList<IntRange>>()
    val lines = diff.lines()
    var at = 0
    var file: String? = null
    while (at < lines.size) {
        val line = lines[at++]
        val hunk = HUNK.matchEntire(line)
        if (line.startsWith(NEW_FILE)) {
            file = newPath(line.removePrefix(NEW_FILE))?.also { files.getOrPut(it) { mutableListOf() } }
        } else if (hunk != null) {
            val (removed, start, added) = hunk.destructured
            val count = added.ifEmpty { "1" }.toInt()
            if (count > 0) files[file]?.add(start.toInt() until start.toInt() + count)
            at = afterContent(lines, at, removed.ifEmpty { "1" }.toInt() + count)
        }
    }
    return files
}

// The content lines of a hunk are skipped by count, as one may read `+++ ...`; a `\ No newline` marker is no content.
private fun afterContent(
    lines: List<String>,
    from: Int,
    count: Int,
): Int {
    var at = from
    var left = count
    while (left > 0 && at < lines.size) {
        if (!lines[at].startsWith("\\")) left--
        at++
    }
    return at
}

// A name with a space carries a trailing tab; one with a quote, backslash or control character is quoted.
private fun newPath(text: String): String? {
    val name = text.removeSuffix("\t")
    if (name == "/dev/null") return null
    val unquoted =
        if (name.startsWith("\"")) {
            name.removeSurrounding("\"").replace(Regex("""\\(.)""")) { escape(it.groupValues[1]) }
        } else {
            name
        }
    return unquoted.removePrefix("b/")
}

private fun escape(char: String) =
    when (char) {
        "t" -> "\t"
        "n" -> "\n"
        else -> char
    }
