package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.MutantGenerator
import com.github.rodrigotimoteo.mutkt.domain.IgnoreSource
import com.github.rodrigotimoteo.mutkt.domain.IgnoredMutant
import com.github.rodrigotimoteo.mutkt.domain.Mutant

/** The exclusion file, in the project directory of the module that runs MutKt. */
public const val EXCLUSIONS_FILE: String = "mutkt-exclusions.txt"

private const val SEPARATOR = " | "
private const val FIELDS = 5
private const val SPAN = 3
private const val REASON = 4

// 42 or 40-45.
private const val MAX_BOUNDS = 2

/** A row of the exclusion file; a null [operator] or [lines] matches every one, [line] is its place in the file. */
public data class Exclusion(
    val classGlob: Glob,
    val methodGlob: Glob,
    val operator: String?,
    val lines: IntRange?,
    val reason: String,
    val line: Int,
) {
    internal fun covers(mutant: Mutant) =
        classGlob.matches(mutant.className) &&
            methodGlob.matches(mutant.methodName) &&
            (operator == null || mutant.operator.value == operator) &&
            (lines == null || mutant.line?.let { it in lines } == true)
}

/** The rows of [text] (`classGlob | methodGlob | operator | lines | reason`); a malformed row fails naming its line. */
public fun parseExclusions(text: String): List<Exclusion> =
    text
        .removePrefix("\uFEFF")
        .lines()
        .withIndex()
        .filter { (_, row) -> row.isNotBlank() && !row.trimStart().startsWith("#") }
        .map { (index, row) -> row(row, index + 1) }

private fun row(
    text: String,
    line: Int,
): Exclusion {
    val at = "$EXCLUSIONS_FILE:$line"
    // The reason is the rest of the line, so it may hold the separator.
    val fields = text.split(SEPARATOR, limit = FIELDS).map(String::trim)
    require(fields.size == FIELDS) {
        "$at needs $FIELDS fields separated by '$SEPARATOR' (classGlob | methodGlob | operator | lines | reason) " +
            "and a reason, found ${fields.size}"
    }
    require(fields.all(String::isNotEmpty)) { "$at has an empty field; every field, the reason too, is required" }
    val (classGlob, methodGlob, operator) = fields
    val reason = fields[REASON]
    val span = lines(fields[SPAN], at)
    return Exclusion(Glob(classGlob), Glob(methodGlob), operator.takeIf { it != "*" }, span, reason, line)
}

private fun lines(
    text: String,
    at: String,
): IntRange? {
    if (text == "*") return null
    val bounds = text.split('-').map(String::toIntOrNull)
    val ints = bounds.filterNotNull()
    val valid = ints.size == bounds.size && ints.size in 1..MAX_BOUNDS && ints.all { it > 0 }
    require(valid && ints.first() <= ints.last()) {
        "$at has lines '$text': write *, a line like 42 or a range like 40-45"
    }
    return ints.first()..ints.last()
}

/**
 * Takes the mutants of the [targets] the [rows] cover out of [kept], the comments' leftovers, so a mutant both ignore
 * counts as the comment's; other classes' mutants stay, for the scope to narrow. A row warns when no module class
 * ([classes]) matches it, or when it matches a target class but no site of [existing]; not when its class is outside
 * the run's targets or its operator is not enabled. A row naming an operator [generator] does not know fails.
 */
internal fun IgnoreResult.excluding(
    rows: List<Exclusion>,
    existing: List<Mutant>,
    targets: List<ClassFile>,
    classes: List<ClassFile>,
    generator: MutantGenerator,
): IgnoreResult {
    if (rows.isEmpty()) return this
    val known = generator.knownOperators
    rows.firstOrNull { it.operator != null && it.operator !in known }?.let { row ->
        throw IllegalArgumentException(
            unknownOperators("$EXCLUSIONS_FILE:${row.line}", setOf(row.operator.orEmpty()), known),
        )
    }
    val inRun = targets.mapTo(HashSet()) { it.name }
    val (hit, left) = kept.partition { mutant -> mutant.className in inRun && rows.any { it.covers(mutant) } }
    val stale =
        rows.mapNotNull { row ->
            val what =
                when {
                    classes.none { row.classGlob.matches(it.name) } -> "matches no class"
                    row.operator != null && row.operator !in generator.enabledOperators -> null
                    inRun.any(row.classGlob::matches) && existing.none(row::covers) -> "matches no mutation site"
                    else -> null
                }
            what?.let { "exclusion at $EXCLUSIONS_FILE:${row.line} $it" }
        }
    val excluded =
        hit.map { mutant ->
            IgnoredMutant(mutant, rows.first { it.covers(mutant) }.reason, IgnoreSource.EXCLUSION_FILE)
        }
    return IgnoreResult(left, ignored + excluded, warnings + stale)
}
