package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.domain.IgnoreSource
import com.github.rodrigotimoteo.mutkt.domain.IgnoredMutant

internal const val GENERATED_REASON = "source marked @Generated"

private const val PACKAGES = """javax\.annotation\.processing|jakarta\.annotation|javax\.annotation"""

// A bare name is a user's own annotation unless the file imports one of the three; an alias import is missed.
private val IMPORT = Regex("""(?m)^\s*import\s+(?:$PACKAGES)\.(?:Generated|\*)\s*;?\s*$""")
private val BARE = Regex("""(?<![\w.])@(?:file:)?Generated(?![\w.])""")
private val QUALIFIED = Regex("""(?<![\w.])@(?:file:)?(?:$PACKAGES)\.Generated(?![\w.])""")

private fun marksGenerated(text: String): Boolean {
    val code = withoutCommentsAndStrings(text)
    return QUALIFIED.containsMatchIn(code) || (IMPORT.containsMatchIn(code) && BARE.containsMatchIn(code))
}

// A loop, not a regex: a long literal must not recurse. Block comments do not nest and a `${ }` template is part of
// its string, so the former can end a comment early and the latter hides what it holds; both are accepted.
private fun withoutCommentsAndStrings(text: String): String {
    val code = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val end = skipEnd(text, i)
        if (end == i) code.append(text[i++]) else i = end
    }
    return code.toString()
}

private const val RAW = "\"\"\""

// Where the comment or string starting at [i] ends, or [i] when none starts there; an unterminated one ends at the end.
private fun skipEnd(
    text: String,
    i: Int,
): Int =
    when {
        text.startsWith("//", i) -> text.indexOf('\n', i).takeIf { it >= 0 } ?: text.length
        text.startsWith("/*", i) -> closeOf(text, "*/", i + 2)
        text.startsWith(RAW, i) -> closeOf(text, RAW, i + RAW.length)
        text[i] == '"' || text[i] == '\'' -> literalEnd(text, i)
        else -> i
    }

private fun closeOf(
    text: String,
    close: String,
    from: Int,
) = text.indexOf(close, from).let { if (it < 0) text.length else it + close.length }

// The end of the literal opened at [start], or [start] when the line holds no closing quote (an apostrophe).
private fun literalEnd(
    text: String,
    start: Int,
): Int {
    var i = start + 1
    while (i < text.length && text[i] != '\n') {
        when (text[i]) {
            '\\' -> i++
            text[start] -> return i + 1
        }
        i++
    }
    return if (text[start] == '"') i else start
}

/**
 * Takes out of [IgnoreResult.kept] every mutant of a target class whose source file uses `@Generated` from
 * `javax.annotation.processing`, `jakarta.annotation` or `javax.annotation` (imported, or written qualified), after
 * the comments and the exclusion file, so a mutant they ignore counts as theirs. Only the [texts] of the [targets] are
 * read.
 */
internal fun IgnoreResult.withoutGenerated(
    targets: List<ClassFile>,
    texts: Map<Place, String>,
): IgnoreResult {
    val marked = texts.filterValues(::marksGenerated).keys
    val inRun = targets.mapTo(HashSet()) { it.name }
    val (hit, left) = kept.partition { it.className in inRun && it.place() in marked }
    val generated = hit.map { IgnoredMutant(it, GENERATED_REASON, IgnoreSource.GENERATED_SOURCE) }
    return copy(kept = left, ignored = ignored + generated)
}
