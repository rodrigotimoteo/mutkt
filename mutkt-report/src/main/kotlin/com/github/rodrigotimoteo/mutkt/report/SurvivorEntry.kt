package com.github.rodrigotimoteo.mutkt.report

import com.github.rodrigotimoteo.mutkt.domain.InlinedSite
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import com.github.rodrigotimoteo.mutkt.domain.MutantResult
import com.github.rodrigotimoteo.mutkt.domain.MutantStatus
import com.github.rodrigotimoteo.mutkt.domain.OperatorId

private const val MAX_CALLERS = 3

/**
 * One line of a survivor list: the surviving copies of a project inline function's site, out of [copies] mutants of
 * it in any status, or a single other survivor.
 */
internal data class SurvivorEntry(
    val survivors: List<MutantResult>,
    val copies: Int = 1,
) {
    val first: MutantResult get() = survivors.first()

    /** Set when the site has several copies; one copy reads as any other mutant. */
    val inlined: InlinedSite? get() = first.mutant.inlined.takeIf { copies > 1 }

    // Where the reader looks: the inline function for a grouped site, the mutated code otherwise.
    val className: String get() = inlined?.owner ?: first.mutant.className
    val sourceFile: String? get() = inlined?.sourceFile ?: first.mutant.sourceFile
    val line: Int? get() = inlined?.line ?: first.mutant.line

    /** The test classes that reached any of the copies; null when one of them ran the whole suite. */
    val coveredBy: List<String>?
        get() =
            if (survivors.any { it.coveredBy == null }) {
                null
            } else {
                survivors.flatMap { it.coveredBy.orEmpty() }.distinct()
            }

    /** [first] with the skipped tests of every copy. */
    val merged: MutantResult
        get() =
            first.copy(
                aborted =
                    survivors.flatMap { it.aborted.entries }.groupBy({ it.key }, { it.value }).mapValues {
                        it.value.max()
                    },
            )
}

private data class SiteKey(
    val site: InlinedSite,
    val operator: OperatorId,
    val description: String,
)

private fun MutantResult.siteKey() = mutant.inlined?.let { SiteKey(it, mutant.operator, mutant.description) }

/** [survivors] with the copies of one site of an inline function as one entry; [results] holds every copy. */
internal fun survivorEntries(
    survivors: List<MutantResult>,
    results: List<MutantResult>,
): List<SurvivorEntry> {
    val copies = results.mapNotNull { it.siteKey() }.groupingBy { it }.eachCount()
    // A mutant without a site is grouped with nothing: its position is its key.
    return survivors
        .withIndex()
        .groupBy({ (i, result) -> result.siteKey() ?: i }, { it.value })
        .map { (key, group) -> SurvivorEntry(group.sortedBy { "${it.mutant.id}" }, copies[key] ?: 1) }
}

/** `clampTo line 12, negate-conditionals: survived in 2 of 5 calls (...)`; only for an entry with [inlined]. */
internal fun inlineSummary(entry: SurvivorEntry): String {
    val site = checkNotNull(entry.inlined)
    // A value class or an internal function has a mangled JVM name.
    val function = site.function.substringBefore('-').substringBefore('$')
    val callers =
        entry.survivors
            .groupingBy { "${it.mutant.className.substringAfterLast('.')}.${it.mutant.methodName}" }
            .eachCount()
            .toSortedMap()
            .map { (name, calls) -> if (calls == 1) name else "$name x$calls" }
    val more = if (callers.size > MAX_CALLERS) " and ${callers.size - MAX_CALLERS} more" else ""
    return "$function line ${site.line}, ${entry.first.mutant.operator}: survived in " +
        "${entry.survivors.size} of ${entry.copies} calls (${callers.take(MAX_CALLERS).joinToString(", ")}$more)"
}

/** What the HTML report adds to each surviving copy of a grouped site. */
internal fun inlineNotes(results: List<MutantResult>): Map<MutantId, String> =
    survivorEntries(results.filter { it.status == MutantStatus.SURVIVED }, results)
        .filter { it.inlined != null }
        .flatMap { entry -> entry.survivors.map { it.mutant.id to "Inline function ${inlineSummary(entry)}" } }
        .toMap()
