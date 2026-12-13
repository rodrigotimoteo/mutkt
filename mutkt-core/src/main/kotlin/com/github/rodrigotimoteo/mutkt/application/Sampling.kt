package com.github.rodrigotimoteo.mutkt.application

import com.github.rodrigotimoteo.mutkt.domain.Mutant
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * Keeps the ceil(size * [ratio]) mutants with the lowest id hash, in the given order. The choice depends on the ids
 * alone, so the same mutants give the same sample, and raising [ratio] only adds mutants. Adding a mutant can push a
 * kept one out, because the cut is by rank.
 */
internal fun List<Mutant>.sample(ratio: Double?): Limited {
    if (ratio == null || ratio >= 1.0) return Limited(this, 0)
    val keep = ceil(size * ratio).toInt()
    val chosen = sortedBy { sha256(listOf(it.id.toString())) }.take(keep).toHashSet()
    return Limited(filter { it in chosen }, size - keep)
}

/** The order mutants start in: discovery order, or class by class in turn under a time [budget]. */
internal fun startOrder(
    mutants: List<Mutant>,
    budget: BudgetClock?,
): List<Int> = if (budget == null) mutants.indices.toList() else roundRobin(mutants)

/** Indexes of [mutants] one class at a time in turn, classes by name, each class in the given order. */
internal fun roundRobin(mutants: List<Mutant>): List<Int> {
    val queues =
        mutants.indices
            .groupBy { mutants[it].className }
            .toSortedMap()
            .values
            .map { it.iterator() }
    return generateSequence { queues.mapNotNull { if (it.hasNext()) it.next() else null }.ifEmpty { null } }
        .flatten()
        .toList()
}

/** True when a budget is set and spent. */
internal fun BudgetClock?.isSpent(): Boolean = this?.spent() == true

/** Thrown where a run would start once the time budget is spent: its mutant is then not evaluated. */
internal class BudgetSpent : RuntimeException()

internal fun BudgetClock?.requireUnspent() {
    if (isSpent()) throw BudgetSpent()
}

/** Counts a time budget from its creation. */
internal class BudgetClock(
    private val limit: Duration,
    source: TimeSource,
) {
    private val start = source.markNow()

    fun spent(): Boolean = start.elapsedNow() >= limit
}
