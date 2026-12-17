package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.application.port.SourceLookup
import com.github.rodrigotimoteo.mutkt.domain.IgnoredMutant
import com.github.rodrigotimoteo.mutkt.domain.Mutant

// Textual, so a raw string line that reads like the comment is taken for one (accepted); block comments are not read.
// Greedy, so the parentheses end at the last ')' of the line and a reason may contain one.
private val COMMENT = Regex("""//\s*mutkt:ignore(\((.*)\))?\s*$""")

// What reads as an attempt at the comment, so one that COMMENT rejects is reported instead of silently ignored.
private val ATTEMPT = Regex("""//\s*mutkt:ignore\b""")

/** One `// mutkt:ignore` comment: the operator ids it names (none: every operator) and its reason. */
internal data class LineIgnore(
    val operators: Set<String>,
    val reason: String?,
) {
    fun covers(mutant: Mutant) = operators.isEmpty() || mutant.operator.value in operators
}

/** The ignore comments of [text] by line (1-based); an operator id outside [known] fails naming [file] and the line. */
internal fun lineIgnores(
    text: String,
    file: String,
    known: Set<String>,
): Map<Int, LineIgnore> =
    text
        .lines()
        .withIndex()
        .mapNotNull { (index, line) ->
            COMMENT.find(line)?.let { index + 1 to parse(it.groups[2]?.value.orEmpty(), "$file:${index + 1}", known) }
        }.toMap()

/** The lines (1-based) of [text] that start a `// mutkt:ignore` comment [lineIgnores] does not read. */
internal fun malformedIgnores(text: String): List<Int> =
    text
        .lines()
        .withIndex()
        .filter { (_, line) -> ATTEMPT.containsMatchIn(line) && !COMMENT.containsMatchIn(line) }
        .map { it.index + 1 }

// Before the first colon the operator ids, after it the reason; without a colon all of it is operator ids.
private fun parse(
    inside: String,
    at: String,
    known: Set<String>,
): LineIgnore {
    val names =
        inside
            .substringBefore(':')
            .split(',')
            .map(String::trim)
            .filter(String::isNotEmpty)
            .toSet()
    val unknown = names - known
    require(unknown.isEmpty()) { unknownOperators("mutkt:ignore at $at", unknown, known) }
    return LineIgnore(names, inside.substringAfter(':', "").trim().ifEmpty { null })
}

internal fun unknownOperators(
    subject: String,
    unknown: Set<String>,
    known: Set<String>,
) = "$subject names unknown operator ${unknown.joinToString { "'$it'" }}; " +
    "valid operators: ${known.sorted().joinToString { "'$it'" }}"

/** What the comments left of the discovered mutants: [kept], the [ignored] ones and a warning per stale comment. */
internal data class IgnoreResult(
    val kept: List<Mutant>,
    val ignored: List<IgnoredMutant>,
    val warnings: List<String>,
)

// A file by its package and name: two files of one name may sit in different packages.
private data class Place(
    val packageName: String,
    val file: String,
)

private fun place(
    className: String,
    file: String,
) = Place(className.substringBeforeLast('.', ""), file)

private fun Mutant.place() = sourceFile?.let { place(className, it) }

private const val SYNTAX =
    "write `// mutkt:ignore` or `// mutkt:ignore(operator, operator: reason)` at the end of the line"

/**
 * Takes out the [eligible] mutants whose line carries an ignore comment of their operator, reading the files of
 * [targets] only. A comment none of whose operators has a site of [existing] (the sites before the method filter) on
 * its line is stale and warns, unless it names only operators this run does not enable; a comment that does not parse
 * warns too.
 */
internal fun withoutIgnored(
    eligible: List<Mutant>,
    existing: List<Mutant>,
    targets: List<ClassFile>,
    generator: MutantGenerator,
    sources: SourceLookup,
): IgnoreResult {
    val texts = textsOf(targets, generator, sources)
    val comments = texts.mapValues { (place, text) -> lineIgnores(text, place.file, generator.knownOperators) }
    val enabled = generator.enabledOperators

    fun ignoreOf(mutant: Mutant) = mutant.line?.let { comments[mutant.place()]?.get(it) }?.takeIf { it.covers(mutant) }
    val (hit, kept) = eligible.partition { ignoreOf(it) != null }
    val stale =
        comments.flatMap { (place, byLine) ->
            byLine.mapNotNull { (line, ignore) ->
                val off = ignore.operators.isNotEmpty() && ignore.operators.none(enabled::contains)
                val used = existing.any { it.place() == place && it.line == line && ignore.covers(it) }
                if (off || used) null else Triple(place.file, line, "matches no mutation site")
            }
        }
    val malformed =
        texts.flatMap { (place, text) ->
            malformedIgnores(text).map { Triple(place.file, it, "is not read: $SYNTAX") }
        }
    val warnings =
        (stale + malformed).sortedWith(compareBy({ it.first }, { it.second })).map { (file, line, what) ->
            "mutkt:ignore at $file:$line $what"
        }
    return IgnoreResult(kept, hit.map { IgnoredMutant(it, ignoreOf(it)?.reason) }, warnings)
}

private fun textsOf(
    targets: List<ClassFile>,
    generator: MutantGenerator,
    sources: SourceLookup,
): Map<Place, String> =
    targets
        .mapNotNull { target -> generator.sourceFile(target)?.let { place(target.name, it) to target.name } }
        .distinctBy { it.first }
        .mapNotNull { (place, className) -> sources.sourceText(className, place.file)?.let { place to it } }
        .toMap()
